package com.example.payment;

import com.example.payment.event.DomainEvent;
import com.example.payment.event.EventTypes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;

/**
 * Winner payments, paid from the wallet.
 *
 *   saga: PAYMENT_REQUESTED  -> request()   a PENDING payment appears for the winner
 *   user: POST .../pay       -> pay()       wallet is debited, payment COMPLETED (money held), saga hears PAYMENT_COMPLETED
 *   user: POST .../decline   -> decline()   saga hears PAYMENT_FAILED and offers the item to the next bidder
 *   saga: PAYMENT_CANCELLED  -> cancel()    winner ran out of time: the pending payment is dropped
 *   saga: PAYOUT_REQUESTED   -> settle()    sale confirmed: seller is credited minus the platform fee
 *   saga: REFUND_REQUESTED   -> refund()    payment arrived after the saga moved on: buyer gets the money back
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    /** HTTP status + JSON body, so a "not enough tokens" answer can still carry numbers for the UI. */
    public record Outcome(int status, Map<String, Object> body) {}

    private final PaymentRepository payments;
    private final WalletService wallet;
    private final PaymentEvents events;

    @Value("${app.platform-fee-percent:5}")
    private int feePercent;

    // ------------------------------------------------------------------ user actions

    @Transactional
    public Outcome pay(Long auctionId, String userId) {
        Payment p = payments.findFirstByAuctionIdAndUserIdAndStatus(auctionId, userId, Payment.Status.PENDING).orElse(null);
        if (p == null) return new Outcome(404, error("You have no payment due for this auction"));

        if (Instant.now().isAfter(p.getDeadline())) {
            p.setStatus(Payment.Status.EXPIRED);       // the saga timeout hands the item to the next bidder
            return new Outcome(410, error("The payment time is over. The item is being offered to the next bidder"));
        }

        long left = wallet.debit(userId, p.getAmount(), WalletTxn.Kind.PAYMENT, auctionId,
                "Payment for " + label(p) + " (#" + auctionId + ")");
        if (left < 0) {
            long balance = wallet.balance(userId);
            Map<String, Object> body = error("Not enough tokens in your wallet");
            body.put("balance", balance);
            body.put("required", p.getAmount());
            body.put("shortfall", p.getAmount() - balance);
            return new Outcome(402, body);             // nothing changed: top up and try again before the deadline
        }
        p.setStatus(Payment.Status.COMPLETED);
        p.setPaidAt(Instant.now());
        events.afterCommit(DomainEvent.of(EventTypes.PAYMENT_COMPLETED, auctionId, userId, p.getAmount(), null, null));

        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("status", "COMPLETED");
        body.put("amount", p.getAmount());
        body.put("balance", left);
        return new Outcome(200, body);
    }

    @Transactional
    public Outcome decline(Long auctionId, String userId) {
        Payment p = payments.findFirstByAuctionIdAndUserIdAndStatus(auctionId, userId, Payment.Status.PENDING).orElse(null);
        if (p == null) return new Outcome(404, error("You have no payment due for this auction"));
        p.setStatus(Payment.Status.FAILED);
        events.afterCommit(DomainEvent.of(EventTypes.PAYMENT_FAILED, auctionId, userId, p.getAmount(), null, "The winner chose not to pay"));
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("status", "FAILED");
        return new Outcome(200, body);
    }

    // ------------------------------------------------------------------ saga commands (Kafka)

    @Transactional
    public void request(DomainEvent e) {
        // a person is asked at most once per auction (a defaulter loses all bids), so this also makes redelivery harmless
        if (payments.existsByAuctionIdAndUserId(e.auctionId(), e.userId())) return;
        payments.save(new Payment(e.auctionId(), e.userId(), e.sellerId(), e.detail(), e.amount(), e.deadline()));
        log.info("Payment requested: auction {} user {} amount {} until {}", e.auctionId(), e.userId(), e.amount(), e.deadline());
    }

    @Transactional
    public void cancel(DomainEvent e) {
        payments.findFirstByAuctionIdAndUserIdAndStatus(e.auctionId(), e.userId(), Payment.Status.PENDING)
                .ifPresent(p -> p.setStatus(Payment.Status.CANCELLED));
    }

    @Transactional
    public void settle(DomainEvent e) {
        payments.findFirstByAuctionIdAndUserIdAndStatus(e.auctionId(), e.userId(), Payment.Status.COMPLETED).ifPresent(p -> {
            long fee = p.getAmount() * feePercent / 100;
            long net = p.getAmount() - fee;
            if (p.getSellerId() != null) {
                wallet.credit(p.getSellerId(), net, WalletTxn.Kind.SALE_PROCEEDS, p.getAuctionId(),
                        "Sold " + label(p) + " (#" + p.getAuctionId() + "), after " + fee + " tokens platform fee");
            }
            p.setFee(fee);
            p.setStatus(Payment.Status.SETTLED);
            log.info("Settled auction {}: seller {} gets {} (fee {})", p.getAuctionId(), p.getSellerId(), net, fee);
        });
    }

    @Transactional
    public void refund(DomainEvent e) {
        payments.findFirstByAuctionIdAndUserIdAndStatus(e.auctionId(), e.userId(), Payment.Status.COMPLETED).ifPresent(p -> {
            wallet.credit(p.getUserId(), p.getAmount(), WalletTxn.Kind.REFUND, p.getAuctionId(),
                    "Refund for " + label(p) + " (#" + p.getAuctionId() + "): the item was already offered to someone else");
            p.setStatus(Payment.Status.REFUNDED);
            log.info("Refunded {} to {}", p.getAmount(), p.getUserId());
        });
    }

    // ------------------------------------------------------------------ helpers

    private static String label(Payment p) {
        return p.getItemTitle() == null ? "item" : "\"" + p.getItemTitle() + "\"";
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("error", message);
        return m;
    }
}
