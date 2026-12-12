package com.example.auction.event;

public final class Topics {
    private Topics() {}
    public static final String AUCTION_EVENTS   = "auction-events";   // facts about the auction (live updates, notifications)
    public static final String PAYMENT_COMMANDS = "payment-commands"; // saga -> payment service
    public static final String PAYMENT_EVENTS   = "payment-events";   // payment service -> saga
}
