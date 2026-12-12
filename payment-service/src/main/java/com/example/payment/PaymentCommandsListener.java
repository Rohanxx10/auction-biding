package com.example.payment;

import com.example.payment.event.DomainEvent;
import com.example.payment.event.EventTypes;
import com.example.payment.event.Topics;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Receives saga commands (including compensations) from the auction service. */
@Component
@RequiredArgsConstructor
public class PaymentCommandsListener {

    private final PaymentService service;

    @KafkaListener(topics = Topics.PAYMENT_COMMANDS, groupId = "payment-service")
    public void on(DomainEvent e) {
        switch (e.type()) {
            case EventTypes.PAYMENT_REQUESTED -> service.request(e);
            case EventTypes.PAYMENT_CANCELLED -> service.cancel(e);      // compensation: saga gave up on this bidder
            case EventTypes.PAYOUT_REQUESTED  -> service.settle(e);      // sale confirmed: pay the seller
            case EventTypes.REFUND_REQUESTED  -> service.refund(e);      // compensation: money arrived too late
            default -> { }
        }
    }
}
