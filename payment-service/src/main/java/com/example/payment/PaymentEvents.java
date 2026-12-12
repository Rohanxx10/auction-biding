package com.example.payment;

import com.example.payment.event.DomainEvent;
import com.example.payment.event.Topics;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Tells the saga about a payment result, but only AFTER the money movement is committed. */
@Component
@RequiredArgsConstructor
public class PaymentEvents {

    private final KafkaTemplate<String, DomainEvent> kafka;

    public void afterCommit(DomainEvent e) {
        Runnable send = () -> kafka.send(Topics.PAYMENT_EVENTS, String.valueOf(e.auctionId()), e);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { send.run(); }
            });
        } else {
            send.run();
        }
    }
}
