package com.example.payment;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/** The "bids account": add tokens, see the balance and statement, take earnings out. */
@RestController
@RequestMapping("/api/wallet")
@RequiredArgsConstructor
public class WalletController {

    public record Amount(long amount) {}

    private final WalletService wallet;
    private final WalletTxnRepository txns;

    @Value("${app.max-top-up:100000}")
    private long maxTopUp;

    @GetMapping
    public Map<String, Object> get(@RequestHeader(value = "X-User-Id", required = false) String user) {
        String me = PaymentController.requireUser(user);
        return Map.of("userId", me, "balance", wallet.balance(me), "maxTopUp", maxTopUp);
    }

    /**
     * Fake payment gateway: every top-up succeeds. In production this is where a real provider
     * (Razorpay / Stripe / UPI) confirms the charge before the tokens are credited.
     */
    @PostMapping("/topup")
    public Map<String, Object> topUp(@RequestHeader(value = "X-User-Id", required = false) String user, @RequestBody Amount req) {
        String me = PaymentController.requireUser(user);
        if (req.amount() < 1 || req.amount() > maxTopUp)
            throw new ApiException(400, "You can add between 1 and " + maxTopUp + " tokens at a time");
        long balance = wallet.credit(me, req.amount(), WalletTxn.Kind.TOP_UP, null, "Tokens added");
        return Map.of("balance", balance);
    }

    @PostMapping("/withdraw")
    public Map<String, Object> withdraw(@RequestHeader(value = "X-User-Id", required = false) String user, @RequestBody Amount req) {
        String me = PaymentController.requireUser(user);
        if (req.amount() < 1) throw new ApiException(400, "Enter an amount to withdraw");
        long balance = wallet.debit(me, req.amount(), WalletTxn.Kind.WITHDRAWAL, null, "Withdrawn to your bank account");
        if (balance < 0) throw new ApiException(402, "You cannot withdraw more than your balance");
        return Map.of("balance", balance);
    }

    /** Statement, newest first. */
    @GetMapping("/transactions")
    public Map<String, Object> statement(@RequestHeader(value = "X-User-Id", required = false) String user,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        String me = PaymentController.requireUser(user);
        Page<WalletTxn> p = txns.findByUserIdOrderByIdDesc(me, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", p.getContent());
        out.put("page", p.getNumber());
        out.put("totalPages", p.getTotalPages());
        out.put("total", p.getTotalElements());
        return out;
    }
}
