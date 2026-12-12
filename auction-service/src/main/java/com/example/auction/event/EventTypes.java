package com.example.auction.event;

public final class EventTypes {
    private EventTypes() {}
    // auction-events
    public static final String BID_PLACED = "BID_PLACED";
    public static final String OUTBID = "OUTBID";
    public static final String AUCTION_EXTENDED = "AUCTION_EXTENDED";
    public static final String AUCTION_CLOSED = "AUCTION_CLOSED";
    public static final String AUCTION_CANCELLED = "AUCTION_CANCELLED";
    public static final String WINNER_SELECTED = "WINNER_SELECTED";     // detail = attempt number (1 = top bidder, 2 = second chance ...)
    public static final String PAYMENT_DEFAULTED = "PAYMENT_DEFAULTED";
    public static final String AUCTION_SOLD = "AUCTION_SOLD";           // addressed to the buyer
    public static final String ITEM_SOLD = "ITEM_SOLD";                 // addressed to the seller
    public static final String AUCTION_UNSOLD = "AUCTION_UNSOLD";       // addressed to the seller
    // payment-commands (sent by the saga)
    public static final String PAYMENT_REQUESTED = "PAYMENT_REQUESTED"; // detail = item title
    public static final String PAYMENT_CANCELLED = "PAYMENT_CANCELLED";
    public static final String PAYOUT_REQUESTED = "PAYOUT_REQUESTED";   // buyer paid, release the money to the seller
    public static final String REFUND_REQUESTED = "REFUND_REQUESTED";
    // payment-events (received by the saga)
    public static final String PAYMENT_COMPLETED = "PAYMENT_COMPLETED";
    public static final String PAYMENT_FAILED = "PAYMENT_FAILED";
}
