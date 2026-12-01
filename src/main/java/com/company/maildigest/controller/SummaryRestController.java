package com.company.maildigest.controller;

import com.company.maildigest.entity.EmailMessage;
import com.company.maildigest.repository.EmailMessageRepository;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/summary")
public class SummaryRestController {

    private final EmailMessageRepository emailRepository;

    public SummaryRestController(EmailMessageRepository emailRepository) {
        this.emailRepository = emailRepository;
    }

    /**
     * GET /api/summary?dateStart=X&dateEnd=Y
     * Returns a digest summary with counts, deployments, and important emails
     */
    @GetMapping
    public ResponseEntity<Map<String, Object>> getSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateStart,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateEnd,
            @AuthenticationPrincipal String userEmail) {

        LocalDateTime start = dateStart != null ? dateStart : LocalDateTime.now().minusDays(1);
        LocalDateTime end = dateEnd != null ? dateEnd : LocalDateTime.now();

        List<EmailMessage> emails =
                emailRepository.findByUserEmailAndReceivedDateBetween(userEmail, start, end);

        Map<String, Object> summary = new HashMap<>();

        // Counts
        long total = emails.size();
        long deployments = emails.stream().filter(e -> "NEXUS_DEPLOYMENT".equals(e.getCategory())).count();
        long sent = emails.stream().filter(e -> "OUTBOUND".equals(e.getDirection())).count();
        long important = emails.stream().filter(e -> "HIGH".equals(e.getImportance()) || "MEDIUM".equals(e.getImportance())).count();
        Map<String, Long> byCategory = emails.stream().collect(Collectors.groupingBy(EmailMessage::getCategory, Collectors.counting()));
        Map<String, Long> byDirection = emails.stream().collect(Collectors.groupingBy(EmailMessage::getDirection, Collectors.counting()));
        Map<String, Long> byImportance = emails.stream().collect(Collectors.groupingBy(EmailMessage::getImportance, Collectors.counting()));

        summary.put("total", total);
        summary.put("deployments", deployments);
        summary.put("sent", sent);
        summary.put("important", important);
        summary.put("byCategory", byCategory);
        summary.put("byDirection", byDirection);
        summary.put("byImportance", byImportance);
        summary.put("periodStart", start);
        summary.put("periodEnd", end);

        // Top deployments (unique services)
        List<EmailMessage> deployEmails = emails.stream()
                .filter(e -> "NEXUS_DEPLOYMENT".equals(e.getCategory()))
                .sorted(Comparator.comparing(EmailMessage::getReceivedDate).reversed())
                .collect(Collectors.toList());

        Set<String> seen = new HashSet<>();
        List<Map<String, String>> topDeployments = new ArrayList<>();
        for (EmailMessage e : deployEmails) {
            String svc = extractService(e.getSubject());
            String ver = extractVersion(e.getSubject());
            String key = svc + ":" + ver;
            if (seen.add(key)) {
                Map<String, String> item = new HashMap<>();
                item.put("service", svc);
                item.put("version", ver);
                item.put("sender", e.getSender());
                item.put("receivedDate", e.getReceivedDate().toString());
                topDeployments.add(item);
            }
        }
        summary.put("topDeployments", topDeployments);

        // Important emails
        List<Map<String, Object>> importantEmails = emails.stream()
                .filter(e -> "HIGH".equals(e.getImportance()) || "MEDIUM".equals(e.getImportance()))
                .sorted(Comparator.comparing(EmailMessage::getReceivedDate).reversed())
                .map(e -> {
                    Map<String, Object> item = new HashMap<>();
                    item.put("subject", e.getSubject());
                    item.put("sender", e.getSender());
                    item.put("importance", e.getImportance());
                    item.put("receivedDate", e.getReceivedDate());
                    item.put("category", e.getCategory());
                    return item;
                })
                .collect(Collectors.toList());
        summary.put("importantEmails", importantEmails);

        return ResponseEntity.ok(summary);
    }

    private String extractService(String subject) {
        if (subject == null) return "unknown";
        int bracketEnd = subject.indexOf(']');
        if (bracketEnd > 0) {
            String after = subject.substring(bracketEnd + 1).trim();
            String[] parts = after.split("\\s+");
            return parts.length > 0 ? parts[0] : subject;
        }
        return subject;
    }

    private String extractVersion(String subject) {
        if (subject == null) return "unknown";
        int bracketStart = subject.indexOf('[');
        int bracketEnd = subject.indexOf(']');
        if (bracketStart >= 0 && bracketEnd > bracketStart) {
            return subject.substring(bracketStart + 1, bracketEnd);
        }
        return "unknown";
    }
}