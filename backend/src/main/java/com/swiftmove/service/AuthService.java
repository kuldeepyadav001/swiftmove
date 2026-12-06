package com.swiftmove.service;

import com.swiftmove.dto.AuthDtos.AuthResponse;
import com.swiftmove.dto.AuthDtos.LoginRequest;
import com.swiftmove.dto.AuthDtos.RegisterRequest;
import com.swiftmove.exception.SwiftMoveException;
import com.swiftmove.model.User;
import com.swiftmove.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository         userRepository;
    private final PasswordEncoder        passwordEncoder;
    private final JwtService             jwtService;
    private final AuthenticationManager  authenticationManager;
    private final UserDetailsService     userDetailsService;
    private final EmailService           emailService;
    private final LoginAttemptService    loginAttemptService;

    // ── Register ──────────────────────────────────────────────────────────────
    public AuthResponse register(RegisterRequest req) {

        if (userRepository.existsByEmail(req.getEmail()))
            throw new SwiftMoveException("Email already registered. Please log in.");
        if (userRepository.existsByPhone(req.getPhone()))
            throw new SwiftMoveException("Phone number already registered.");

        User savedUser = userRepository.save(User.builder()
                .name(req.getName())
                .email(req.getEmail())
                .phone(req.getPhone())
                .password(passwordEncoder.encode(req.getPassword()))
                .role(req.getRole())
                .verified(false)
                .active(true)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build());

        // Send welcome email (async — won't block the response)
        emailService.sendWelcome(
            savedUser.getEmail(),
            savedUser.getName(),
            savedUser.getRole().name()
        );

        UserDetails ud = userDetailsService.loadUserByUsername(savedUser.getEmail());
        String token = jwtService.generateToken(ud, savedUser.getRole().name());

        return new AuthResponse(
            token, savedUser.getId(), savedUser.getName(),
            savedUser.getEmail(), savedUser.getRole().name()
        );
    }

    // ── Login (with brute force protection) ───────────────────────────────────
    public AuthResponse login(LoginRequest req, String ipAddress) {

        // Security: Check if account is locked due to too many failed attempts
        loginAttemptService.checkLockout(req.getEmail());

        try {
            authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(req.getEmail(), req.getPassword())
            );
        } catch (BadCredentialsException e) {
            // Security: Record failed attempt for lockout tracking
            loginAttemptService.recordFailure(req.getEmail(), ipAddress);
            throw new BadCredentialsException("Incorrect email or password.");
        }

        // Success — reset failed attempt counter
        loginAttemptService.recordSuccess(req.getEmail());

        User user = userRepository.findByEmail(req.getEmail())
            .orElseThrow(() -> new SwiftMoveException("User not found."));

        UserDetails ud = userDetailsService.loadUserByUsername(user.getEmail());
        String token = jwtService.generateToken(ud, user.getRole().name());

        return new AuthResponse(
            token, user.getId(), user.getName(),
            user.getEmail(), user.getRole().name()
        );
    }
}
