package com.example.auction.messaging;

import com.example.auction.event.DomainEvent;
import com.example.auction.event.EventTypes;
import com.example.auction.event.Topics;
import com.example.auction.saga.WinnerPaymentSaga;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PaymentEventsListener {

    private final WinnerPaymentSaga saga;

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "auction-saga")
    public void on(DomainEvent e) {
        switch (e.type()) {
            case EventTypes.PAYMENT_COMPLETED -> saga.onPaymentCompleted(e.auctionId(), e.userId());
            case EventTypes.PAYMENT_FAILED    -> saga.onPaymentFailed(e.auctionId(), e.userId(), e.detail());
            default -> { }
        }
    }
}
