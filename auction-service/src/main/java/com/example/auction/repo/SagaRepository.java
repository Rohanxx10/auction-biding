package com.example.auction.repo;

import com.example.auction.domain.SagaInstance;
import com.example.auction.domain.SagaStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface SagaRepository extends JpaRepository<SagaInstance, Long> {
    List<SagaInstance> findByStatusAndPaymentDeadlineBefore(SagaStatus status, Instant now);
}
