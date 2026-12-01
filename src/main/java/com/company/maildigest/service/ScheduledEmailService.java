package com.company.maildigest.service;

import com.company.maildigest.entity.User;
import com.company.maildigest.model.DigestData;
import com.company.maildigest.repository.UserRepository;
import com.company.maildigest.util.EncryptionUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class ScheduledEmailService {

    private static final Logger log = LoggerFactory.getLogger(ScheduledEmailService.class);

    private final UserRepository userRepository;
    private final EmailFetchService emailFetchService;
    private final DigestDataBuilder digestDataBuilder;
    private final DigestHtmlBuilder digestHtmlBuilder;
    private final DigestEmailService digestEmailService;

    public ScheduledEmailService(
            UserRepository userRepository,
            EmailFetchService emailFetchService,
            DigestDataBuilder digestDataBuilder,
            DigestHtmlBuilder digestHtmlBuilder,
            DigestEmailService digestEmailService) {
        this.userRepository = userRepository;
        this.emailFetchService = emailFetchService;
        this.digestDataBuilder = digestDataBuilder;
        this.digestHtmlBuilder = digestHtmlBuilder;
        this.digestEmailService = digestEmailService;
    }

    /**
     * Runs every day at 9:00 AM.
     * For each active user: fetch → build digest → send.
     */
    @Scheduled(cron = "0 0 9 * * *")
    public void dailyDigest() {
        log.info(">>> Scheduled daily digest started at 9:00 AM");
        runForAllUsers();
    }

    /**
     * Manual trigger — same pipeline, called from REST API.
     */
    public void triggerNow() {
        log.info(">>> Manual digest trigger started");
        runForAllUsers();
    }

    public void triggerForUser(String email) {
        String encryptionKey = System.getProperty("ENCRYPTION_KEY");
        if (encryptionKey == null || encryptionKey.isBlank()) {
            throw new IllegalStateException("ENCRYPTION_KEY is required to trigger a digest");
        }
        User user = userRepository.findByEmailIgnoreCase(email)
                .filter(account -> Boolean.TRUE.equals(account.getIsActive()))
                .orElseThrow(() -> new IllegalArgumentException("Active user account not found"));
        processSingleUser(user, encryptionKey);
    }

    private void runForAllUsers() {
        String encryptionKey = System.getProperty("ENCRYPTION_KEY");
        if (encryptionKey == null || encryptionKey.isBlank()) {
            log.error("[SCHEDULER] ENCRYPTION_KEY missing from .env — digest aborted");
            return;
        }

        List<User> users = userRepository.findByIsActiveTrue();
        if (users.isEmpty()) {
            log.warn("[SCHEDULER] No active users in database — digest skipped");
            return;
        }

        log.info("[SCHEDULER] Starting digest for {} user(s)", users.size());

        int success = 0;
        int failed = 0;

        for (User user : users) {
            try {
                processSingleUser(user, encryptionKey);
                success++;
            } catch (Exception e) {
                failed++;
                log.error("[SCHEDULER] Failed for {}: {} — continuing with next user",
                        user.getEmail(), e.getMessage(), e);
            }
        }

        log.info("[SCHEDULER] Digest complete — success: {} failed: {} total: {}",
                success, failed, users.size());
    }

    private void processSingleUser(User user, String encryptionKey) {
        String email = user.getEmail();
        log.info("[USER] {} — starting pipeline", email);

        // 1. Fetch and save emails
        int saved = 0;
        String encryptedPassword = user.getImapPasswordEncrypted();
        if (encryptedPassword != null && !encryptedPassword.isBlank()) {
            try {
                String password = EncryptionUtil.decrypt(encryptedPassword, encryptionKey);
                saved = emailFetchService.fetchAndSaveForUser(email, password);
            } catch (Exception e) {
                log.error("[USER] {} — failed to fetch mailbox: {}", email, e.getMessage());
            }
        }
        log.info("[USER] {} — emails processed: {}", email, saved);

        // 2. Build digest data
        DigestData data = digestDataBuilder.buildForUser(email);
        log.info("[USER] {} — digest ready (total={} deploy={} imp={} gen={})",
                email, data.total(), data.deployments(), data.important(), data.general());

        // 3. Render HTML
        String html = digestHtmlBuilder.render(data);

        // 4. Send email
        String dateStr = data.date().format(DateTimeFormatter.ofPattern("dd MMMM yyyy"));
        digestEmailService.send(email, "SmartMail Daily Digest – " + dateStr, html);
        log.info("[USER] {} — digest sent successfully", email);
    }
}