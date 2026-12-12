package com.example.gateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Gateway = the only place that validates tokens.
 * Public: register/login, WebSocket handshakes, and READING auctions and pictures. The web frontend is a separate
 * project that calls this gateway from its own origin (see CORS in application.yml).
 * Everything that changes state, or is personal (wallet, payments, notifications, "my" lists), needs a JWT.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)          // stateless API, bearer tokens only
                .authorizeExchange(auth -> auth
                        .pathMatchers(HttpMethod.OPTIONS).permitAll()  // CORS preflight
                        .pathMatchers("/auth/**", "/fallback/**", "/ws/**", "/actuator/health").permitAll()
                        .pathMatchers(HttpMethod.GET, "/api/auctions/my/**").authenticated()          // personal lists
                        .pathMatchers(HttpMethod.GET, "/api/auctions/**").permitAll()                 // browse + pictures
                        .anyExchange().authenticated())                // create auction, bid, wallet, pay, inbox ...
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .build();
    }
}
