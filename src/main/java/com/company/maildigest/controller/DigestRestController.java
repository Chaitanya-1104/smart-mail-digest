package com.company.maildigest.controller;

import com.company.maildigest.service.ScheduledEmailService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/digest")
public class DigestRestController {

    private final ScheduledEmailService scheduledService;

    public DigestRestController(ScheduledEmailService scheduledService) {
        this.scheduledService = scheduledService;
    }

    @PostMapping("/trigger")
    public ResponseEntity<Map<String, String>> triggerDigest(
            @AuthenticationPrincipal String authenticatedEmail) {
        scheduledService.triggerForUser(authenticatedEmail);
        return ResponseEntity.ok(Map.of(
                "status", "ok",
                "message", "Digest completed for " + authenticatedEmail));
    }
}