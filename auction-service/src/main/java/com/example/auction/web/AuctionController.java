package com.example.auction.web;

import com.example.auction.config.AppProperties;
import com.example.auction.domain.Auction;
import com.example.auction.domain.AuctionStatus;
import com.example.auction.domain.Category;
import com.example.auction.domain.ItemCondition;
import com.example.auction.repo.AuctionRepository;
import com.example.auction.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Identity comes from the X-User-Id header, which the gateway rebuilds from the verified JWT (a client-sent value
 * is thrown away there). Reading is public; creating, bidding and cancelling need a signed-in user.
 */
@RestController
@RequestMapping("/api/auctions")
@RequiredArgsConstructor
public class AuctionController {

    public record PlaceBid(long amount) {}

    private final AuctionService auctionService;
    private final BidService bidService;
    private final AuctionRepository auctions;
    private final AuctionViews views;
    private final ImageStore images;
    private final AppProperties props;

    /** Everything a frontend needs to build the browse filters and the "sell an item" form, so nothing is hard-coded there. */
    @GetMapping("/meta")
    public Map<String, Object> meta() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("categories", Arrays.stream(Category.values()).map(Enum::name).toList());
        m.put("conditions", Arrays.stream(ItemCondition.values()).map(Enum::name).toList());
        m.put("statuses", Arrays.stream(AuctionStatus.values()).map(Enum::name).toList());
        m.put("sorts", List.of("ending", "newest", "priceAsc", "priceDesc", "popular"));
        m.put("maxImages", props.getMaxImages());
        m.put("maxImageBytes", ImageStore.MAX_BYTES);
        m.put("minDurationSeconds", AuctionService.MIN_DURATION.toSeconds());
        m.put("maxDurationSeconds", AuctionService.MAX_DURATION.toSeconds());
        m.put("maxPrice", AuctionService.MAX_PRICE);
        m.put("snipeWindowSeconds", props.getSnipeWindow().toSeconds());
        m.put("paymentWindowSeconds", props.getPaymentWindow().toSeconds());
        return m;
    }

    /** Browse: /api/auctions?status=OPEN&category=ART&q=camera&sort=ending|newest|priceAsc|priceDesc|popular&page=0&size=12 */
    @GetMapping
    public AuctionView.PageView<AuctionView> list(@RequestParam(defaultValue = "OPEN") String status,
                                                  @RequestParam(required = false) String category,
                                                  @RequestParam(required = false) String q,
                                                  @RequestParam(defaultValue = "ending") String sort,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "12") int size,
                                                  @RequestHeader(value = "X-User-Id", required = false) String viewer) {
        AuctionStatus st = "ALL".equalsIgnoreCase(status) ? null : AuctionStatus.valueOf(status.toUpperCase());
        Category cat = category == null || category.isBlank() ? null : Category.valueOf(category.toUpperCase());
        Page<Auction> result = auctionService.search(st, cat, q, sort, page, size);
        return new AuctionView.PageView<>(result.map(a -> views.of(a, viewer)).getContent(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    /** Sell an item: multipart form with the fields below and 1-5 pictures in "images". */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AuctionView> create(@RequestHeader(value = "X-User-Id", required = false) String user,
                                              @RequestParam String title,
                                              @RequestParam String description,
                                              @RequestParam Category category,
                                              @RequestParam ItemCondition condition,
                                              @RequestParam(required = false) String location,
                                              @RequestParam long startingPrice,
                                              @RequestParam(required = false) Long reservePrice,
                                              @RequestParam long minIncrement,
                                              @RequestParam long durationSeconds,
                                              @RequestParam(name = "images", required = false) List<MultipartFile> pictures) {
        String seller = requireUser(user);
        Auction a = auctionService.create(seller, new AuctionService.NewAuction(title, description, category, condition,
                location, startingPrice, reservePrice, minIncrement, durationSeconds), pictures);
        return ResponseEntity.status(201).body(views.of(a, seller));
    }

    @GetMapping("/{id}")
    public AuctionView get(@PathVariable Long id, @RequestHeader(value = "X-User-Id", required = false) String viewer) {
        return views.of(find(id), viewer);
    }

    @GetMapping("/{id}/bids")
    public List<AuctionView.BidView> bids(@PathVariable Long id, @RequestHeader(value = "X-User-Id", required = false) String viewer) {
        find(id);
        return views.bidHistory(id, viewer);
    }

    @PostMapping("/{id}/bids")
    public ResponseEntity<BidResult> bid(@PathVariable Long id,
                                         @RequestHeader(value = "X-User-Id", required = false) String user,
                                         @RequestBody PlaceBid req) {
        BidResult r = bidService.placeBid(id, requireUser(user), req.amount());
        return ResponseEntity.status(r.accepted() ? 200 : 409).body(r);
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<Void> cancel(@PathVariable Long id, @RequestHeader(value = "X-User-Id", required = false) String user) {
        auctionService.cancel(id, requireUser(user));
        return ResponseEntity.noContent().build();
    }

    /** Items I am selling (any status). */
    @GetMapping("/my/selling")
    public List<AuctionView> mySelling(@RequestHeader(value = "X-User-Id", required = false) String user) {
        String me = requireUser(user);
        return auctions.findBySellerIdOrderByCreatedAtDesc(me).stream().map(a -> views.of(a, me)).toList();
    }

    /** Items I have bid on, with my personal state on each (leading, outbid, must pay, won ...). */
    @GetMapping("/my/bids")
    public List<AuctionView> myBids(@RequestHeader(value = "X-User-Id", required = false) String user) {
        String me = requireUser(user);
        return auctions.findBidOn(me).stream().map(a -> views.of(a, me)).toList();
    }

    @GetMapping("/{id}/images/{name}")
    public ResponseEntity<Resource> image(@PathVariable Long id, @PathVariable String name) {
        if (!find(id).getImages().contains(name)) throw new NoSuchElementException("Picture not found");
        return ResponseEntity.ok()
                .contentType(ImageStore.mediaType(name))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .body(images.load(name));
    }

    private Auction find(Long id) {
        return auctions.findById(id).orElseThrow(() -> new NoSuchElementException("Auction " + id + " not found"));
    }

    private static String requireUser(String user) {
        if (user == null || user.isBlank()) throw new ApiException(401, "Sign in first");
        return user;
    }
}
