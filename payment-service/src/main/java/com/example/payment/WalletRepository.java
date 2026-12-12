package com.example.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, String> {

    /** Atomic "take money only if enough is there": two payments at once can never overdraw the wallet. */
    @Modifying(flushAutomatically = true)
    @Query("update Wallet w set w.balance = w.balance - :amt, w.version = w.version + 1 where w.userId = :user and w.balance >= :amt")
    int debit(@Param("user") String user, @Param("amt") long amt);

    @Modifying(flushAutomatically = true)
    @Query("update Wallet w set w.balance = w.balance + :amt, w.version = w.version + 1 where w.userId = :user")
    int credit(@Param("user") String user, @Param("amt") long amt);

    @Query("select w.balance from Wallet w where w.userId = :user")
    Optional<Long> balanceOf(@Param("user") String user);
}
