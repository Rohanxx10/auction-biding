package com.example.auction.repo;

import com.example.auction.domain.Auction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface AuctionRepository extends JpaRepository<Auction, Long>, JpaSpecificationExecutor<Auction> {

    /**
     * Atomic compare-and-set in the DB: succeeds only if still OPEN, not ended, the amount reaches the minimum
     * next bid, and the bidder is not the seller. This is the source of truth for "who is highest".
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
           update Auction a
              set a.highestBid = :amount, a.highestBidderId = :bidder,
                  a.nextMinBid = :amount + a.minIncrement, a.bidCount = a.bidCount + 1, a.version = a.version + 1
            where a.id = :id
              and a.status = com.example.auction.domain.AuctionStatus.OPEN
              and a.endTime > :now
              and a.nextMinBid <= :amount
              and a.sellerId <> :bidder
           """)
    int placeBid(@Param("id") Long id, @Param("amount") long amount,
                 @Param("bidder") String bidder, @Param("now") Instant now);

    /** Anti-sniping: if the end is closer than newEnd, push it out. Returns 1 when extended. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Auction a set a.endTime = :newEnd, a.version = a.version + 1 where a.id = :id and a.endTime < :newEnd")
    int extendIfInLastWindow(@Param("id") Long id, @Param("newEnd") Instant newEnd);

    /** Only one scheduler instance can flip OPEN -> CLOSED. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
           update Auction a set a.status = com.example.auction.domain.AuctionStatus.CLOSED, a.version = a.version + 1
            where a.id = :id
              and a.status = com.example.auction.domain.AuctionStatus.OPEN
              and a.endTime <= :now
           """)
    int closeIfDue(@Param("id") Long id, @Param("now") Instant now);

    /** Seller changed their mind: allowed only while nobody has bid. A bid arriving at the same time simply loses. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
           update Auction a set a.status = com.example.auction.domain.AuctionStatus.CANCELLED, a.version = a.version + 1
            where a.id = :id and a.sellerId = :seller and a.bidCount = 0
              and a.status = com.example.auction.domain.AuctionStatus.OPEN
           """)
    int cancelIfNoBids(@Param("id") Long id, @Param("seller") String seller);

    @Query("select a.id from Auction a where a.status = com.example.auction.domain.AuctionStatus.OPEN and a.endTime <= :now")
    List<Long> findDueIds(@Param("now") Instant now);

    List<Auction> findBySellerIdOrderByCreatedAtDesc(String sellerId);

    @Query("select a from Auction a where a.id in (select b.auctionId from Bid b where b.bidderId = :user) order by a.endTime desc")
    List<Auction> findBidOn(@Param("user") String user);
}
