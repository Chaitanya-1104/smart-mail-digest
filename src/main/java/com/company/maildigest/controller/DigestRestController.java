package com.company.maildigest.controller;

import com.company.maildigest.service.ScheduledEmailService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.company.maildigest.util.EncryptionUtil;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/digest")
public class DigestRestController {

    private final ScheduledEmailService scheduledService;

    @Value("${ENCRYPTION_KEY:#{systemProperties['ENCRYPTION_KEY']}}")
    private String encryptionKey;

    public DigestRestController(ScheduledEmailService scheduledService) {
        this.scheduledService = scheduledService;
    }

    @PostMapping("/trigger")
    public ResponseEntity<Map<String, String>> triggerDigest() {
        scheduledService.triggerNow();
        Map<String, String> response = new HashMap<>();
        response.put("status", "ok");
        response.put("message", "Digest trigger started");
        return ResponseEntity.ok(response);
    }

    /**
     * POST /api/digest/encrypt - Encrypt a password using the app's ENCRYPTION_KEY.
     * Used by the add_user.sh script.
     */
    @PostMapping("/encrypt")
    public ResponseEntity<Map<String, String>> encrypt(@RequestBody Map<String, String> body) {
        try {
            String plaintext = body.get("password");
            String encrypted = EncryptionUtil.encrypt(plaintext, encryptionKey);
            Map<String, String> response = new HashMap<>();
            response.put("encrypted", encrypted);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", e.getMessage());
            return ResponseEntity.status(500).body(error);
        }
    }
}