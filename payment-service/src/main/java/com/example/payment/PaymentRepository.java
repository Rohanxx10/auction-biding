package com.example.payment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findFirstByAuctionIdAndUserIdAndStatus(Long auctionId, String userId, Payment.Status status);
    boolean existsByAuctionIdAndUserId(Long auctionId, String userId);
    List<Payment> findByUserIdOrderByIdDesc(String userId);
}
