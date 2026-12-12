package com.example.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** One line of the wallet statement. amount is signed: + money in, - money out. Never updated or deleted. */
@Entity
@Table(name = "wallet_txns", indexes = @Index(name = "idx_txn_user", columnList = "userId, id"))
@Getter @Setter @NoArgsConstructor
public class WalletTxn {
    public enum Kind { TOP_UP, WITHDRAWAL, PAYMENT, SALE_PROCEEDS, REFUND }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String userId;
    @Enumerated(EnumType.STRING)
    private Kind kind;
    private long amount;
    private long balanceAfter;
    private Long auctionId;
    @Column(length = 200)
    private String note;
    private Instant createdAt = Instant.now();

    public WalletTxn(String userId, Kind kind, long amount, long balanceAfter, Long auctionId, String note) {
        this.userId = userId;
        this.kind = kind;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.auctionId = auctionId;
        this.note = note;
    }
}
