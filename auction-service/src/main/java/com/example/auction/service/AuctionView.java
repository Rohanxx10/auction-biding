package com.example.auction.service;

import com.example.auction.domain.AuctionStatus;
import com.example.auction.domain.Category;
import com.example.auction.domain.ItemCondition;

import java.time.Instant;
import java.util.List;

/**
 * What the outside world sees of an auction. Differences from the DB row: the reserve price is hidden (only
 * "has a reserve" / "reserve met" is shown), other bidders' names are masked, and the viewer gets a personal state.
 */
public record AuctionView(
        Long id, String title, String description, Category category, ItemCondition condition, String location,
        String sellerId, List<String> images,
        long startingPrice, long currentPrice, long minIncrement, long nextMinBid, int bidCount,
        String highestBidder, boolean hasReserve, Boolean reserveMet,
        Instant createdAt, Instant endTime, AuctionStatus status,
        String winner,          // masked, only after SOLD
        PayInfo payment,        // only while the item waits for someone to pay
        String viewerState) {   // null when not signed in; see AuctionViews.viewerState

    /** Who has to pay right now, how much, until when, and which "try" this is (1 = top bidder, 2 = second chance ...). */
    public record PayInfo(String payer, long amount, Instant deadline, int attempt, boolean viewerMustPay) {}

    public record BidView(String bidder, boolean mine, long amount, Instant at, String status) {}

    public record PageView<T>(List<T> items, int page, int size, long total, int totalPages) {}
}
