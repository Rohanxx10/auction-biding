package com.example.auction.repo;

import com.example.auction.domain.Bid;
import com.example.auction.domain.BidStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BidRepository extends JpaRepository<Bid, Long> {

    /** Next in line: highest remaining amount (ties -> earliest bid). */
    Optional<Bid> findFirstByAuctionIdAndStatusOrderByAmountDescIdAsc(Long auctionId, BidStatus status);

    List<Bid> findByAuctionIdOrderByAmountDescIdAsc(Long auctionId);

    boolean existsByAuctionIdAndBidderId(Long auctionId, String bidderId);

    boolean existsByAuctionIdAndBidderIdAndStatus(Long auctionId, String bidderId, BidStatus status);

    /** How many different people were asked and did not pay. */
    @Query("select count(distinct b.bidderId) from Bid b where b.auctionId = :auctionId and b.status = com.example.auction.domain.BidStatus.DEFAULTED")
    long countDefaulters(@Param("auctionId") Long auctionId);

    /** A bidder who defaults loses ALL their bids on that auction. */
    @Modifying(flushAutomatically = true)
    @Query("""
           update Bid b set b.status = com.example.auction.domain.BidStatus.DEFAULTED
            where b.auctionId = :auctionId and b.bidderId = :bidderId
              and b.status = com.example.auction.domain.BidStatus.ACCEPTED
           """)
    int markDefaulted(@Param("auctionId") Long auctionId, @Param("bidderId") String bidderId);
}
