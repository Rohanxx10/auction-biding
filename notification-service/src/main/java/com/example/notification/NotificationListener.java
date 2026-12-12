package com.example.notification;

import com.example.notification.event.DomainEvent;
import com.example.notification.event.EventTypes;
import com.example.notification.event.Topics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Turns auction events into readable messages for ONE person: saved to their inbox and pushed live over WebSocket.
 * Times are written in the configured display zone ("10 Dec 2026, 6:45 PM IST"), never as raw ISO text.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationListener {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a z", Locale.ENGLISH);

    private final SimpMessagingTemplate ws;
    private final AuctionClient auctions;     // Feign: synchronous call to auction-service to enrich the text
    private final NotificationRepository inbox;

    @Value("${app.display-zone:Asia/Kolkata}")
    private String displayZone;

    @KafkaListener(topics = Topics.AUCTION_EVENTS, groupId = "notification-service")
    public void on(DomainEvent e) {
        if (e.userId() == null) return;          // broadcast-only events have no single recipient
        if (!isNotifiable(e.type())) return;

        String item = label(e.auctionId());
        String msg = switch (e.type()) {
            case EventTypes.OUTBID -> "You were outbid on %s. The price is now %s.".formatted(item, tokens(e.amount()));
            case EventTypes.WINNER_SELECTED -> attempt(e) <= 1
                    ? "You won %s with your bid of %s. Pay before %s to keep it.".formatted(item, tokens(e.amount()), when(e.deadline()))
                    : "Second chance: the earlier winner of %s did not pay, so it is now offered to you at your bid of %s. Pay before %s.".formatted(item, tokens(e.amount()), when(e.deadline()));
            case EventTypes.PAYMENT_DEFAULTED -> "You did not complete the payment for %s (%s). Your bids on it were cancelled.".formatted(item, e.detail());
            case EventTypes.AUCTION_SOLD -> "Payment received. %s is yours!".formatted(item);
            case EventTypes.ITEM_SOLD -> "%s sold for %s. Your earnings are in your wallet, after the platform fee.".formatted(item, tokens(e.amount()));
            case EventTypes.AUCTION_UNSOLD -> "%s did not sell: %s.".formatted(item, e.detail() == null ? "no buyer" : e.detail().toLowerCase(Locale.ENGLISH));
            default -> null;
        };
        if (msg == null) return;

        log.info("[NOTIFY {}] {}", e.userId(), msg);               // email / push / SMS would go here
        Notification saved = inbox.save(new Notification(e.userId(), e.type(), e.auctionId(), msg));
        ws.convertAndSend("/topic/notifications/" + e.userId(), saved);
    }

    private static boolean isNotifiable(String type) {
        return EventTypes.OUTBID.equals(type) || EventTypes.WINNER_SELECTED.equals(type)
                || EventTypes.PAYMENT_DEFAULTED.equals(type) || EventTypes.AUCTION_SOLD.equals(type)
                || EventTypes.ITEM_SOLD.equals(type) || EventTypes.AUCTION_UNSOLD.equals(type);
    }

    private static int attempt(DomainEvent e) {
        try {
            return e.detail() == null ? 1 : Integer.parseInt(e.detail());
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    private String when(Instant t) {
        return t == null ? "the deadline" : WHEN.format(t.atZone(ZoneId.of(displayZone)));
    }

    private static String tokens(Long amount) {
        return amount == null ? "-" : String.format(Locale.ENGLISH, "%,d tokens", amount);
    }

    private String label(Long auctionId) {
        String title = auctions.get(auctionId).title();      // never throws: the fallback returns null title
        return title == null ? "auction #" + auctionId : "\"" + title + "\"";
    }
}
