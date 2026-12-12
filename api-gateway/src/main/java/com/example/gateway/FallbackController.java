package com.example.gateway;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.Map;

/** Target of the CircuitBreaker filter's fallbackUri: a clean 503 instead of a hanging or failing request. */
@RestController
public class FallbackController {

    @RequestMapping("/fallback/{service}")
    public Mono<ResponseEntity<Map<String, String>>> fallback(@PathVariable String service) {
        return Mono.just(ResponseEntity.status(503)
                .body(Map.of("error", service + " is temporarily unavailable, please retry shortly")));
    }
}
