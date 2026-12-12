package com.example.user;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A registered person. The username is the identity used by every other service (JWT subject = X-User-Id). */
@Entity
@Table(name = "users",
       uniqueConstraints = { @UniqueConstraint(name = "uk_user_username", columnNames = "username"),
                             @UniqueConstraint(name = "uk_user_email", columnNames = "email") })
@Getter @Setter @NoArgsConstructor
public class UserAccount {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 30)
    private String username;          // stored lower-case
    @Column(nullable = false, length = 120)
    private String email;             // stored lower-case
    @Column(nullable = false, length = 80)
    private String fullName;
    @Column(length = 20)
    private String phone;
    @Column(nullable = false)
    private String passwordHash;      // BCrypt, never returned by the API
    private Instant createdAt = Instant.now();
}
