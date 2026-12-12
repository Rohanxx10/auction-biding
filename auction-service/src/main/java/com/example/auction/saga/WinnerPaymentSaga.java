package com.example.auction.saga;

import com.example.auction.event.DomainEvent;
import com.example.auction.event.EventTypes;
import com.example.auction.config.AppProperties;
import com.example.auction.domain.*;
import com.example.auction.repo.AuctionRepository;
import com.example.auction.repo.BidRepository;
import com.example.auction.repo.SagaRepository;
import com.example.auction.service.EventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Orchestrated saga: "sell the item to a bidder who actually pays".
 *
 *  step 1  pick best remaining bidder        -> command PAYMENT_REQUESTED (+ notify winner)
 *  step 2a payment completed in time         -> SOLD                          (saga COMPLETED)
 *  step 2b payment failed OR 15 min timeout  -> COMPENSATE:
 *            - mark all bids of that bidder DEFAULTED
 *            - command PAYMENT_CANCELLED (payment service drops the pending charge)
 *            - notify bidder "you defaulted"
 *            - go back to step 1 with the next-highest bidder
 *  no bidders left, or the best one is under the reserve price -> UNSOLD   (saga FAILED)
 *
 * Every transition is a guarded state change on SagaInstance (@Version). If "payment completed" and
 * "timeout" fire at the same instant, exactly one commits; the other sees a stale state and is ignored.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WinnerPaymentSaga {

    private final SagaRepository sagas;
    private final BidRepository bids;
    private final AuctionRepository auctions;
    private final EventPublisher events;
    private final AppProperties props;

    @Transactional
    public void start(Long auctionId) {
        SagaInstance saga = new SagaInstance();
        saga.setAuctionId(auctionId);
        offerToNextBidder(saga);
    }

    @Transactional
    public void onPaymentCompleted(Long auctionId, String userId) {
        Optional<SagaInstance> found = sagas.findById(auctionId);
        if (found.isPresent() && isCurrent(found.get(), userId)) {
            SagaInstance saga = found.get();
            saga.setStatus(SagaStatus.COMPLETED);
            Auction a = auctions.findById(auctionId).orElseThrow();
            a.setStatus(AuctionStatus.SOLD);
            a.setWinnerId(userId);
            events.auction(DomainEvent.of(EventTypes.AUCTION_SOLD, auctionId, userId, saga.getCurrentAmount(), null, a.getTitle()));
            // tell the seller, and tell the payment service to release the held money to the seller (minus the platform fee)
            events.auction(new DomainEvent(EventTypes.ITEM_SOLD, auctionId, a.getSellerId(), saga.getCurrentAmount(), null, a.getTitle(), a.getSellerId()));
            events.paymentCommand(new DomainEvent(EventTypes.PAYOUT_REQUESTED, auctionId, userId, saga.getCurrentAmount(), null, a.getTitle(), a.getSellerId()));
            return;
        }
        boolean duplicate = found.isPresent() && found.get().getStatus() == SagaStatus.COMPLETED
                && userId.equals(found.get().getCurrentBidderId());
        if (!duplicate) {
            // money was taken but the saga already moved on (late payment) -> compensate with a refund
            log.warn("Late/stale payment for auction {} user {} -> refund", auctionId, userId);
            events.paymentCommand(DomainEvent.of(EventTypes.REFUND_REQUESTED, auctionId, userId, null, null, "late payment"));
        }
    }

    @Transactional
    public void onPaymentFailed(Long auctionId, String userId, String reason) {
        sagas.findById(auctionId)
                .filter(s -> isCurrent(s, userId))
                .ifPresentOrElse(s -> compensate(s, reason == null ? "payment failed" : reason),
                                 () -> log.info("Ignoring stale PAYMENT_FAILED for auction {}", auctionId));
    }

    @Transactional
    public void onTimeout(Long auctionId) {
        sagas.findById(auctionId)
                .filter(s -> s.getStatus() == SagaStatus.AWAITING_PAYMENT && s.getPaymentDeadline().isBefore(Instant.now()))
                .ifPresent(s -> compensate(s, "payment window expired"));
    }

    // ------------------------------------------------------------------ internals

    private boolean isCurrent(SagaInstance s, String userId) {
        return s.getStatus() == SagaStatus.AWAITING_PAYMENT && userId.equals(s.getCurrentBidderId());
    }

    private void compensate(SagaInstance saga, String reason) {
        Long auctionId = saga.getAuctionId();
        String defaulter = saga.getCurrentBidderId();
        log.info("Compensating auction {}: {} defaulted ({})", auctionId, defaulter, reason);

        bids.markDefaulted(auctionId, defaulter);
        events.paymentCommand(DomainEvent.of(EventTypes.PAYMENT_CANCELLED, auctionId, defaulter, null, null, reason));
        events.auction(DomainEvent.of(EventTypes.PAYMENT_DEFAULTED, auctionId, defaulter, null, null, reason));
        offerToNextBidder(saga);
    }

    private void offerToNextBidder(SagaInstance saga) {
        Long auctionId = saga.getAuctionId();
        Auction a = auctions.findById(auctionId).orElseThrow();
        Optional<Bid> next = bids.findFirstByAuctionIdAndStatusOrderByAmountDescIdAsc(auctionId, BidStatus.ACCEPTED);

        // nobody left to ask, or the best remaining offer is under the seller's hidden reserve price
        boolean belowReserve = next.isPresent() && a.getReservePrice() != null && next.get().getAmount() < a.getReservePrice();
        if (next.isEmpty() || belowReserve) {
            saga.setStatus(SagaStatus.FAILED);
            sagas.save(saga);
            a.setStatus(AuctionStatus.UNSOLD);
            String why = next.isEmpty() ? (saga.getAttempt() == 0 ? "There were no bids" : "No bidder completed the payment")
                                        : "The reserve price was not met";
            events.auction(new DomainEvent(EventTypes.AUCTION_UNSOLD, auctionId, a.getSellerId(), null, null, why, a.getSellerId()));
            return;
        }

        Bid bid = next.get();
        Instant deadline = Instant.now().plus(props.getPaymentWindow());
        saga.setAttempt(saga.getAttempt() + 1);
        saga.setStatus(SagaStatus.AWAITING_PAYMENT);
        saga.setCurrentBidderId(bid.getBidderId());
        saga.setCurrentAmount(bid.getAmount());
        saga.setPaymentDeadline(deadline);
        sagas.save(saga);

        // the payment service learns the item title and the seller from this command; detail = title
        events.paymentCommand(new DomainEvent(EventTypes.PAYMENT_REQUESTED, auctionId, bid.getBidderId(), bid.getAmount(), deadline, a.getTitle(), a.getSellerId()));
        // detail = which attempt this is (1 = top bidder, 2 = second chance, ...), the notification wording depends on it
        events.auction(new DomainEvent(EventTypes.WINNER_SELECTED, auctionId, bid.getBidderId(), bid.getAmount(), deadline, String.valueOf(saga.getAttempt()), a.getSellerId()));
    }
}
