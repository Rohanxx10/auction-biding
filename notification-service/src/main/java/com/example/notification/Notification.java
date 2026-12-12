package com.example.notification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** One line in a user's inbox. Saved, so a person who was offline when they won still sees it later. */
@Entity
@Table(name = "notifications", indexes = @Index(name = "idx_notification_user", columnList = "userId, id"))
@Getter @Setter @NoArgsConstructor
public class Notification {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private String userId;
    private String kind;           // event type, e.g. OUTBID, WINNER_SELECTED
    private Long auctionId;
    @Column(length = 500)
    private String message;
    private Instant createdAt = Instant.now();
    private boolean seen;

    public Notification(String userId, String kind, Long auctionId, String message) {
        this.userId = userId;
        this.kind = kind;
        this.auctionId = auctionId;
        this.message = message;
    }
}
