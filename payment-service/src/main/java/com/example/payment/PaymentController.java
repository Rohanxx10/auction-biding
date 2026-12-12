package com.example.payment;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Winner payments. The money comes from the wallet (see WalletController to add tokens). */
@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    public record PaymentView(Long id, Long auctionId, String itemTitle, long amount, long fee, String status,
                              Instant deadline, Instant createdAt, Instant paidAt) {}

    private final PaymentService service;
    private final PaymentRepository payments;

    @PostMapping("/{auctionId}/pay")
    public ResponseEntity<Map<String, Object>> pay(@PathVariable Long auctionId,
                                                   @RequestHeader(value = "X-User-Id", required = false) String user) {
        PaymentService.Outcome o = service.pay(auctionId, requireUser(user));
        return ResponseEntity.status(o.status()).body(o.body());
    }

    /** "I do not want it": the item is offered to the next highest bidder right away. */
    @PostMapping("/{auctionId}/decline")
    public ResponseEntity<Map<String, Object>> decline(@PathVariable Long auctionId,
                                                       @RequestHeader(value = "X-User-Id", required = false) String user) {
        PaymentService.Outcome o = service.decline(auctionId, requireUser(user));
        return ResponseEntity.status(o.status()).body(o.body());
    }

    @GetMapping("/mine")
    public List<PaymentView> mine(@RequestHeader(value = "X-User-Id", required = false) String user) {
        return payments.findByUserIdOrderByIdDesc(requireUser(user)).stream()
                .map(p -> new PaymentView(p.getId(), p.getAuctionId(), p.getItemTitle(), p.getAmount(), p.getFee(),
                        p.getStatus().name(), p.getDeadline(), p.getCreatedAt(), p.getPaidAt()))
                .toList();
    }

    static String requireUser(String user) {
        if (user == null || user.isBlank()) throw new ApiException(401, "Sign in first");
        return user;
    }
}
