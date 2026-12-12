package com.example.auction.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Only bids that were the highest at their time are stored, so ordering by amount = the fallback ranking. */
@Entity
@Table(name = "bids", indexes = @Index(name = "idx_bid_rank", columnList = "auctionId, amount"))
@Getter @Setter @NoArgsConstructor
public class Bid {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long auctionId;
    private String bidderId;
    private long amount;
    private Instant createdAt = Instant.now();
    @Enumerated(EnumType.STRING)
    private BidStatus status = BidStatus.ACCEPTED;

    public Bid(Long auctionId, String bidderId, long amount) {
        this.auctionId = auctionId;
        this.bidderId = bidderId;
        this.amount = amount;
    }
}
