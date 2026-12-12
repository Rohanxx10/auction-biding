package com.example.auction.service;

import com.example.auction.event.DomainEvent;
import com.example.auction.event.EventTypes;
import com.example.auction.config.AppProperties;
import com.example.auction.domain.Auction;
import com.example.auction.domain.AuctionStatus;
import com.example.auction.domain.Bid;
import com.example.auction.repo.AuctionRepository;
import com.example.auction.repo.BidRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Bidding rules: the first bid must be at least the starting price, every later bid must beat the current
 * highest by at least the seller's minimum raise, and sellers cannot bid on their own item.
 *
 * Two layers of protection against 100 simultaneous bids:
 *  1. Redis Lua script = atomic "if amount >= floor then floor = amount + increment". Redis holds the FLOOR (the
 *     smallest acceptable next bid). Equal bids: first one wins, the rest are below the new floor. Losers never touch the DB.
 *  2. DB conditional UPDATE (... where next_min_bid <= :amount and status = OPEN and end_time > now)
 *     = the source of truth. It also protects against Redis restarts / closed auctions.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class BidService {

    private static final RedisScript<Long> RAISE_FLOOR = new DefaultRedisScript<>("""
            local floor = redis.call('GET', KEYS[1])
            if not floor then return -1 end
            if tonumber(ARGV[1]) >= tonumber(floor) then
              redis.call('SET', KEYS[1], string.format('%d', tonumber(ARGV[1]) + tonumber(ARGV[2])))
              return 1
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final AuctionRepository auctions;
    private final BidRepository bids;
    private final EventPublisher events;
    private final TransactionTemplate tx;
    private final AppProperties props;

    public static String key(Long auctionId) { return "auction:" + auctionId + ":floor"; }

    public BidResult placeBid(Long auctionId, String bidderId, long amount) {
        if (amount <= 0 || amount > AuctionService.MAX_PRICE) return BidResult.rejected("Enter a bid between 1 and " + AuctionService.MAX_PRICE + " tokens");

        Auction a = auctions.findById(auctionId).orElseThrow(() -> notFound(auctionId));
        if (a.getStatus() != AuctionStatus.OPEN || !a.getEndTime().isAfter(Instant.now()))
            return BidResult.rejected("This auction has ended");
        if (bidderId.equals(a.getSellerId())) return BidResult.rejected("You cannot bid on your own item");
        if (bidderId.equals(a.getHighestBidderId())) return BidResult.rejected("You are already the highest bidder");

        long gate = raiseFloor(auctionId, amount, a.getMinIncrement());
        if (gate == -1) {                       // key missing (new Redis / evicted) -> rebuild from DB, retry once
            warmUp(auctionId);
            gate = raiseFloor(auctionId, amount, a.getMinIncrement());
        }
        if (gate == 0) return BidResult.rejected("Your bid must be at least " + currentFloor(auctionId, a) + " tokens");

        try {
            return tx.execute(status -> persist(auctionId, bidderId, amount));
        } catch (RuntimeException e) {
            redis.delete(key(auctionId));       // Redis may be ahead of DB -> force rebuild from DB on next bid
            throw e;
        }
    }

    private BidResult persist(Long auctionId, String bidderId, long amount) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        String previousLeader = auctions.findById(auctionId).orElseThrow(() -> notFound(auctionId)).getHighestBidderId();

        if (auctions.placeBid(auctionId, amount, bidderId, now) == 0) {
            redis.delete(key(auctionId));       // the DB said no: rebuild the floor from the DB next time
            return BidResult.rejected("Someone bid first, or the auction just ended. Check the new price and try again");
        }
        boolean extended = auctions.extendIfInLastWindow(auctionId, now.plus(props.getSnipeWindow())) > 0;
        bids.save(new Bid(auctionId, bidderId, amount));

        Instant endTime = auctions.findById(auctionId).orElseThrow().getEndTime();
        events.auction(DomainEvent.of(EventTypes.BID_PLACED, auctionId, bidderId, amount, endTime, null));
        if (extended) {
            events.auction(DomainEvent.of(EventTypes.AUCTION_EXTENDED, auctionId, null, null, endTime, "Bid in last minute"));
        }
        if (previousLeader != null && !previousLeader.equals(bidderId)) {
            events.auction(DomainEvent.of(EventTypes.OUTBID, auctionId, previousLeader, amount, null, null));
        }
        return BidResult.accepted(amount, endTime);
    }

    private long raiseFloor(Long auctionId, long amount, long increment) {
        Long r = redis.execute(RAISE_FLOOR, List.of(key(auctionId)), String.valueOf(amount), String.valueOf(increment));
        return r == null ? 0 : r;
    }

    private void warmUp(Long auctionId) {
        Auction a = auctions.findById(auctionId).orElseThrow(() -> notFound(auctionId));
        redis.opsForValue().setIfAbsent(key(auctionId), String.valueOf(a.getNextMinBid()));
    }

    private long currentFloor(Long auctionId, Auction fallback) {
        try {
            String v = redis.opsForValue().get(key(auctionId));
            if (v != null) return Long.parseLong(v);
        } catch (RuntimeException ignored) { /* fall through to the DB value */ }
        return auctions.findById(auctionId).map(Auction::getNextMinBid).orElse(fallback.getNextMinBid());
    }

    private static NoSuchElementException notFound(Long id) { return new NoSuchElementException("Auction " + id + " not found"); }
}
