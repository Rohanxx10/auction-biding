package com.example.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * "This winner owes this amount for this item". Life cycle:
 *   PENDING   -> the winner has until the deadline to pay
 *   COMPLETED -> paid from the wallet; the money is HELD by the platform (escrow) until the sale is confirmed
 *   SETTLED   -> sale confirmed, seller credited (minus the platform fee)
 *   FAILED / EXPIRED / CANCELLED -> winner declined, ran out of time, or the saga gave up on them
 *   REFUNDED  -> money taken but the sale moved on (late payment): returned to the buyer's wallet
 */
@Entity
@Table(name = "payments", indexes = @Index(name = "idx_payment_user", columnList = "userId, id"))
@Getter @Setter @NoArgsConstructor
public class Payment {
    public enum Status { PENDING, COMPLETED, SETTLED, FAILED, CANCELLED, EXPIRED, REFUNDED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long auctionId;
    private String userId;          // the buyer
    private String sellerId;
    private String itemTitle;
    private long amount;
    private long fee;               // platform fee, known once SETTLED
    private Instant deadline;
    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;
    private Instant createdAt = Instant.now();
    private Instant paidAt;
    @Version
    private Long version;   // pay vs. cancel race

    public Payment(Long auctionId, String userId, String sellerId, String itemTitle, long amount, Instant deadline) {
        this.auctionId = auctionId;
        this.userId = userId;
        this.sellerId = sellerId;
        this.itemTitle = itemTitle;
        this.amount = amount;
        this.deadline = deadline;
    }
}
