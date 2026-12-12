package com.example.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * Registration + login. Reached through the gateway at /auth/** (public) and /api/users/** (needs a token).
 * Passwords are hashed with BCrypt. Login errors are deliberately vague so nobody can probe which usernames exist.
 */
@RestController
public class AuthController {

    public record RegisterRequest(String username, String email, String fullName, String phone, String password) {}
    public record LoginRequest(String username, String password) {}
    public record Profile(String username, String email, String fullName, String phone, Instant joinedAt) {}
    public record AuthResponse(String token, Instant expiresAt, Profile user) {}

    private static final Pattern USERNAME = Pattern.compile("^[a-z0-9_]{3,20}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Pattern PHONE = Pattern.compile("^[0-9+\\-\\s]{7,20}$");

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtEncoder jwt;
    private final Duration ttl;
    private final String dummyHash;

    public AuthController(UserRepository users, PasswordEncoder encoder, JwtEncoder jwt,
                          @Value("${app.jwt-ttl:1h}") Duration ttl) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.ttl = ttl;
        this.dummyHash = encoder.encode("not-a-real-password");   // compared when the username does not exist (same timing)
    }

    @PostMapping("/auth/register")
    public ResponseEntity<AuthResponse> register(@RequestBody RegisterRequest r) {
        String username = r.username() == null ? "" : r.username().trim().toLowerCase();
        String email = r.email() == null ? "" : r.email().trim().toLowerCase();
        String fullName = r.fullName() == null ? "" : r.fullName().trim();
        String phone = r.phone() == null || r.phone().isBlank() ? null : r.phone().trim();

        if (!USERNAME.matcher(username).matches())
            throw new ApiException(400, "Username must be 3-20 characters: letters, numbers or underscore");
        if (!EMAIL.matcher(email).matches() || email.length() > 120)
            throw new ApiException(400, "Enter a valid email address");
        if (fullName.length() < 2 || fullName.length() > 80)
            throw new ApiException(400, "Enter your full name");
        if (phone != null && !PHONE.matcher(phone).matches())
            throw new ApiException(400, "Enter a valid phone number or leave it empty");
        String pw = r.password() == null ? "" : r.password();
        if (pw.length() < 8 || pw.length() > 72 || pw.chars().noneMatch(Character::isLetter) || pw.chars().noneMatch(Character::isDigit))
            throw new ApiException(400, "Password must be 8-72 characters and contain a letter and a number");

        if (users.existsByUsername(username)) throw new ApiException(409, "That username is already taken");
        if (users.existsByEmail(email)) throw new ApiException(409, "An account with this email already exists");

        UserAccount u = new UserAccount();
        u.setUsername(username);
        u.setEmail(email);
        u.setFullName(fullName);
        u.setPhone(phone);
        u.setPasswordHash(encoder.encode(pw));
        try {
            u = users.save(u);
        } catch (DataIntegrityViolationException e) {            // two people registering the same name at once
            throw new ApiException(409, "That username or email is already taken");
        }
        return ResponseEntity.status(201).body(issue(u));
    }

    @PostMapping("/auth/login")
    public AuthResponse login(@RequestBody LoginRequest r) {
        String username = r.username() == null ? "" : r.username().trim().toLowerCase();
        UserAccount u = users.findByUsername(username).orElse(null);
        boolean ok = encoder.matches(r.password() == null ? "" : r.password(), u == null ? dummyHash : u.getPasswordHash());
        if (u == null || !ok) throw new ApiException(401, "Invalid username or password");
        return issue(u);
    }

    /** Needs a valid token: the gateway rejects anonymous calls and sets X-User-Id from the verified token. */
    @GetMapping("/api/users/me")
    public Profile me(@RequestHeader(value = "X-User-Id", required = false) String userId) {
        if (userId == null) throw new ApiException(401, "Sign in first");
        UserAccount u = users.findByUsername(userId).orElseThrow(() -> new ApiException(404, "Account not found"));
        return profile(u);
    }

    private AuthResponse issue(UserAccount u) {
        Instant now = Instant.now();
        Instant exp = now.plus(ttl);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("auction-platform")
                .subject(u.getUsername())
                .issuedAt(now)
                .expiresAt(exp)
                .build();
        String token = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new AuthResponse(token, exp, profile(u));
    }

    private static Profile profile(UserAccount u) {
        return new Profile(u.getUsername(), u.getEmail(), u.getFullName(), u.getPhone(), u.getCreatedAt());
    }
}
