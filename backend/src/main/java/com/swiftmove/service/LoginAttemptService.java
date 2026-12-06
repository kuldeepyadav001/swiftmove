package com.swiftmove.service;

import com.swiftmove.exception.SwiftMoveException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tracks failed login attempts per email and locks accounts temporarily.
 * Uses in-memory tracking — sufficient for single-instance deployment.
 * For multi-instance, replace with Redis.
 * 
 * Security Features:
 * - Automatic cleanup of expired entries (prevents memory leaks)
 * - Configurable lockout duration and max attempts
 * - Detailed security audit logging
 * - Thread-safe implementation
 */
@Slf4j
@Service
public class LoginAttemptService {

    @Value("${app.security.max-login-attempts:5}")
    private int maxAttempts;

    @Value("${app.security.lockout-duration-minutes:15}")
    private int lockoutMinutes;

    // email -> attempt tracking
    private final Map<String, LoginAttempt> attempts = new ConcurrentHashMap<>();
    
    // Metrics for monitoring
    private final AtomicInteger totalLockouts = new AtomicInteger(0);
    private final AtomicInteger totalFailedAttempts = new AtomicInteger(0);

    public record LoginAttempt(
        int count, 
        LocalDateTime lastAttempt, 
        boolean locked,
        String ipAddress  // Track IP for additional security
    ) {}

    /**
     * Record a failed login attempt.
     * @param email User's email
     * @param ipAddress Client's IP address (for audit trail)
     */
    public void recordFailure(String email, String ipAddress) {
        if (email == null || email.trim().isEmpty()) {
            log.warn("Attempted to record failure for null/empty email");
            return;
        }

        final String normalizedEmail = email.toLowerCase().trim();
        totalFailedAttempts.incrementAndGet();

        attempts.compute(normalizedEmail, (key, existing) -> {
            int count = (existing == null) ? 1 : existing.count() + 1;
            LocalDateTime now = LocalDateTime.now();
            boolean locked = count >= maxAttempts;

            if (locked && (existing == null || !existing.locked())) {
                // First time locking this account
                totalLockouts.incrementAndGet();
                log.error("🔒 ACCOUNT LOCKED | Email: {} | IP: {} | Failed Attempts: {} | Duration: {} minutes", 
                    maskEmail(normalizedEmail), ipAddress, count, lockoutMinutes);
            } else if (!locked) {
                log.warn("❌ Failed login attempt | Email: {} | IP: {} | Attempts: {}/{}", 
                    maskEmail(normalizedEmail), ipAddress, count, maxAttempts);
            }

            return new LoginAttempt(count, now, locked, ipAddress);
        });
    }

    /**
     * Record a successful login — resets attempt counter.
     */
    public void recordSuccess(String email) {
        if (email == null || email.trim().isEmpty()) {
            return;
        }

        email = email.toLowerCase().trim();
        LoginAttempt removed = attempts.remove(email);
        
        if (removed != null && removed.count() > 0) {
            log.info("✅ Successful login after {} failed attempts | Email: {}", 
                removed.count(), maskEmail(email));
        }
    }

    /**
     * Check if an account is currently locked.
     * @throws SwiftMoveException if locked, with message about remaining lockout time.
     */
    public void checkLockout(String email) {
        if (email == null || email.trim().isEmpty()) {
            return;
        }

        email = email.toLowerCase().trim();
        LoginAttempt attempt = attempts.get(email);
        
        if (attempt == null || !attempt.locked()) {
            return;
        }

        // Check if lockout has expired
        LocalDateTime lockExpiry = attempt.lastAttempt().plusMinutes(lockoutMinutes);
        LocalDateTime now = LocalDateTime.now();
        
        if (now.isAfter(lockExpiry)) {
            // Lockout expired — reset
            attempts.remove(email);
            log.info("🔓 Account lockout expired | Email: {}", maskEmail(email));
            return;
        }

        long minutesLeft = java.time.Duration.between(now, lockExpiry).toMinutes() + 1;
        
        log.warn("🚫 Login attempt blocked - account locked | Email: {} | Minutes remaining: {}", 
            maskEmail(email), minutesLeft);
        
        throw new SwiftMoveException(
            "Account temporarily locked due to too many failed attempts. " +
            "Try again in " + minutesLeft + " minute" + (minutesLeft > 1 ? "s" : "") + "."
        );
    }

    /**
     * Get remaining attempts for an email (for UI feedback).
     */
    public int getRemainingAttempts(String email) {
        if (email == null || email.trim().isEmpty()) {
            return maxAttempts;
        }

        email = email.toLowerCase().trim();
        LoginAttempt attempt = attempts.get(email);
        
        if (attempt == null) {
            return maxAttempts;
        }
        
        return Math.max(0, maxAttempts - attempt.count());
    }

    /**
     * Check if an account is currently locked (without throwing exception).
     */
    public boolean isLocked(String email) {
        if (email == null || email.trim().isEmpty()) {
            return false;
        }

        email = email.toLowerCase().trim();
        LoginAttempt attempt = attempts.get(email);
        
        if (attempt == null || !attempt.locked()) {
            return false;
        }

        // Check if lockout has expired
        LocalDateTime lockExpiry = attempt.lastAttempt().plusMinutes(lockoutMinutes);
        return LocalDateTime.now().isBefore(lockExpiry);
    }

    /**
     * Get lockout details for an account (for admin dashboard).
     */
    public Map<String, Object> getLockoutDetails(String email) {
        if (email == null || email.trim().isEmpty()) {
            return Map.of("locked", false);
        }

        email = email.toLowerCase().trim();
        LoginAttempt attempt = attempts.get(email);
        
        if (attempt == null || !attempt.locked()) {
            return Map.of("locked", false);
        }

        LocalDateTime lockExpiry = attempt.lastAttempt().plusMinutes(lockoutMinutes);
        long minutesLeft = Math.max(0, 
            java.time.Duration.between(LocalDateTime.now(), lockExpiry).toMinutes() + 1);

        return Map.of(
            "locked", true,
            "failedAttempts", attempt.count(),
            "lastAttempt", attempt.lastAttempt().toString(),
            "minutesRemaining", minutesLeft,
            "ipAddress", attempt.ipAddress() != null ? attempt.ipAddress() : "unknown"
        );
    }

    /**
     * Get security metrics (for monitoring dashboard).
     */
    public Map<String, Integer> getSecurityMetrics() {
        return Map.of(
            "totalLockouts", totalLockouts.get(),
            "totalFailedAttempts", totalFailedAttempts.get(),
            "currentlyLockedAccounts", (int) attempts.values().stream()
                .filter(a -> a.locked() && 
                    LocalDateTime.now().isBefore(a.lastAttempt().plusMinutes(lockoutMinutes)))
                .count()
        );
    }

    /**
     * Scheduled cleanup of expired entries (runs every 10 minutes).
     * Prevents memory leaks from accumulating old attempt records.
     */
    @Scheduled(fixedRate = 600000) // 10 minutes
    public void cleanupExpiredEntries() {
        int initialSize = attempts.size();
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(lockoutMinutes);
        
        attempts.entrySet().removeIf(entry -> {
            LoginAttempt attempt = entry.getValue();
            // Remove if: not locked AND older than lockout duration
            return !attempt.locked() && attempt.lastAttempt().isBefore(cutoff);
        });
        
        int removed = initialSize - attempts.size();
        if (removed > 0) {
            log.info("🧹 Cleaned up {} expired login attempt records", removed);
        }
    }

    /**
     * Manual cleanup method (for testing or admin use).
     */
    public void clearAllAttempts() {
        int size = attempts.size();
        attempts.clear();
        log.info("🗑️ Cleared all {} login attempt records", size);
    }

    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "***";
        String[] parts = email.split("@");
        String name = parts[0];
        if (name.length() <= 2) return "**@" + parts[1];
        return name.charAt(0) + "**@" + parts[1];
    }
}
