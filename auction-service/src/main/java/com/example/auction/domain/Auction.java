package com.example.auction.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Money is stored in whole tokens (1 token = 1 rupee in this demo). */
@Entity
@Table(name = "auctions", indexes = {
        @Index(name = "idx_auction_status_end", columnList = "status, endTime"),
        @Index(name = "idx_auction_seller", columnList = "sellerId") })
@Getter @Setter @NoArgsConstructor
public class Auction {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ---- the item
    @Column(nullable = false, length = 120)
    private String title;
    @Column(length = 4000)
    private String description;
    @Enumerated(EnumType.STRING)
    private Category category = Category.OTHER;
    @Enumerated(EnumType.STRING)
    private ItemCondition itemCondition = ItemCondition.USED;
    @Column(length = 100)
    private String location;
    private String sellerId;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "auction_images", joinColumns = @JoinColumn(name = "auction_id"))
    @OrderColumn(name = "img_order")
    @Column(name = "file_name")
    private List<String> images = new ArrayList<>();

    // ---- the money rules
    private long startingPrice;
    private Long reservePrice;           // optional hidden minimum: below it the item is not sold
    private long minIncrement = 1;       // every bid must beat the last one by at least this much

    // ---- the live state
    private long highestBid;             // current price: startingPrice until the first bid
    private String highestBidderId;
    private long nextMinBid;             // startingPrice at first, then highestBid + minIncrement
    private int bidCount;

    private Instant createdAt = Instant.now();
    private Instant endTime;
    @Enumerated(EnumType.STRING)
    private AuctionStatus status = AuctionStatus.OPEN;
    private String winnerId;
    @Version
    private Long version;                // guards saga/closing writes; bid path uses atomic UPDATE
}
