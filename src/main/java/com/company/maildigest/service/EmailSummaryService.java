package com.company.maildigest.service;

import com.company.maildigest.entity.EmailMessage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class EmailSummaryService {

    private final ObjectMapper objectMapper;

    @Value("${llm.base-url:https://api.openai.com}")
    private String baseUrl;

    @Value("${llm.api-key:}")
    private String apiKey;

    @Value("${llm.model:gpt-4o-mini}")
    private String model;

    public EmailSummaryService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String summarize(List<EmailMessage> emails) {
        if (emails.isEmpty()) {
            return "No emails were available in this period.";
        }

        if (apiKey == null || apiKey.isBlank()) {
            return deterministicSummary(emails);
        }

        try {
            List<EmailMessage> recent = emails.stream()
                    .sorted(Comparator.comparing(EmailMessage::getReceivedDate,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .limit(25)
                    .toList();

            StringBuilder source = new StringBuilder();
            for (EmailMessage email : recent) {
                source.append("- [").append(email.getImportance()).append("] ")
                        .append(email.getSubject()).append(": ")
                        .append(email.getBody() == null ? "" : email.getBody())
                        .append("\n");
            }

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", model);
            payload.put("temperature", 0.2);
            payload.put("messages", List.of(
                    Map.of("role", "system", "content",
                            "Summarize the emails for an office user. Highlight decisions, deadlines, incidents, deployments, and required actions. Keep it concise with 3-5 bullets."),
                    Map.of("role", "user", "content", source.toString())
            ));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl.replaceAll("/$", "") + "/v1/chat/completions"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<String> response = HttpClient.newHttpClient().send(
                    request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                JsonNode content = root.path("choices").path(0).path("message").path("content");
                if (!content.isMissingNode()) {
                    return content.asText();
                }
            }
        } catch (Exception ignored) {
            // The deterministic summary keeps the digest useful if the provider is unavailable.
        }
        return deterministicSummary(emails);
    }

    private String deterministicSummary(List<EmailMessage> emails) {
        long high = emails.stream()
                .filter(email -> "HIGH".equalsIgnoreCase(email.getImportance())).count();
        long deployments = emails.stream()
                .filter(email -> "NEXUS_DEPLOYMENT".equalsIgnoreCase(email.getCategory())).count();
        long sent = emails.stream()
                .filter(email -> "OUTBOUND".equalsIgnoreCase(email.getDirection())).count();

        return String.format(
                "%d emails in this period: %d high-priority items, %d deployment notifications, and %d sent messages.",
                emails.size(), high, deployments, sent);
    }
}
