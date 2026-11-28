package com.company.maildigest.controller;

import com.company.maildigest.entity.EmailMessage;
import com.company.maildigest.repository.EmailMessageRepository;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/emails")
public class EmailRestController {

    private final EmailMessageRepository emailRepository;

    public EmailRestController(EmailMessageRepository emailRepository) {
        this.emailRepository = emailRepository;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> getEmails(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateStart,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateEnd,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String userEmail,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "100") int limit) {

        List<EmailMessage> emails;
        LocalDateTime start = dateStart != null ? dateStart : LocalDateTime.now().minusDays(7);
        LocalDateTime end = dateEnd != null ? dateEnd : LocalDateTime.now();

        if (userEmail != null && !userEmail.isBlank()) {
            emails = emailRepository.findByUserEmailAndReceivedDateBetween(userEmail, start, end);
        } else {
            emails = emailRepository.findByReceivedDateBetween(start, end);
        }

        if (direction != null && !direction.isBlank()) {
            emails = emails.stream()
                    .filter(e -> direction.equalsIgnoreCase(e.getDirection()))
                    .collect(Collectors.toList());
        }
        if (category != null && !category.isBlank()) {
            emails = emails.stream()
                    .filter(e -> category.equalsIgnoreCase(e.getCategory()))
                    .collect(Collectors.toList());
        }

        emails = emails.stream()
                .sorted(Comparator.comparing(EmailMessage::getReceivedDate).reversed())
                .limit(limit)
                .collect(Collectors.toList());

        return ResponseEntity.ok(emailResponse(emails, "emails"));
    }

    @GetMapping("/important")
    public ResponseEntity<Map<String, Object>> getImportantEmails(
            @RequestParam(required = false) String userEmail,
            @RequestParam(defaultValue = "50") int limit) {

        List<String> levels = Arrays.asList("HIGH", "MEDIUM");
        List<EmailMessage> emails;

        if (userEmail != null && !userEmail.isBlank()) {
            emails = emailRepository.findByUserEmailAndImportanceIn(userEmail, levels);
        } else {
            emails = emailRepository.findByImportanceIn(levels);
        }

        emails = emails.stream()
                .sorted(Comparator.comparing(EmailMessage::getReceivedDate).reversed())
                .limit(limit)
                .collect(Collectors.toList());

        return ResponseEntity.ok(emailResponse(emails, "important_emails"));
    }

    @GetMapping("/search")
    public ResponseEntity<Map<String, Object>> search(
            @RequestParam String q,
            @RequestParam(defaultValue = "50") int limit) {

        List<EmailMessage> emails = emailRepository.searchByKeyword(q);
        emails = emails.stream()
                .sorted(Comparator.comparing(EmailMessage::getReceivedDate).reversed())
                .limit(limit)
                .collect(Collectors.toList());

        return ResponseEntity.ok(emailResponse(emails, "search_results"));
    }

    @GetMapping("/conversations")
    public ResponseEntity<Map<String, Object>> getConversations() {

        List<EmailMessage> emails = emailRepository.findAll();
        Map<String, List<EmailMessage>> grouped = emails.stream()
                .filter(e -> e.getConversationId() != null && !e.getConversationId().isBlank())
                .collect(Collectors.groupingBy(EmailMessage::getConversationId));

        List<Map<String, Object>> conversations = new ArrayList<>();
        for (Map.Entry<String, List<EmailMessage>> entry : grouped.entrySet()) {
            List<EmailMessage> msgs = entry.getValue();
            msgs.sort(Comparator.comparing(EmailMessage::getReceivedDate));

            Map<String, Object> conv = new HashMap<>();
            conv.put("conversationId", entry.getKey());
            conv.put("subject", msgs.get(0).getSubject());
            conv.put("messageCount", msgs.size());
            conv.put("lastMessage", msgs.get(msgs.size() - 1).getReceivedDate());
            conversations.add(conv);
        }
        conversations.sort(Comparator.comparing(c -> (LocalDateTime) ((Map<String, Object>) c).get("lastMessage")).reversed());

        return ResponseEntity.ok(Collections.singletonMap("conversations", conversations));
    }

    private Map<String, Object> emailResponse(List<EmailMessage> emails, String label) {
        List<Map<String, Object>> data = new ArrayList<>();
        for (EmailMessage e : emails) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", e.getId());
            item.put("subject", e.getSubject());
            item.put("sender", e.getSender());
            item.put("body", e.getBody());
            item.put("category", e.getCategory());
            item.put("importance", e.getImportance());
            item.put("direction", e.getDirection());
            item.put("userEmail", e.getUserEmail());
            item.put("receivedDate", e.getReceivedDate());
            item.put("conversationId", e.getConversationId());
            data.add(item);
        }
        Map<String, Object> response = new HashMap<>();
        response.put(label, data);
        response.put("total", data.size());
        return response;
    }
}
