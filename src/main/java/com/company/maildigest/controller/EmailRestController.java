package com.company.maildigest.controller;

import com.company.maildigest.entity.EmailMessage;
import com.company.maildigest.repository.EmailMessageRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(defaultValue = "0") int page,
            @AuthenticationPrincipal String userEmail) {

        LocalDateTime start = dateStart != null ? dateStart : LocalDateTime.now().minusDays(7);
        LocalDateTime end = dateEnd != null ? dateEnd : LocalDateTime.now();

        Page<EmailMessage> emails = emailRepository.findPageByUserAndFilters(
                userEmail,
                start,
                end,
                normalizeFilter(direction),
                normalizeFilter(category),
                pageRequest(page, limit));

        return ResponseEntity.ok(emailResponse(emails, "emails"));
    }

    @GetMapping("/important")
    public ResponseEntity<Map<String, Object>> getImportantEmails(
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int page,
            @AuthenticationPrincipal String userEmail) {

        List<String> levels = Arrays.asList("HIGH", "MEDIUM");
        Page<EmailMessage> emails =
                emailRepository.findByUserEmailAndImportanceIn(
                        userEmail, levels, pageRequest(page, limit));

        return ResponseEntity.ok(emailResponse(emails, "important_emails"));
    }

    @GetMapping("/search")
    public ResponseEntity<Map<String, Object>> search(
            @RequestParam String q,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int page,
            @AuthenticationPrincipal String userEmail) {

        Page<EmailMessage> emails =
                emailRepository.searchPageByKeywordAndUserEmail(
                        q, userEmail, pageRequest(page, limit));

        return ResponseEntity.ok(emailResponse(emails, "search_results"));
    }

    @GetMapping("/conversations")
    public ResponseEntity<Map<String, Object>> getConversations(
            @AuthenticationPrincipal String userEmail) {

        List<EmailMessage> emails = emailRepository.findByUserEmail(userEmail);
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

    private Pageable pageRequest(int page, int limit) {
        return PageRequest.of(
                Math.max(0, page),
                Math.max(1, Math.min(limit, 200)),
                Sort.by(Sort.Order.desc("receivedDate"), Sort.Order.desc("id")));
    }

    private String normalizeFilter(String filter) {
        return filter == null || filter.isBlank() ? null : filter.trim();
    }

    private Map<String, Object> emailResponse(Page<EmailMessage> emails, String label) {
        List<Map<String, Object>> data = new ArrayList<>();
        for (EmailMessage e : emails.getContent()) {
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
        response.put("total", emails.getTotalElements());
        response.put("page", emails.getNumber());
        response.put("pageSize", emails.getSize());
        response.put("totalPages", emails.getTotalPages());
        response.put("hasNext", emails.hasNext());
        return response;
    }
}
