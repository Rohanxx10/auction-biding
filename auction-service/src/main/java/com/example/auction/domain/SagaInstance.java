package com.example.auction.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** State of the "sell to a paying winner" saga: one row per auction. */
@Entity
@Table(name = "sagas")
@Getter @Setter @NoArgsConstructor
public class SagaInstance {
    @Id
    private Long auctionId;
    @Enumerated(EnumType.STRING)
    private SagaStatus status = SagaStatus.AWAITING_PAYMENT;
    private String currentBidderId;
    private long currentAmount;
    private Instant paymentDeadline;
    private int attempt;    // 1 = the top bidder was asked, 2 = second chance, 3 = third ...
    @Version
    private Long version;   // payment-success vs. timeout race: exactly one transaction wins
}
