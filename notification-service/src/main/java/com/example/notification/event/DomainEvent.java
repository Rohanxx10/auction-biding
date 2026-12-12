package com.example.notification.event;

import java.time.Instant;

/**
 * One envelope for every Kafka message (the same JSON shape is used by auction, payment and notification service).
 *  userId   = the person the event is about / addressed to (bidder, winner, seller ...)
 *  deadline = new end time or payment deadline, depending on type
 *  detail   = free text (reason, item title, attempt number ...)
 *  sellerId = owner of the item, needed by the payment service for the payout
 */
public record DomainEvent(String type, Long auctionId, String userId, Long amount,
                          Instant deadline, String detail, String sellerId) {

    public static DomainEvent of(String type, Long auctionId, String userId, Long amount, Instant deadline, String detail) {
        return new DomainEvent(type, auctionId, userId, amount, deadline, detail, null);
    }
}
