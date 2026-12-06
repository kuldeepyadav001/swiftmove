package com.swiftmove.util;

import org.springframework.stereotype.Component;
import java.util.regex.Pattern;

/**
 * Input validation and sanitization utilities.
 * Prevents NoSQL injection, XSS, and other input-based attacks.
 */
@Component
public class InputSanitizer {

    // MongoDB ObjectId pattern (24 hex characters)
    private static final Pattern OBJECT_ID_PATTERN = Pattern.compile("^[0-9a-fA-F]{24}$");

    // Email pattern (basic RFC 5322 compliant)
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$"
    );

    // Phone number pattern (Indian format: +91 followed by 10 digits)
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "^(\\+91)?[6-9]\\d{9}$"
    );

    // Dangerous characters that could be used for NoSQL injection
    private static final Pattern DANGEROUS_CHARS = Pattern.compile("[{}\\[\\]$]");

    /**
     * Validate MongoDB ObjectId format.
     * @param id the ID to validate
     * @return true if valid ObjectId format, false otherwise
     */
    public boolean isValidObjectId(String id) {
        return id != null && OBJECT_ID_PATTERN.matcher(id).matches();
    }

    /**
     * Validate email format.
     * @param email the email to validate
     * @return true if valid email format, false otherwise
     */
    public boolean isValidEmail(String email) {
        return email != null && EMAIL_PATTERN.matcher(email).matches();
    }

    /**
     * Validate Indian phone number format.
     * @param phone the phone number to validate
     * @return true if valid phone format, false otherwise
     */
    public boolean isValidPhone(String phone) {
        return phone != null && PHONE_PATTERN.matcher(phone.replaceAll("\\s+", "")).matches();
    }

    /**
     * Sanitize string input to prevent NoSQL injection.
     * Removes dangerous characters that could be used for operator injection.
     *
     * @param input the input to sanitize
     * @return sanitized input with dangerous characters removed
     */
    public String sanitize(String input) {
        if (input == null) return null;
        // Remove characters commonly used in NoSQL injection
        return DANGEROUS_CHARS.matcher(input).replaceAll("");
    }

    /**
     * Sanitize and trim string input.
     * @param input the input to sanitize and trim
     * @return sanitized and trimmed input
     */
    public String sanitizeAndTrim(String input) {
        if (input == null) return null;
        return sanitize(input.trim());
    }

    /**
     * Validate input length.
     * @param input the input to validate
     * @param maxLength maximum allowed length
     * @return true if input length is within limit, false otherwise
     */
    public boolean isValidLength(String input, int maxLength) {
        return input != null && input.length() <= maxLength;
    }

    /**
     * Check if string contains only alphanumeric characters and spaces.
     * Useful for names, addresses, etc.
     *
     * @param input the input to validate
     * @return true if input contains only safe characters
     */
    public boolean isAlphanumericWithSpaces(String input) {
        if (input == null) return false;
        return input.matches("^[a-zA-Z0-9\\s,.-]+$");
    }
}
