package com.company.maildigest.controller;

import com.company.maildigest.entity.EmailMessage;
import com.company.maildigest.repository.EmailMessageRepository;
import com.company.maildigest.service.EmailSummaryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/summary")
public class AiSummaryRestController {

    private final EmailMessageRepository emailRepository;
    private final EmailSummaryService emailSummaryService;

    public AiSummaryRestController(
            EmailMessageRepository emailRepository,
            EmailSummaryService emailSummaryService) {
        this.emailRepository = emailRepository;
        this.emailSummaryService = emailSummaryService;
    }

    @GetMapping("/ai")
    public ResponseEntity<Map<String, Object>> summarize(
            @RequestParam(required = false) String userEmail,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateStart,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateEnd) {

        LocalDateTime start = dateStart == null ? LocalDateTime.now().minusDays(1) : dateStart;
        LocalDateTime end = dateEnd == null ? LocalDateTime.now() : dateEnd;
        List<EmailMessage> emails = userEmail == null || userEmail.isBlank()
                ? emailRepository.findByReceivedDateBetween(start, end)
                : emailRepository.findByUserEmailAndReceivedDateBetween(userEmail, start, end);

        return ResponseEntity.ok(Map.of(
                "summary", emailSummaryService.summarize(emails),
                "emailCount", emails.size(),
                "periodStart", start,
                "periodEnd", end
        ));
    }
}
