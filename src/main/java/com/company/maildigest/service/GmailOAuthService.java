package com.company.maildigest.service;

import com.company.maildigest.entity.EmailMessage;
import com.company.maildigest.entity.User;
import com.company.maildigest.repository.EmailMessageRepository;
import com.company.maildigest.repository.UserRepository;
import com.company.maildigest.util.EncryptionUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class GmailOAuthService {

    private final UserRepository userRepository;
    private final EmailMessageRepository emailRepository;
    private final EmailClassificationService classificationService;
    private final ImportantEmailDetectionService importantService;
    private final ObjectMapper objectMapper;
    private final Map<String, String> pendingStates = new ConcurrentHashMap<>();

    @Value("${google.oauth.client-id:}")
    private String clientId;

    @Value("${google.oauth.client-secret:}")
    private String clientSecret;

    @Value("${google.oauth.redirect-uri:http://localhost:8080/api/oauth/google/callback}")
    private String redirectUri;

    public GmailOAuthService(
            UserRepository userRepository,
            EmailMessageRepository emailRepository,
            EmailClassificationService classificationService,
            ImportantEmailDetectionService importantService,
            ObjectMapper objectMapper) {
        this.userRepository = userRepository;
        this.emailRepository = emailRepository;
        this.classificationService = classificationService;
        this.importantService = importantService;
        this.objectMapper = objectMapper;
    }

    public String createAuthorizationUrl(String userEmail) {
        String state = UUID.randomUUID().toString();
        pendingStates.put(state, userEmail);
        String query = "client_id=" + encode(clientId)
                + "&redirect_uri=" + encode(redirectUri)
                + "&response_type=code"
                + "&scope=" + encode("openid email https://www.googleapis.com/auth/gmail.readonly")
                + "&access_type=offline"
                + "&prompt=consent"
                + "&state=" + encode(state);
        return "https://accounts.google.com/o/oauth2/v2/auth?" + query;
    }

    public String handleCallback(String code, String state) throws Exception {
        String requestedUser = pendingStates.remove(state);
        if (requestedUser == null) {
            throw new IllegalArgumentException("Invalid OAuth state");
        }

        String form = "code=" + encode(code)
                + "&client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret)
                + "&redirect_uri=" + encode(redirectUri)
                + "&grant_type=authorization_code";

        JsonNode tokenResponse = postJson(
                "https://oauth2.googleapis.com/token",
                "application/x-www-form-urlencoded",
                form);
        if (tokenResponse.path("error").isMissingNode()
                && tokenResponse.path("access_token").isMissingNode()) {
            throw new IllegalStateException("Google did not return an access token");
        }
        if (!tokenResponse.path("error").isMissingNode()) {
            throw new IllegalStateException(tokenResponse.path("error_description").asText("OAuth exchange failed"));
        }

        String accessToken = tokenResponse.path("access_token").asText();
        String refreshToken = tokenResponse.path("refresh_token").asText();

        JsonNode profile = getJson("https://www.googleapis.com/oauth2/v2/userinfo",
                "Bearer " + accessToken);
        String oauthEmail = profile.path("email").asText(requestedUser);

        User user = userRepository.findByEmail(requestedUser).orElseGet(() -> {
            User newUser = new User();
            newUser.setEmail(requestedUser);
            newUser.setImapPasswordEncrypted("");
            newUser.setIsActive(true);
            return newUser;
        });

        String encryptionKey = System.getProperty("ENCRYPTION_KEY");
        if (encryptionKey == null || encryptionKey.isBlank()) {
            throw new IllegalStateException("ENCRYPTION_KEY is required to store Gmail tokens");
        }
        user.setOauthProvider("google");
        user.setOauthEmail(oauthEmail);
        user.setOauthAccessTokenEncrypted(EncryptionUtil.encrypt(accessToken, encryptionKey));
        if (!refreshToken.isBlank()) {
            user.setOauthRefreshTokenEncrypted(EncryptionUtil.encrypt(refreshToken, encryptionKey));
        }
        userRepository.save(user);
        return oauthEmail;
    }

    public int fetchRecentMessages(String userEmail) throws Exception {
        Optional<User> optionalUser = userRepository.findByEmail(userEmail);
        if (optionalUser.isEmpty()) {
            throw new IllegalArgumentException("User not found");
        }
        User user = optionalUser.get();
        if (!"google".equalsIgnoreCase(user.getOauthProvider())
                || user.getOauthRefreshTokenEncrypted() == null) {
            throw new IllegalStateException("Gmail OAuth is not connected for " + userEmail);
        }

        String encryptionKey = System.getProperty("ENCRYPTION_KEY");
        if (encryptionKey == null || encryptionKey.isBlank()) {
            throw new IllegalStateException("ENCRYPTION_KEY is required to read Gmail tokens");
        }
        String refreshToken = EncryptionUtil.decrypt(
                user.getOauthRefreshTokenEncrypted(), encryptionKey);
        String accessToken = refreshAccessToken(refreshToken);
        user.setOauthAccessTokenEncrypted(EncryptionUtil.encrypt(accessToken, encryptionKey));
        userRepository.save(user);

        JsonNode list = getJson(
                "https://gmail.googleapis.com/gmail/v1/users/me/messages"
                        + "?q=" + encode("newer_than:1d")
                        + "&maxResults=50",
                "Bearer " + accessToken);

        int saved = 0;
        for (JsonNode message : list.path("messages")) {
            String id = message.path("id").asText();
            JsonNode gmailMessage = getJson(
                    "https://gmail.googleapis.com/gmail/v1/users/me/messages/" + id
                            + "?format=full",
                    "Bearer " + accessToken);
            saved += saveGmailMessage(gmailMessage, userEmail);
        }
        return saved;
    }

    private int saveGmailMessage(JsonNode message, String userEmail) {
        String gmailId = message.path("id").asText();
        if (gmailId.isBlank()
                || emailRepository.existsByMessageIdAndUserEmail("GMAIL-" + gmailId, userEmail)) {
            return 0;
        }

        String subject = "(no subject)";
        String sender = "Unknown";
        for (JsonNode header : message.path("payload").path("headers")) {
            String name = header.path("name").asText();
            if ("Subject".equalsIgnoreCase(name)) {
                subject = header.path("value").asText(subject);
            } else if ("From".equalsIgnoreCase(name)) {
                sender = header.path("value").asText(sender);
            }
        }

        String body = extractBody(message.path("payload"));
        EmailClassificationService.EmailCategory category =
                classificationService.classify(sender, subject);
        String importance = "LOW";
        if (!EmailClassificationService.EmailCategory.NEXUS_DEPLOYMENT.equals(category)) {
            importance = importantService.analyze(subject, body).importance().name();
        }

        EmailMessage entity = new EmailMessage();
        entity.setMessageId("GMAIL-" + gmailId);
        entity.setSubject(subject);
        entity.setSender(sender);
        entity.setBody(body);
        entity.setCategory(category.name());
        entity.setImportance(importance);
        entity.setDirection("INBOUND");
        entity.setUserEmail(userEmail);

        long internalDate = message.path("internalDate").asLong(System.currentTimeMillis());
        entity.setReceivedDate(LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(internalDate),
                java.time.ZoneId.systemDefault()));
        emailRepository.save(entity);
        return 1;
    }

    private String extractBody(JsonNode payload) {
        JsonNode plain = findPart(payload, "text/plain");
        if (plain.isMissingNode()) {
            plain = findPart(payload, "text/html");
        }
        if (plain.isMissingNode()) {
            return "";
        }
        String encoded = plain.path("body").path("data").asText();
        if (encoded.isBlank()) {
            return "";
        }
        try {
            String text = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            return text.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private JsonNode findPart(JsonNode payload, String mimeType) {
        if (mimeType.equalsIgnoreCase(payload.path("mimeType").asText())) {
            return payload;
        }
        for (JsonNode part : payload.path("parts")) {
            JsonNode match = findPart(part, mimeType);
            if (!match.isMissingNode()) {
                return match;
            }
        }
        return objectMapper.missingNode();
    }

    private String refreshAccessToken(String refreshToken) throws Exception {
        String form = "client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret)
                + "&refresh_token=" + encode(refreshToken)
                + "&grant_type=refresh_token";
        JsonNode response = postJson(
                "https://oauth2.googleapis.com/token",
                "application/x-www-form-urlencoded",
                form);
        if (!response.path("error").isMissingNode()) {
            throw new IllegalStateException(response.path("error_description").asText("Gmail authorization failed"));
        }
        return response.path("access_token").asText();
    }

    private JsonNode postJson(String url, String contentType, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());
        return objectMapper.readTree(response.body());
    }

    private JsonNode getJson(String url, String authorization) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", authorization)
                .GET()
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());
        return objectMapper.readTree(response.body());
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
