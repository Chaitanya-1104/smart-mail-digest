package com.company.maildigest.controller;

import com.company.maildigest.service.GmailOAuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Map;

@RestController
@RequestMapping("/api/oauth/google")
public class GmailOAuthRestController {

    private final GmailOAuthService gmailOAuthService;

    public GmailOAuthRestController(GmailOAuthService gmailOAuthService) {
        this.gmailOAuthService = gmailOAuthService;
    }

    @GetMapping("/authorize")
    public ResponseEntity<Map<String, String>> authorize(@RequestParam String userEmail) {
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
            return ResponseEntity.badRequest().body(Map.of("error", error));
        }
        if (code == null || state == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing OAuth parameters"));
        }
        String connectedEmail = gmailOAuthService.handleCallback(code, state);
        return ResponseEntity.ok(Map.of(
                "status", "connected",
                "email", connectedEmail));
    }

    @GetMapping("/fetch")
    public ResponseEntity<Map<String, Object>> fetch(@RequestParam String userEmail) throws Exception {
        int saved = gmailOAuthService.fetchRecentMessages(userEmail);
        return ResponseEntity.ok(Map.of(
                "status", "ok",
                "saved", saved));
    }
}
