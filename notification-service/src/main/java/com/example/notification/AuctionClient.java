package com.example.notification;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Declarative HTTP client. "auction-service" is resolved through Eureka + Spring Cloud LoadBalancer.
 * With spring.cloud.openfeign.circuitbreaker.enabled=true every call is wrapped in a Resilience4j circuit breaker;
 * when the call fails or the breaker is open the fallback below answers instead.
 */
@FeignClient(name = "auction-service", fallback = AuctionClient.Fallback.class)
public interface AuctionClient {

    record AuctionInfo(String title, String status) {}

    @GetMapping("/api/auctions/{id}")
    AuctionInfo get(@PathVariable("id") Long id);

    @Component
    class Fallback implements AuctionClient {
        @Override
        public AuctionInfo get(Long id) { return new AuctionInfo(null, null); }   // degrade to "#id" in the message
    }
}
