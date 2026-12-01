package com.company.maildigest.controller;

import com.company.maildigest.entity.EmailProcessingFailure;
import com.company.maildigest.service.EmailFailureTrackingService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/mailbox/failures")
public class EmailFailureRestController {

    private final EmailFailureTrackingService failureTrackingService;

    public EmailFailureRestController(EmailFailureTrackingService failureTrackingService) {
        this.failureTrackingService = failureTrackingService;
    }

    @GetMapping
    public ResponseEntity<List<FailureResponse>> list(
            @AuthenticationPrincipal String userEmail) {
        List<FailureResponse> failures = failureTrackingService.listForUser(userEmail).stream()
                .map(FailureResponse::from)
                .toList();
        return ResponseEntity.ok(failures);
    }

    @PostMapping("/{failureId}/retry")
    public ResponseEntity<Map<String, String>> retry(
            @PathVariable Long failureId,
            @AuthenticationPrincipal String userEmail) {
        try {
            failureTrackingService.requeue(failureId, userEmail);
            return ResponseEntity.accepted().body(Map.of(
                    "status", "queued",
                    "message", "The next mailbox sync will retry this message"));
        } catch (EmailFailureTrackingService.FailureNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage()));
        } catch (EmailFailureTrackingService.FailureNotRetryableException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    public record FailureResponse(
            Long id,
            String messageId,
            String direction,
            int attemptCount,
            String status,
            String lastError,
            LocalDateTime receivedDate,
            LocalDateTime firstFailedAt,
            LocalDateTime lastFailedAt) {

        static FailureResponse from(EmailProcessingFailure failure) {
            return new FailureResponse(
                    failure.getId(),
                    failure.getMessageId(),
                    failure.getDirection(),
                    failure.getAttemptCount(),
                    failure.getStatus(),
                    failure.getLastError(),
                    failure.getReceivedDate(),
                    failure.getFirstFailedAt(),
                    failure.getLastFailedAt());
        }
    }
}
