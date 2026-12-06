package com.swiftmove.service;

import com.swiftmove.model.OtpToken;
import com.swiftmove.model.User;
import com.swiftmove.repository.OtpRepository;
import com.swiftmove.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class OtpService {

    private final OtpRepository   otpRepository;
    private final UserRepository  userRepository;
    private final EmailService    emailService;
    private final PasswordEncoder passwordEncoder;

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Step 1: Request OTP.
     * Security fix: Always returns success message to prevent email enumeration.
     * If email doesn't exist, we silently return without sending email.
     */
    public Map<String, String> requestOtp(String email) {
        // Always return the same response — don't reveal if email exists
        String maskedEmail = maskEmail(email);

        userRepository.findByEmail(email).ifPresent(user -> {
            // Delete any existing OTPs for this email
            otpRepository.deleteAllByEmail(email);

            // Generate 6-digit OTP
            String otp = String.format("%06d", RANDOM.nextInt(1_000_000));

            // Save to MongoDB
            otpRepository.save(OtpToken.create(email, otp));

            // Send email
            emailService.sendOtp(email, user.getName(), otp);

            log.info("Password reset OTP sent to user {}", user.getId());
        });

        // Always return success — prevents email enumeration
        return Map.of(
            "message", "If an account exists with that email, an OTP has been sent.",
            "email",   maskedEmail
        );
    }

    /**
     * Step 2: Verify OTP.
     * Note: We don't consume the OTP here because the frontend calls
     * /verify-otp first, then /reset-password with the same OTP.
     * The OTP is consumed in resetPassword() after successful password change.
     */
    public Map<String, String> verifyOtp(String email, String otp) {
        validateOtp(email, otp);

        return Map.of(
            "message", "OTP verified successfully",
            "email",   email
        );
    }

    /**
     * Step 3: Reset password.
     * OTP is consumed (deleted) only after successful password change.
     */
    public Map<String, String> resetPassword(String email, String otp, String newPassword) {
        // Validate OTP at the final sensitive action
        validateOtp(email, otp);

        // Validate password strength
        if (newPassword == null || newPassword.length() < 8) {
            throw new RuntimeException("Password must be at least 8 characters.");
        }

        // Update password
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found."));

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);

        // Consume / clean up OTPs only after successful password change
        otpRepository.deleteAllByEmail(email);

        log.info("Password reset successful for user {}", user.getId());

        return Map.of("message", "Password reset successfully. You can now log in.");
    }

    private OtpToken validateOtp(String email, String otp) {
        if (email == null || email.isBlank()) {
            throw new RuntimeException("Email is required.");
        }
        if (otp == null || otp.isBlank()) {
            throw new RuntimeException("OTP is required.");
        }

        OtpToken token = otpRepository
                .findTopByEmailAndUsedFalseOrderByCreatedAtDesc(email)
                .orElseThrow(() -> new RuntimeException(
                    "No OTP found. Please request a new one."));

        if (token.isExpired()) {
            otpRepository.deleteAllByEmail(email);
            throw new RuntimeException("OTP has expired. Please request a new one.");
        }

        if (!token.getOtp().equals(otp)) {
            throw new RuntimeException("Incorrect OTP. Please try again.");
        }

        return token;
    }

    // ── Helper ────────────────────────────────────────────────────────────────
    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "***";
        String[] parts = email.split("@");
        String name = parts[0];
        String domain = parts[1];
        if (name.length() <= 2) {
            return "*@domain";
        }
        String masked = name.charAt(0) +
                "*".repeat(Math.max(0, name.length() - 2)) +
                name.charAt(name.length() - 1);
        return masked + "@" + domain;
    }
}
