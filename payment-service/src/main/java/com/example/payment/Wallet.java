package com.example.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The "bids account": tokens the user added, and tokens earned from sales. Created on first use. */
@Entity
@Table(name = "wallets")
@Getter @Setter @NoArgsConstructor
public class Wallet {
    @Id
    private String userId;
    private long balance;
    private Instant createdAt = Instant.now();
    @Version
    private Long version;

    public Wallet(String userId) { this.userId = userId; }
}
