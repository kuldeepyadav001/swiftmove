package com.swiftmove.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.regex.Pattern;

/**
 * Input validation and sanitization utilities.
 * Prevents NoSQL injection, XSS, path traversal, and other input-based attacks.
 * 
 * Security Features:
 * - MongoDB ObjectId validation
 * - Email and phone number validation
 * - NoSQL injection prevention
 * - XSS attack prevention
 * - Path traversal prevention
 * - Comprehensive input sanitization
 */
@Slf4j
@Component
public class InputSanitizer {

    // MongoDB ObjectId pattern (24 hex characters)
    private static final Pattern OBJECT_ID_PATTERN = Pattern.compile("^[0-9a-fA-F]{24}$");

    // Email pattern (RFC 5322 compliant)
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$"
    );

    // Phone number pattern (Indian format: +91 followed by 10 digits)
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "^(\\+91)?[6-9]\\d{9}$"
    );

    // Dangerous characters that could be used for NoSQL injection
    private static final Pattern DANGEROUS_CHARS = Pattern.compile("[{}\\[\\]$]");

    // XSS attack patterns
    private static final Pattern XSS_SCRIPT_PATTERN = Pattern.compile(
            "<script[^>]*>.*?</script>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern XSS_EVENT_PATTERN = Pattern.compile(
            "\\bon\\w+\\s*=", Pattern.CASE_INSENSITIVE
    );
    private static final Pattern XSS_JAVASCRIPT_PATTERN = Pattern.compile(
            "javascript:", Pattern.CASE_INSENSITIVE
    );

    // Path traversal patterns
    private static final Pattern PATH_TRAVERSAL_PATTERN = Pattern.compile(
            "(\\.\\./|\\.\\.\\\\|%2e%2e%2f|%2e%2e\\\\|\\.\\.%2f|%2e%2e/)", 
            Pattern.CASE_INSENSITIVE
    );

    /**
     * Validate MongoDB ObjectId format.
     * @param id the ID to validate
     * @return true if valid ObjectId format, false otherwise
     */
    public boolean isValidObjectId(String id) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        boolean valid = OBJECT_ID_PATTERN.matcher(id.trim()).matches();
        if (!valid) {
            log.warn("⚠️ Invalid ObjectId format detected: {}", maskInput(id));
        }
        return valid;
    }

    /**
     * Validate email format.
     * @param email the email to validate
     * @return true if valid email format, false otherwise
     */
    public boolean isValidEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            return false;
        }
        boolean valid = EMAIL_PATTERN.matcher(email.trim()).matches();
        if (!valid) {
            log.warn("⚠️ Invalid email format detected: {}", maskEmail(email));
        }
        return valid;
    }

    /**
     * Validate Indian phone number format.
     * @param phone the phone number to validate
     * @return true if valid phone format, false otherwise
     */
    public boolean isValidPhone(String phone) {
        if (phone == null || phone.trim().isEmpty()) {
            return false;
        }
        String cleaned = phone.replaceAll("[\\s-]", "");
        boolean valid = PHONE_PATTERN.matcher(cleaned).matches();
        if (!valid) {
            log.warn("⚠️ Invalid phone format detected: {}", maskPhone(phone));
        }
        return valid;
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
        
        String original = input;
        // Remove characters commonly used in NoSQL injection
        String sanitized = DANGEROUS_CHARS.matcher(input).replaceAll("");
        
        if (!original.equals(sanitized)) {
            log.debug("🛡️ Sanitized NoSQL injection attempt: removed dangerous characters");
        }
        
        return sanitized;
    }

    /**
     * Sanitize input to prevent XSS attacks.
     * Removes script tags, event handlers, and javascript: URLs.
     *
     * @param input the input to sanitize
     * @return sanitized input with XSS vectors removed
     */
    public String sanitizeXSS(String input) {
        if (input == null) return null;
        
        String sanitized = input;
        
        // Remove script tags
        sanitized = XSS_SCRIPT_PATTERN.matcher(sanitized).replaceAll("");
        
        // Remove event handlers (onclick, onerror, etc.)
        sanitized = XSS_EVENT_PATTERN.matcher(sanitized).replaceAll("");
        
        // Remove javascript: URLs
        sanitized = XSS_JAVASCRIPT_PATTERN.matcher(sanitized).replaceAll("");
        
        // Encode HTML entities
        sanitized = sanitizeHtmlEntities(sanitized);
        
        if (!input.equals(sanitized)) {
            log.warn("🛡️ XSS attack prevented and sanitized");
        }
        
        return sanitized;
    }

    /**
     * Sanitize file path to prevent path traversal attacks.
     *
     * @param path the file path to sanitize
     * @return sanitized path with traversal attempts removed
     * @throws IllegalArgumentException if path traversal is detected
     */
    public String sanitizeFilePath(String path) {
        if (path == null) return null;
        
        if (PATH_TRAVERSAL_PATTERN.matcher(path).find()) {
            log.error("🚨 Path traversal attack detected: {}", maskInput(path));
            throw new IllegalArgumentException("Invalid file path: path traversal not allowed");
        }
        
        // Remove null bytes
        String sanitized = path.replace("\0", "");
        
        // Normalize path separators
        sanitized = sanitized.replace("\\", "/");
        
        return sanitized;
    }

    /**
     * Comprehensive sanitization: NoSQL injection + XSS + trimming.
     *
     * @param input the input to sanitize
     * @return fully sanitized and trimmed input
     */
    public String sanitizeAll(String input) {
        if (input == null) return null;
        
        String sanitized = input.trim();
        sanitized = sanitize(sanitized);  // NoSQL injection
        sanitized = sanitizeXSS(sanitized);  // XSS
        
        return sanitized;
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
        if (input == null) return false;
        boolean valid = input.length() <= maxLength;
        if (!valid) {
            log.warn("⚠️ Input length validation failed: {} > {}", input.length(), maxLength);
        }
        return valid;
    }

    /**
     * Validate input length with minimum requirement.
     * @param input the input to validate
     * @param minLength minimum required length
     * @param maxLength maximum allowed length
     * @return true if input length is within range, false otherwise
     */
    public boolean isValidLength(String input, int minLength, int maxLength) {
        if (input == null) return false;
        boolean valid = input.length() >= minLength && input.length() <= maxLength;
        if (!valid) {
            log.warn("⚠️ Input length validation failed: {} not in range [{}, {}]", 
                input.length(), minLength, maxLength);
        }
        return valid;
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

    /**
     * Validate URL format (basic validation).
     *
     * @param url the URL to validate
     * @return true if URL format is valid, false otherwise
     */
    public boolean isValidUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            return false;
        }
        
        try {
            new java.net.URL(url);
            return url.startsWith("http://") || url.startsWith("https://");
        } catch (java.net.MalformedURLException e) {
            return false;
        }
    }

    /**
     * Validate password strength.
     * Requirements: min 8 chars, at least 1 uppercase, 1 lowercase, 1 digit, 1 special char.
     *
     * @param password the password to validate
     * @return true if password meets strength requirements, false otherwise
     */
    public boolean isValidPassword(String password) {
        if (password == null || password.length() < 8) {
            return false;
        }
        
        boolean hasUppercase = !password.equals(password.toLowerCase());
        boolean hasLowercase = !password.equals(password.toUpperCase());
        boolean hasDigit = password.matches(".*\\d.*");
        boolean hasSpecial = password.matches(".*[^a-zA-Z0-9].*");
        
        return hasUppercase && hasLowercase && hasDigit && hasSpecial;
    }

    /**
     * Encode HTML entities to prevent XSS.
     *
     * @param input the input to encode
     * @return HTML-encoded string
     */
    private String sanitizeHtmlEntities(String input) {
        if (input == null) return null;
        
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#x27;");
    }

    /**
     * Mask sensitive input for logging (show first 3 chars only).
     */
    private String maskInput(String input) {
        if (input == null || input.length() <= 3) return "***";
        return input.substring(0, 3) + "***";
    }

    /**
     * Mask email for logging.
     */
    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "***";
        String[] parts = email.split("@");
        String name = parts[0];
        if (name.length() <= 2) return "**@" + parts[1];
        return name.charAt(0) + "**@" + parts[1];
    }

    /**
     * Mask phone number for logging.
     */
    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 4) return "***";
        return phone.substring(0, 2) + "***" + phone.substring(phone.length() - 2);
    }
}
