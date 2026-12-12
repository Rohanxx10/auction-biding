package com.example.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findTop50ByUserIdOrderByIdDesc(String userId);

    long countByUserIdAndSeenFalse(String userId);

    @Modifying
    @Query("update Notification n set n.seen = true where n.userId = :user and n.seen = false")
    int markAllSeen(@Param("user") String user);
}
