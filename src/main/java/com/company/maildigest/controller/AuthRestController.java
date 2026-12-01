package com.company.maildigest.controller;

import com.company.maildigest.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthRestController {

    private final AuthService authService;

    public AuthRestController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, String>> register(@RequestBody RegistrationRequest request)
            throws Exception {
        try {
            String token = authService.register(
                    request.email(), request.password(), request.imapPassword(),
                    request.registrationKey());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(Map.of("token", token, "email", request.email()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(@RequestBody LoginRequest request) {
        try {
            String token = authService.login(request.email(), request.password());
            return ResponseEntity.ok(Map.of("token", token, "email", request.email()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    public record RegistrationRequest(
            String email,
            String password,
            String imapPassword,
            String registrationKey) {}

    public record LoginRequest(String email, String password) {}
}
