package com.example.auction.service;

import com.example.auction.web.ApiException;
import com.example.auction.event.DomainEvent;
import com.example.auction.event.EventTypes;
import com.example.auction.domain.Auction;
import com.example.auction.domain.AuctionStatus;
import com.example.auction.domain.Category;
import com.example.auction.domain.ItemCondition;
import com.example.auction.repo.AuctionRepository;
import com.example.auction.saga.WinnerPaymentSaga;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuctionService {

    public static final long MAX_PRICE = 100_000_000L;
    public static final Duration MIN_DURATION = Duration.ofMinutes(1);
    public static final Duration MAX_DURATION = Duration.ofDays(30);

    /** Everything the seller fills in on the "sell an item" form (pictures come separately). */
    public record NewAuction(String title, String description, Category category, ItemCondition condition,
                             String location, long startingPrice, Long reservePrice, long minIncrement,
                             long durationSeconds) {}

    private final AuctionRepository auctions;
    private final StringRedisTemplate redis;
    private final EventPublisher events;
    private final WinnerPaymentSaga saga;
    private final ImageStore images;
    private final TransactionTemplate tx;

    public Auction create(String sellerId, NewAuction n, List<MultipartFile> files) {
        validate(n);
        List<String> saved = images.saveAll(files);          // throws 400 on bad pictures, before anything is stored
        Auction created;
        try {
            created = tx.execute(status -> {
                Auction a = new Auction();
                a.setTitle(n.title().trim());
                a.setDescription(n.description().trim());
                a.setCategory(n.category());
                a.setItemCondition(n.condition());
                a.setLocation(n.location() == null || n.location().isBlank() ? null : n.location().trim());
                a.setSellerId(sellerId);
                a.setImages(new ArrayList<>(saved));
                a.setStartingPrice(n.startingPrice());
                a.setReservePrice(n.reservePrice());
                a.setMinIncrement(n.minIncrement());
                a.setHighestBid(n.startingPrice());          // "current price" before any bid
                a.setNextMinBid(n.startingPrice());          // the first bid may equal the starting price
                a.setCreatedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
                a.setEndTime(Instant.now().plus(Duration.ofSeconds(n.durationSeconds())).truncatedTo(ChronoUnit.MILLIS));
                return auctions.save(a);
            });
        } catch (RuntimeException e) {
            images.deleteAll(saved);                           // do not leave orphan files behind
            throw e;
        }
        try {
            redis.opsForValue().set(BidService.key(created.getId()), String.valueOf(created.getNextMinBid()));
        } catch (RuntimeException e) {
            log.warn("Redis not ready for auction {} (the first bid will rebuild it)", created.getId());
        }
        return created;
    }

    private static void validate(NewAuction n) {
        if (n.title() == null || n.title().trim().length() < 3 || n.title().trim().length() > 120)
            throw new IllegalArgumentException("Title must be 3-120 characters");
        if (n.description() == null || n.description().trim().length() < 10 || n.description().trim().length() > 4000)
            throw new IllegalArgumentException("Describe the item in 10-4000 characters");
        if (n.location() != null && n.location().length() > 100)
            throw new IllegalArgumentException("Location is too long");
        if (n.startingPrice() < 1 || n.startingPrice() > MAX_PRICE)
            throw new IllegalArgumentException("Starting price must be between 1 and " + MAX_PRICE + " tokens");
        if (n.minIncrement() < 1 || n.minIncrement() > MAX_PRICE)
            throw new IllegalArgumentException("Minimum raise must be at least 1 token");
        if (n.reservePrice() != null && (n.reservePrice() < n.startingPrice() || n.reservePrice() > MAX_PRICE))
            throw new IllegalArgumentException("Reserve price cannot be lower than the starting price");
        if (n.durationSeconds() < MIN_DURATION.toSeconds() || n.durationSeconds() > MAX_DURATION.toSeconds())
            throw new IllegalArgumentException("Auction length must be between 1 minute and 30 days");
    }

    /** Browse page: filters + sorting + paging. */
    public Page<Auction> search(AuctionStatus status, Category category, String q, String sort, int page, int size) {
        Specification<Auction> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (category != null) p.add(cb.equal(root.get("category"), category));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase().replace("%", "").replace("_", "").replace("\\", "") + "%";
                p.add(cb.like(cb.lower(root.get("title")), like));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        Sort order = switch (sort == null ? "ending" : sort) {
            case "newest" -> Sort.by(Sort.Direction.DESC, "createdAt");
            case "priceAsc" -> Sort.by(Sort.Direction.ASC, "highestBid");
            case "priceDesc" -> Sort.by(Sort.Direction.DESC, "highestBid");
            case "popular" -> Sort.by(Sort.Direction.DESC, "bidCount");
            default -> Sort.by(Sort.Direction.ASC, "endTime");
        };
        return auctions.findAll(spec, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 48), order.and(Sort.by("id"))));
    }

    @Transactional
    public void cancel(Long auctionId, String user) {
        Auction a = auctions.findById(auctionId).orElseThrow(() -> new NoSuchElementException("Auction " + auctionId + " not found"));
        if (!user.equals(a.getSellerId())) throw new ApiException(403, "Only the seller can cancel this auction");
        if (auctions.cancelIfNoBids(auctionId, user) == 0)
            throw new ApiException(409, "An auction can only be cancelled while it is open and has no bids");
        events.auction(DomainEvent.of(EventTypes.AUCTION_CANCELLED, auctionId, null, null, null, null));
    }

    /** Called by the scheduler. The conditional UPDATE guarantees only one caller starts the saga. */
    @Transactional
    public void close(Long auctionId) {
        if (auctions.closeIfDue(auctionId, Instant.now()) == 0) return;   // extended by a late bid, or already closed
        Auction a = auctions.findById(auctionId).orElseThrow();
        events.auction(DomainEvent.of(EventTypes.AUCTION_CLOSED, auctionId, a.getHighestBidderId(), a.getHighestBid(), null, null));
        saga.start(auctionId);
    }
}
