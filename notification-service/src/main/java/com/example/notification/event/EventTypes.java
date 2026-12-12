package com.example.notification.event;

/** Only the auction events that become a message in someone's inbox. */
public final class EventTypes {
    private EventTypes() {}
    public static final String OUTBID = "OUTBID";
    public static final String WINNER_SELECTED = "WINNER_SELECTED";   // detail = attempt number
    public static final String PAYMENT_DEFAULTED = "PAYMENT_DEFAULTED";
    public static final String AUCTION_SOLD = "AUCTION_SOLD";
    public static final String ITEM_SOLD = "ITEM_SOLD";
    public static final String AUCTION_UNSOLD = "AUCTION_UNSOLD";
}
