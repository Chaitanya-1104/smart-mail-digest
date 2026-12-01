package com.company.maildigest.controller;

import com.company.maildigest.service.GmailOAuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/oauth/google")
public class GmailOAuthRestController {

    private final GmailOAuthService gmailOAuthService;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    public GmailOAuthRestController(GmailOAuthService gmailOAuthService) {
        this.gmailOAuthService = gmailOAuthService;
    }

    @GetMapping("/authorize")
    public ResponseEntity<Map<String, String>> authorize(
            @AuthenticationPrincipal String userEmail) {
        return ResponseEntity.ok(Map.of(
                "authorizationUrl",
                gmailOAuthService.createAuthorizationUrl(userEmail)));
    }

    @GetMapping("/callback")
    public ResponseEntity<Map<String, Object>> callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error) throws Exception {

        if (error != null) {
            return ResponseEntity.status(303)
                    .header("Location", frontendUrl + "/?gmail=error")
                    .build();
        }
        if (code == null || state == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing OAuth parameters"));
        }
        gmailOAuthService.handleCallback(code, state);
        return ResponseEntity.status(303)
                .header("Location", frontendUrl + "/?gmail=connected")
                .build();
    }

    @org.springframework.web.bind.annotation.PostMapping("/fetch")
    public ResponseEntity<Map<String, Object>> fetch(
            @AuthenticationPrincipal String userEmail) throws Exception {
        int saved = gmailOAuthService.fetchRecentMessages(userEmail);
        return ResponseEntity.ok(Map.of(
                "status", "ok",
                "saved", saved));
    }
}
