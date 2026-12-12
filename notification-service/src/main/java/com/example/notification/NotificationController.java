package com.example.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** My inbox. The gateway checks the token and sets X-User-Id. */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationRepository repo;

    @GetMapping
    public List<Notification> mine(@RequestHeader(value = "X-User-Id", required = false) String user) {
        return repo.findTop50ByUserIdOrderByIdDesc(requireUser(user));
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread(@RequestHeader(value = "X-User-Id", required = false) String user) {
        return Map.of("count", repo.countByUserIdAndSeenFalse(requireUser(user)));
    }

    @PostMapping("/read-all")
    @Transactional
    public ResponseEntity<Void> readAll(@RequestHeader(value = "X-User-Id", required = false) String user) {
        repo.markAllSeen(requireUser(user));
        return ResponseEntity.noContent().build();
    }

    private static String requireUser(String user) {
        if (user == null || user.isBlank()) throw new ApiException(401, "Sign in first");
        return user;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, String>> api(ApiException e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", e.getMessage()));
    }
}
