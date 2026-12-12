package com.example.payment.event;

public final class EventTypes {
    private EventTypes() {}
    // payment-commands (received)
    public static final String PAYMENT_REQUESTED = "PAYMENT_REQUESTED";
    public static final String PAYMENT_CANCELLED = "PAYMENT_CANCELLED";
    public static final String PAYOUT_REQUESTED = "PAYOUT_REQUESTED";
    public static final String REFUND_REQUESTED = "REFUND_REQUESTED";
    // payment-events (sent)
    public static final String PAYMENT_COMPLETED = "PAYMENT_COMPLETED";
    public static final String PAYMENT_FAILED = "PAYMENT_FAILED";
}
