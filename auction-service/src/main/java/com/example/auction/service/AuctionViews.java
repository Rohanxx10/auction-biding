package com.example.auction.service;

import com.example.auction.domain.*;
import com.example.auction.repo.BidRepository;
import com.example.auction.repo.SagaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class AuctionViews {

    private final BidRepository bids;
    private final SagaRepository sagas;

    public AuctionView of(Auction a, String viewer) {
        AuctionView.PayInfo pay = null;
        SagaInstance saga = null;
        if (a.getStatus() == AuctionStatus.CLOSED) {
            saga = sagas.findById(a.getId()).orElse(null);
            if (saga != null && saga.getStatus() == SagaStatus.AWAITING_PAYMENT) {
                pay = new AuctionView.PayInfo(mask(saga.getCurrentBidderId()), saga.getCurrentAmount(),
                        saga.getPaymentDeadline(), saga.getAttempt(),
                        viewer != null && viewer.equals(saga.getCurrentBidderId()));
            }
        }
        Boolean reserveMet = a.getReservePrice() == null ? null
                : (a.getBidCount() > 0 && a.getHighestBid() >= a.getReservePrice());
        List<String> urls = a.getImages().stream()
                .map(n -> "/api/auctions/" + a.getId() + "/images/" + n).toList();

        return new AuctionView(a.getId(), a.getTitle(), a.getDescription(), a.getCategory(), a.getItemCondition(),
                a.getLocation(), a.getSellerId(), urls,
                a.getStartingPrice(), a.getHighestBid(), a.getMinIncrement(), a.getNextMinBid(), a.getBidCount(),
                mask(a.getHighestBidderId()), a.getReservePrice() != null, reserveMet,
                a.getCreatedAt(), a.getEndTime(), a.getStatus(),
                a.getStatus() == AuctionStatus.SOLD ? mask(a.getWinnerId()) : null,
                pay, viewer == null ? null : viewerState(a, viewer, saga));
    }

    public List<AuctionView.BidView> bidHistory(Long auctionId, String viewer) {
        return bids.findByAuctionIdOrderByAmountDescIdAsc(auctionId).stream()
                .map(b -> new AuctionView.BidView(mask(b.getBidderId()), b.getBidderId().equals(viewer),
                        b.getAmount(), b.getCreatedAt(), b.getStatus().name()))
                .toList();
    }

    /**
     * The viewer's personal situation, so the page does not have to work it out:
     * SELLER | LEADING | OUTBID | MUST_PAY | WAITING | WON | DEFAULTED | LOST | NONE
     */
    private String viewerState(Auction a, String viewer, SagaInstance saga) {
        if (viewer.equals(a.getSellerId())) return "SELLER";
        boolean hasBid = bids.existsByAuctionIdAndBidderId(a.getId(), viewer);
        boolean defaulted = hasBid && bids.existsByAuctionIdAndBidderIdAndStatus(a.getId(), viewer, BidStatus.DEFAULTED);
        return switch (a.getStatus()) {
            case OPEN -> viewer.equals(a.getHighestBidderId()) ? "LEADING" : hasBid ? "OUTBID" : "NONE";
            case CLOSED -> saga != null && saga.getStatus() == SagaStatus.AWAITING_PAYMENT && viewer.equals(saga.getCurrentBidderId()) ? "MUST_PAY"
                    : defaulted ? "DEFAULTED" : hasBid ? "WAITING" : "NONE";
            case SOLD -> viewer.equals(a.getWinnerId()) ? "WON" : defaulted ? "DEFAULTED" : hasBid ? "LOST" : "NONE";
            case UNSOLD -> defaulted ? "DEFAULTED" : hasBid ? "LOST" : "NONE";
            case CANCELLED -> "NONE";
        };
    }

    /** "alice" -> "a***e": enough to recognise yourself, not enough to identify someone else. */
    public static String mask(String user) {
        if (user == null || user.isEmpty()) return null;
        if (user.length() <= 2) return user.charAt(0) + "***";
        return user.charAt(0) + "***" + user.charAt(user.length() - 1);
    }
}
