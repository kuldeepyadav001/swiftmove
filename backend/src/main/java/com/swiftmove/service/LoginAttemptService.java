package com.swiftmove.service;

import com.swiftmove.model.User;
import com.swiftmove.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks failed login attempts per email and locks accounts temporarily.
 * Uses in-memory tracking — sufficient for single-instance deployment.
 * For multi-instance, replace with Redis.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private final UserRepository userRepository;

    @Value("${app.security.max-login-attempts:5}")
    private int maxAttempts;

    @Value("${app.security.lockout-duration-minutes:15}")
    private int lockoutMinutes;

    // email -> attempt tracking
    private final Map<String, LoginAttempt> attempts = new ConcurrentHashMap<>();

    public record LoginAttempt(int count, LocalDateTime lastAttempt, boolean locked) {}

    /**
     * Record a failed login attempt.
     */
    public void recordFailure(String email) {
        attempts.compute(email, (key, existing) -> {
            int count = (existing == null) ? 1 : existing.count() + 1;
            LocalDateTime now = LocalDateTime.now();
            boolean locked = count >= maxAttempts;

            if (locked) {
                log.warn("Account locked due to {} failed login attempts: {}", count, maskEmail(email));
            }

            return new LoginAttempt(count, now, locked);
        });
    }

    /**
     * Record a successful login — resets attempt counter.
     */
    public void recordSuccess(String email) {
        attempts.remove(email);
    }

    /**
     * Check if an account is currently locked.
     * @throws RuntimeException if locked, with message about remaining lockout time.
     */
    public void checkLockout(String email) {
        LoginAttempt attempt = attempts.get(email);
        if (attempt == null || !attempt.locked()) return;

        // Check if lockout has expired
        LocalDateTime lockExpiry = attempt.lastAttempt().plusMinutes(lockoutMinutes);
        if (LocalDateTime.now().isAfter(lockExpiry)) {
            // Lockout expired — reset
            attempts.remove(email);
            return;
        }

        long minutesLeft = java.time.Duration.between(LocalDateTime.now(), lockExpiry).toMinutes() + 1;
        throw new RuntimeException(
            "Account temporarily locked due to too many failed attempts. " +
            "Try again in " + minutesLeft + " minute" + (minutesLeft > 1 ? "s" : "") + "."
        );
    }

    /**
     * Get remaining attempts for an email (for UI feedback).
     */
    public int getRemainingAttempts(String email) {
        LoginAttempt attempt = attempts.get(email);
        if (attempt == null) return maxAttempts;
        return Math.max(0, maxAttempts - attempt.count());
    }

    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "***";
        String[] parts = email.split("@");
        String name = parts[0];
        if (name.length() <= 2) return "**@" + parts[1];
        return name.charAt(0) + "**@" + parts[1];
    }
}
