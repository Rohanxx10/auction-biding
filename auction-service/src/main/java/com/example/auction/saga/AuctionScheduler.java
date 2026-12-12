package com.example.auction.saga;

import com.example.auction.domain.SagaInstance;
import com.example.auction.domain.SagaStatus;
import com.example.auction.repo.AuctionRepository;
import com.example.auction.repo.SagaRepository;
import com.example.auction.service.AuctionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** Safe to run on several instances: closing is a conditional UPDATE, timeouts are guarded by @Version. */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuctionScheduler {

    private final AuctionRepository auctions;
    private final AuctionService auctionService;
    private final SagaRepository sagas;
    private final WinnerPaymentSaga saga;

    @Scheduled(fixedDelay = 1000)
    public void closeDueAuctions() {
        for (Long id : auctions.findDueIds(Instant.now())) {
            try {
                auctionService.close(id);
            } catch (Exception e) {
                log.error("Closing auction {} failed, will retry", id, e);
            }
        }
    }

    @Scheduled(fixedDelay = 5000)
    public void expireUnpaidWinners() {
        for (SagaInstance s : sagas.findByStatusAndPaymentDeadlineBefore(SagaStatus.AWAITING_PAYMENT, Instant.now())) {
            try {
                saga.onTimeout(s.getAuctionId());
            } catch (OptimisticLockingFailureException e) {
                log.info("Auction {}: payment arrived at the same moment as the timeout; other side won", s.getAuctionId());
            } catch (Exception e) {
                log.error("Timeout handling for auction {} failed, will retry", s.getAuctionId(), e);
            }
        }
    }
}
