package com.example.payment;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * All money movement goes through here, and every movement writes a statement line in the same transaction,
 * so the balance and the history can never disagree.
 */
@Service
public class WalletService {

    private final WalletRepository wallets;
    private final WalletTxnRepository txns;
    private final TransactionTemplate ownTx;

    public WalletService(WalletRepository wallets, WalletTxnRepository txns, PlatformTransactionManager tm) {
        this.wallets = wallets;
        this.txns = txns;
        this.ownTx = new TransactionTemplate(tm);
        this.ownTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Creates the wallet on first use. Own transaction: two first requests at once cannot break the caller's. */
    public void ensure(String userId) {
        if (wallets.existsById(userId)) return;
        try {
            ownTx.executeWithoutResult(s -> wallets.saveAndFlush(new Wallet(userId)));
        } catch (DataIntegrityViolationException alreadyCreated) {
            // the other request won; fine
        }
    }

    @Transactional
    public long balance(String userId) {
        ensure(userId);
        return wallets.balanceOf(userId).orElse(0L);
    }

    /** Adds money; returns the new balance. */
    @Transactional
    public long credit(String userId, long amount, WalletTxn.Kind kind, Long auctionId, String note) {
        ensure(userId);
        wallets.credit(userId, amount);
        return record(userId, kind, amount, auctionId, note);
    }

    /** Takes money only if the balance is enough; returns the new balance, or -1 when it is not. */
    @Transactional
    public long debit(String userId, long amount, WalletTxn.Kind kind, Long auctionId, String note) {
        ensure(userId);
        if (wallets.debit(userId, amount) == 0) return -1;
        return record(userId, kind, -amount, auctionId, note);
    }

    private long record(String userId, WalletTxn.Kind kind, long signedAmount, Long auctionId, String note) {
        long balance = wallets.balanceOf(userId).orElse(0L);
        txns.save(new WalletTxn(userId, kind, signedAmount, balance, auctionId, note));
        return balance;
    }
}
