package com.company.maildigest.controller;

import com.company.maildigest.entity.EmailMessage;
import com.company.maildigest.service.EmailClassificationService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/deployments")
public class DeploymentRestController {

    private final com.company.maildigest.repository.EmailMessageRepository emailRepository;
    private final EmailClassificationService classificationService;

    public DeploymentRestController(
            com.company.maildigest.repository.EmailMessageRepository emailRepository,
            EmailClassificationService classificationService) {
        this.emailRepository = emailRepository;
        this.classificationService = classificationService;
    }

    @GetMapping("/latest")
    public ResponseEntity<Map<String, Object>> getLatest(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateStart,
            @RequestParam(required = false) String userEmail) {

        LocalDateTime start = dateStart != null ? dateStart : LocalDateTime.now().minusDays(7);
        List<EmailMessage> emails;

        if (userEmail != null && !userEmail.isBlank()) {
            emails = emailRepository.findByCategoryAndUserEmail("NEXUS_DEPLOYMENT", userEmail);
        } else {
            emails = emailRepository.findByCategory("NEXUS_DEPLOYMENT");
        }

        emails = emails.stream()
                .filter(e -> e.getReceivedDate() != null && !e.getReceivedDate().isBefore(start))
                .sorted(Comparator.comparing(EmailMessage::getReceivedDate).reversed())
                .collect(Collectors.toList());

        Map<String, EmailMessage> latestPerService = new LinkedHashMap<>();
        for (EmailMessage email : emails) {
            EmailClassificationService.NexusDeployment info =
                    classificationService.extractDeployment(email.getSubject());
            if (info != null && !latestPerService.containsKey(info.serviceName())) {
                latestPerService.put(info.serviceName(), email);
            }
        }

        List<Map<String, Object>> deployments = new ArrayList<>();
        for (Map.Entry<String, EmailMessage> entry : latestPerService.entrySet()) {
            EmailClassificationService.NexusDeployment info =
                    classificationService.extractDeployment(entry.getValue().getSubject());
            Map<String, Object> item = new HashMap<>();
            if (info != null) {
                item.put("serviceName", info.serviceName());
                item.put("version", info.version());
            }
            item.put("receivedDate", entry.getValue().getReceivedDate());
            item.put("sender", entry.getValue().getSender());
            item.put("userEmail", entry.getValue().getUserEmail());
            deployments.add(item);
        }

        Map<String, Object> response = new HashMap<>();
        response.put("deployments", deployments);
        response.put("total", deployments.size());
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> getDeployments(
            @RequestParam(required = false) String service,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateStart,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateEnd,
            @RequestParam(required = false) String userEmail,
            @RequestParam(defaultValue = "100") int limit) {

        LocalDateTime start = dateStart != null ? dateStart : LocalDateTime.now().minusDays(7);
        LocalDateTime end = dateEnd != null ? dateEnd : LocalDateTime.now();

        List<EmailMessage> emails;
        if (userEmail != null && !userEmail.isBlank()) {
            emails = emailRepository.findByUserEmailAndCategory(userEmail, "NEXUS_DEPLOYMENT");
        } else {
            emails = emailRepository.findByCategoryAndReceivedDateBetween("NEXUS_DEPLOYMENT", start, end);
        }

        emails = emails.stream()
                .sorted(Comparator.comparing(EmailMessage::getReceivedDate).reversed())
                .limit(limit)
                .collect(Collectors.toList());

        List<Map<String, Object>> result = new ArrayList<>();
        for (EmailMessage email : emails) {
            EmailClassificationService.NexusDeployment info =
                    classificationService.extractDeployment(email.getSubject());
            Map<String, Object> item = new HashMap<>();
            item.put("id", email.getId());
            item.put("subject", email.getSubject());
            item.put("sender", email.getSender());
            item.put("receivedDate", email.getReceivedDate());
            if (info != null) {
                item.put("serviceName", info.serviceName());
                item.put("version", info.version());
            }
            result.add(item);
        }

        if (service != null && !service.isBlank()) {
            result = result.stream()
                    .filter(d -> service.equalsIgnoreCase((String) d.get("serviceName")))
                    .collect(Collectors.toList());
        }

        Map<String, Object> response = new HashMap<>();
        response.put("deployments", result);
        response.put("total", result.size());
        return ResponseEntity.ok(response);
    }
}
