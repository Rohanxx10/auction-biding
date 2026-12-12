package com.example.auction.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Rebound automatically after POST /actuator/refresh, so reading it at call time sees new values. */
@Component
@ConfigurationProperties(prefix = "app")
@Getter @Setter
public class AppProperties {
    private Duration paymentWindow = Duration.ofMinutes(15);
    private Duration snipeWindow = Duration.ofMinutes(1);
    private String uploadDir = "./uploads";
    private int maxImages = 5;
}
