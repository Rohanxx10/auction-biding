package com.example.auction.service;

import java.time.Instant;

public record BidResult(boolean accepted, String message, Long amount, Instant endTime) {
    public static BidResult accepted(long amount, Instant endTime) { return new BidResult(true, "Bid accepted", amount, endTime); }
    public static BidResult rejected(String why)                   { return new BidResult(false, why, null, null); }
}
