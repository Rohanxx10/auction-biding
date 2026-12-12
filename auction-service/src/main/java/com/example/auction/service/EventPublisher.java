package com.example.auction.service;

import com.example.auction.event.DomainEvent;
import com.example.auction.event.EventTypes;
import com.example.auction.event.Topics;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Set;

/**
 * Events are sent to Kafka (and WebSocket) only AFTER the DB transaction commits,
 * so nobody hears about a bid or a saga step that was rolled back.
 * (For guaranteed delivery on crash, replace with a transactional outbox table.)
 */
@Component
@RequiredArgsConstructor
public class EventPublisher {

    /** What the public live channel of an auction may carry. Page refreshes itself when one of these arrives. */
    private static final Set<String> LIVE = Set.of(EventTypes.BID_PLACED, EventTypes.AUCTION_EXTENDED,
            EventTypes.AUCTION_CLOSED, EventTypes.AUCTION_CANCELLED, EventTypes.WINNER_SELECTED,
            EventTypes.PAYMENT_DEFAULTED, EventTypes.AUCTION_SOLD, EventTypes.AUCTION_UNSOLD);

    public record Outgoing(String topic, DomainEvent event) {}

    private final ApplicationEventPublisher spring;
    private final KafkaTemplate<String, DomainEvent> kafka;
    private final SimpMessagingTemplate ws;

    public void auction(DomainEvent e)        { spring.publishEvent(new Outgoing(Topics.AUCTION_EVENTS, e)); }
    public void paymentCommand(DomainEvent e) { spring.publishEvent(new Outgoing(Topics.PAYMENT_COMMANDS, e)); }

    @TransactionalEventListener(fallbackExecution = true)
    public void deliver(Outgoing out) {
        DomainEvent e = out.event();
        kafka.send(out.topic(), String.valueOf(e.auctionId()), e);   // key = auctionId -> per-auction ordering
        if (Topics.AUCTION_EVENTS.equals(out.topic()) && LIVE.contains(e.type())) {
            // public channel: no user names, only "something changed" + the numbers everyone may see
            ws.convertAndSend("/topic/auctions/" + e.auctionId(),
                    new DomainEvent(e.type(), e.auctionId(), null, e.amount(), e.deadline(), null, null));
        }
    }
}
