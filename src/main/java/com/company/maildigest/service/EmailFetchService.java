package com.company.maildigest.service;

import com.company.maildigest.entity.EmailMessage;
import com.company.maildigest.repository.EmailMessageRepository;
import com.company.maildigest.repository.ProcessingCheckpointRepository;
import com.company.maildigest.repository.UserRepository;
import com.company.maildigest.util.EncryptionUtil;
import jakarta.mail.*;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.search.*;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;

@Service
public class EmailFetchService {

    private static final String HOST = "mapi.cloudzimail.com";
    private static final int PORT = 993;

    private static final String DIRECTION_INBOUND = "INBOUND";
    private static final String DIRECTION_OUTBOUND = "OUTBOUND";
    private static final long CHECKPOINT_OVERLAP_HOURS = 24;

    // Sent folder names to try (Zimbra may use any of these)
    private static final String[] SENT_FOLDER_NAMES = {
            "Sent", "Sent Messages", "&Sent", "Drafts/Sent"
    };

    private final EmailClassificationService classificationService;
    private final DeploymentAggregationService aggregationService;
    private final EmailContentExtractor contentExtractor;
    private final ImportantEmailDetectionService importantService;
    private final EmailConversationService conversationService;
    private final UserRepository userRepository;
    private final EmailMessageRepository emailRepository;
    private final ProcessingCheckpointRepository checkpointRepository;
    private final EmailFailureTrackingService failureTrackingService;

    private record EmailRecord(
            String sender,
            String subject,
            String category,
            String importance,
            String reason,
            String content,
            Date receivedDate
    ) {}

    record BatchResult(int saved, int retryableFailures, int deadLettered) {
    }

    private record ProcessingOutcome(int saved, int retryableFailures, int deadLettered) {
    }

    @FunctionalInterface
    private interface MessageOperation {
        int process(String messageId) throws Exception;
    }

    public EmailFetchService(
            EmailClassificationService classificationService,
            DeploymentAggregationService aggregationService,
            EmailContentExtractor contentExtractor,
            ImportantEmailDetectionService importantService,
            EmailConversationService conversationService,
            UserRepository userRepository,
            EmailMessageRepository emailRepository,
            ProcessingCheckpointRepository checkpointRepository,
            EmailFailureTrackingService failureTrackingService) {

        this.classificationService = classificationService;
        this.aggregationService = aggregationService;
        this.contentExtractor = contentExtractor;
        this.importantService = importantService;
        this.conversationService = conversationService;
        this.userRepository = userRepository;
        this.emailRepository = emailRepository;
        this.checkpointRepository = checkpointRepository;
        this.failureTrackingService = failureTrackingService;
    }

    /**
     * Fetches and saves emails for all active users.
     * Used for CLI/manual runs.
     */
    public void fetchLatestEmails() {
        try {
            doFetch();
        } catch (Exception e) {
            System.err.println("[FATAL] Email fetch failed: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Fetches and saves emails for a single user.
     * Returns the number of emails processed.
     * Used by the scheduled digest pipeline.
     */
    public int fetchAndSaveForUser(String userEmail, String password) {
        try {
            int totalSaved = 0;
            int failedMessages = 0;
            int deadLettered = 0;

            Properties properties = createImapProperties();
            Session session = Session.getInstance(properties);
            Store store = session.getStore("imaps");

            try {
                store.connect(HOST, PORT, userEmail, password);

                // --- Read checkpoint for this user ---
                LocalDateTime cutoff = getFetchCutoff(userEmail);
                Date cutoffDate = Date.from(cutoff.atZone(ZoneId.systemDefault()).toInstant());

                System.out.println("[DEBUG] " + userEmail + " — cutoff=" + cutoff +
                        " | cutoffDate=" + cutoffDate);

                // --- INBOX ---
                Folder inboxFolder = store.getFolder("INBOX");
                inboxFolder.open(Folder.READ_ONLY);
                System.out.println("[DEBUG] " + userEmail + " — INBOX total messages: " +
                        inboxFolder.getMessageCount());
                List<Message> inboxMessages = fetchMessagesFromFolder(inboxFolder, cutoffDate);
                System.out.println("[DEBUG] " + userEmail + " — INBOX after date filter: " +
                        inboxMessages.size());
                BatchResult inboxResult =
                        processMessagesForUser(inboxMessages, userEmail, DIRECTION_INBOUND);
                totalSaved += inboxResult.saved();
                failedMessages += inboxResult.retryableFailures();
                deadLettered += inboxResult.deadLettered();
                inboxFolder.close(false);

                // --- SENT ---
                Folder sentFolder = findSentFolder(store);
                if (sentFolder != null) {
                    sentFolder.open(Folder.READ_ONLY);
                    List<Message> sentMessages = fetchMessagesFromFolder(sentFolder, cutoffDate);
                    System.out.println("[DEBUG] " + userEmail + " — SENT: " +
                            sentMessages.size());
                    BatchResult sentResult = processSentMessagesForUser(sentMessages, userEmail);
                    totalSaved += sentResult.saved();
                    failedMessages += sentResult.retryableFailures();
                    deadLettered += sentResult.deadLettered();
                    sentFolder.close(false);
                }

                completeFetch(userEmail, new BatchResult(totalSaved, failedMessages, deadLettered));

            } finally {
                if (store.isConnected()) {
                    store.close();
                }
            }

            return totalSaved;

        } catch (Exception e) {
            System.err.println("[ERROR] Failed to fetch for " + userEmail + ": " + e.getMessage());
            throw new IllegalStateException("Mailbox fetch failed for " + userEmail, e);
        }
    }

    /**
     * Processes inbox messages for a user (no console output, just saves to DB).
     * Returns count of emails saved.
     */
    BatchResult processMessagesForUser(List<Message> messages, String userEmail, String direction) {
        int saved = 0;
        int retryableFailures = 0;
        int deadLettered = 0;
        for (Message message : messages) {
            try {
                ProcessingOutcome result = processTracked(
                        message, userEmail, direction,
                        messageId -> saveSingleEmail(message, userEmail, direction, messageId));
                saved += result.saved();
                retryableFailures += result.retryableFailures();
                deadLettered += result.deadLettered();
            } catch (Exception e) {
                System.err.println("[ERROR] Unable to track email processing result: " +
                        e.getClass().getSimpleName());
                retryableFailures++;
            }
        }
        return new BatchResult(saved, retryableFailures, deadLettered);
    }

    /**
     * Processes sent messages for a user (no console output, just saves to DB).
     * Returns count of emails saved.
     */
    BatchResult processSentMessagesForUser(List<Message> messages, String userEmail) {
        int saved = 0;
        int retryableFailures = 0;
        int deadLettered = 0;
        for (Message message : messages) {
            try {
                ProcessingOutcome result = processTracked(
                        message, userEmail, DIRECTION_OUTBOUND,
                        messageId -> saveSingleEmail(
                                message, userEmail, DIRECTION_OUTBOUND, messageId));
                saved += result.saved();
                retryableFailures += result.retryableFailures();
                deadLettered += result.deadLettered();
            } catch (Exception e) {
                System.err.println("[ERROR] Unable to track sent email processing result: " +
                        e.getClass().getSimpleName());
                retryableFailures++;
            }
        }
        return new BatchResult(saved, retryableFailures, deadLettered);
    }

    private ProcessingOutcome processTracked(
            Message message,
            String userEmail,
            String direction,
            MessageOperation operation) throws Exception {
        String messageId = extractMessageId(message);
        if (emailRepository.existsByMessageIdAndUserEmail(messageId, userEmail)) {
            failureTrackingService.resolve(userEmail, messageId);
            return new ProcessingOutcome(0, 0, 0);
        }
        if (failureTrackingService.isDeadLettered(userEmail, messageId)) {
            return new ProcessingOutcome(0, 0, 1);
        }

        Date messageDate = getMessageDate(message);
        LocalDateTime receivedDate = messageDate == null
                ? null
                : ZonedDateTime.ofInstant(
                        messageDate.toInstant(), ZoneId.systemDefault()).toLocalDateTime();
        try {
            int saved = operation.process(messageId);
            failureTrackingService.resolve(userEmail, messageId);
            return new ProcessingOutcome(saved, 0, 0);
        } catch (Exception e) {
            String status = failureTrackingService.recordFailure(
                    userEmail, messageId, direction, receivedDate, e);
            if (EmailFailureTrackingService.DEAD_LETTER.equals(status)) {
                System.err.println("[DEAD LETTER] Message " + messageId +
                        " reached its retry limit for " + userEmail);
                return new ProcessingOutcome(0, 0, 1);
            }
            System.err.println("[WARN] Message " + messageId + " will be retried: " + e.getClass().getSimpleName());
            return new ProcessingOutcome(0, 1, 0);
        }
    }

    /**
     * Saves a single email to DB if not already present.
     * Returns 1 if saved, 0 if skipped.
     */
    private int saveSingleEmail(
            Message message, String userEmail, String direction, String messageId) throws Exception {

        String subject = message.getSubject() != null ? message.getSubject() : "(no subject)";
        String sender = getSender(message);
        String content = contentExtractor.extractContent(message);
        Date receivedDate = getMessageDate(message);
        if (receivedDate == null) {
            receivedDate = message.getSentDate();
        }

        String category = "GENERAL";
        String importance = "LOW";
        if (direction.equals(DIRECTION_OUTBOUND)) {
            category = "SENT_EMAIL";
            importance = "LOW";
        } else {
            EmailClassificationService.EmailCategory cat =
                    classificationService.classify(sender, subject);
            category = cat.name();
            if (!EmailClassificationService.EmailCategory.NEXUS_DEPLOYMENT.equals(cat)) {
                importance = importantService.analyze(subject, content).importance().name();
            }
        }

        LocalDateTime date = receivedDate != null
                ? receivedDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime()
                : LocalDateTime.now();

        EmailMessage entity = new EmailMessage();
        entity.setMessageId(messageId);
        entity.setSubject(subject);
        entity.setSender(sender);
        entity.setBody(content);
        entity.setCategory(category);
        entity.setImportance(importance);
        entity.setDirection(direction);
        entity.setUserEmail(userEmail);
        entity.setReceivedDate(date);
        emailRepository.save(entity);

        return 1;
    }

    private void doFetch() throws Exception {

        // Encryption key is already set as system property by SmartMailDigestApplication
        String encryptionKey = System.getProperty("ENCRYPTION_KEY");
        if (encryptionKey == null || encryptionKey.isBlank()) {
            throw new IllegalStateException(
                    "ENCRYPTION_KEY is missing from .env. " +
                    "Run: openssl rand -base64 32 and add it as ENCRYPTION_KEY=...");
        }

        List<com.company.maildigest.entity.User> users =
                userRepository.findByIsActiveTrue();

        if (users.isEmpty()) {
            System.out.println("No active users found in database.");
            System.out.println("Run: psql -U maildigest_user -d smart_mail_digest -f scripts/seed_users.sql");
            return;
        }

        System.out.println("========================================");
        System.out.println("Active users: " + users.size());
        System.out.println("========================================\n");

        for (com.company.maildigest.entity.User user : users) {
            processUserMailbox(user, encryptionKey);
        }

        System.out.println("\n========================================");
        System.out.println("All mailboxes processed.");
        System.out.println("========================================\n");
    }

    private void processUserMailbox(
            com.company.maildigest.entity.User user, String encryptionKey) {
        try {
            doProcessUserMailbox(user, encryptionKey);
        } catch (Exception e) {
            System.err.println("[ERROR] Failed to process mailbox " + user.getEmail() + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void doProcessUserMailbox(
            com.company.maildigest.entity.User user, String encryptionKey) throws Exception {

        String userEmail = user.getEmail();
        String decryptedPassword = EncryptionUtil.decrypt(
                user.getImapPasswordEncrypted(), encryptionKey);

        // --- Read checkpoint: determine what to fetch ---
        LocalDateTime cutoff = getFetchCutoff(userEmail);
        Date cutoffDate = Date.from(cutoff.atZone(ZoneId.systemDefault()).toInstant());

        System.out.println("\n" + "=".repeat(60));
        System.out.println("Processing mailbox: " + userEmail);
        System.out.println("Fetch cutoff: " + cutoff);
        System.out.println("=".repeat(60));

        Properties properties = createImapProperties();
        Session session = Session.getInstance(properties);
        Store store = session.getStore("imaps");

        int totalSaved = 0;
        int failedMessages = 0;
        int deadLettered = 0;

        try {
            System.out.println("Connecting to Zimbra...");
            store.connect(HOST, PORT, userEmail, decryptedPassword);
            System.out.println("Connected successfully!\n");

            // --- 1. Fetch INBOX (INBOUND) ---
            // Keep folder OPEN while processing messages (headers need live connection)
            Folder inboxFolder = store.getFolder("INBOX");
            inboxFolder.open(Folder.READ_ONLY);

            List<Message> inboxMessages = fetchMessagesFromFolder(inboxFolder, cutoffDate);
            System.out.println("--- INBOX: " + inboxMessages.size() + " new emails ---\n");

            List<DeploymentAggregationService.DeploymentNotification> deploymentNotifications = new ArrayList<>();
            List<EmailRecord> highPriorityEmails = new ArrayList<>();
            List<EmailRecord> mediumPriorityEmails = new ArrayList<>();
            List<EmailRecord> lowPriorityEmails = new ArrayList<>();
            List<Message> regularMessages = new ArrayList<>();

            for (Message message : inboxMessages) {
                try {
                    ProcessingOutcome result = processTracked(
                            message, userEmail, DIRECTION_INBOUND,
                            messageId -> processSingleEmail(
                                    message, messageId, userEmail, DIRECTION_INBOUND,
                                    deploymentNotifications,
                                    highPriorityEmails, mediumPriorityEmails, lowPriorityEmails,
                                    regularMessages));
                    totalSaved += result.saved();
                    failedMessages += result.retryableFailures();
                    deadLettered += result.deadLettered();
                } catch (Exception e) {
                    System.err.println("[ERROR] Unable to track email processing result: " +
                            e.getClass().getSimpleName());
                    failedMessages++;
                }
            }

            inboxFolder.close(false);

            // --- 2. Fetch Sent folder (OUTBOUND) ---
            Folder sentFolder = findSentFolder(store);
            if (sentFolder != null) {
                sentFolder.open(Folder.READ_ONLY);

                List<Message> sentMessages = fetchMessagesFromFolder(sentFolder, cutoffDate);
                System.out.println("\n--- SENT: " + sentMessages.size() + " new emails ---\n");
                for (Message message : sentMessages) {
                    try {
                        ProcessingOutcome result = processTracked(
                                message, userEmail, DIRECTION_OUTBOUND,
                                messageId -> processSentEmail(
                                        message, messageId, userEmail,
                                        highPriorityEmails, mediumPriorityEmails, lowPriorityEmails));
                        totalSaved += result.saved();
                        failedMessages += result.retryableFailures();
                        deadLettered += result.deadLettered();
                    } catch (Exception e) {
                        System.err.println("[ERROR] Unable to track sent email processing result: " +
                                e.getClass().getSimpleName());
                        failedMessages++;
                    }
                }

                sentFolder.close(false);
            } else {
                System.out.println("\n[INFO] Sent folder not found - skipping outbound emails.");
            }

            printDeploymentSummary(deploymentNotifications);
            printPrioritySummary(highPriorityEmails, mediumPriorityEmails, lowPriorityEmails);

            if (!regularMessages.isEmpty()) {
                try {
                    List<EmailConversationService.ConversationMessage> conversationMessages =
                            conversationService.extractMessages(
                                    regularMessages.toArray(new Message[0]));
                    List<EmailConversationService.EmailConversation> conversations =
                            conversationService.groupConversations(conversationMessages);
                    System.out.println("\n========== EMAIL CONVERSATIONS ==========");
                    for (EmailConversationService.EmailConversation conv : conversations) {
                        System.out.println("----------------------------------");
                        System.out.println("Subject: " + conv.subject());
                        System.out.println("Messages: " + conv.messages().size());
                        System.out.println("Conversation ID: " + conv.conversationId());
                    }
                } catch (Exception e) {
                    System.out.println("\n[INFO] Conversation grouping skipped (folder closed): " + e.getClass().getSimpleName());
                }
            }

            completeFetch(userEmail,
                    new BatchResult(totalSaved, failedMessages, deadLettered));

        } finally {
            if (store.isConnected()) {
                store.close();
            }
        }
    }
    private int processSingleEmail(
            Message message, String messageId, String userEmail, String direction,
            List<DeploymentAggregationService.DeploymentNotification> deploymentNotifications,
            List<EmailRecord> highPriorityEmails,
            List<EmailRecord> mediumPriorityEmails,
            List<EmailRecord> lowPriorityEmails,
            List<Message> regularMessages
    ) throws Exception {

        String sender = getSender(message);
        String subject = message.getSubject();
        Date receivedDate = getMessageDate(message);
        String emailContent = contentExtractor.extractContent(message);

        EmailClassificationService.EmailCategory category =
                classificationService.classify(sender, subject);

        if (category == EmailClassificationService.EmailCategory.NEXUS_DEPLOYMENT) {
            int saved = saveEmailToDb(messageId, subject, sender, receivedDate, emailContent,
                    "NEXUS_DEPLOYMENT", "N/A", null, userEmail, direction);
            if (saved == 0) {
                return 0;
            }
            EmailClassificationService.NexusDeployment deployment =
                    classificationService.extractDeployment(subject);
            if (deployment != null) {
                deploymentNotifications.add(
                        new DeploymentAggregationService.DeploymentNotification(
                                deployment.serviceName(),
                                deployment.version(),
                                receivedDate
                        ));
            }
            return saved;
        }

        ImportantEmailDetectionService.EmailAnalysis analysis =
                importantService.analyze(subject, emailContent);

        EmailRecord record = new EmailRecord(
                sender, subject, analysis.category(),
                analysis.importance().name(), analysis.reason(),
                emailContent, receivedDate
        );

        int saved = saveEmailToDb(messageId, subject, sender, receivedDate, emailContent,
                analysis.category(), analysis.importance().name(),
                null, userEmail, direction);
        if (saved == 0) {
            return 0;
        }

        regularMessages.add(message);
        switch (analysis.importance()) {
            case HIGH -> highPriorityEmails.add(record);
            case MEDIUM -> mediumPriorityEmails.add(record);
            default -> lowPriorityEmails.add(record);
        }
        return saved;
    }

    private int processSentEmail(
            Message message, String messageId, String userEmail,
            List<EmailRecord> highPriorityEmails,
            List<EmailRecord> mediumPriorityEmails,
            List<EmailRecord> lowPriorityEmails
    ) throws Exception {

        String sender = getSender(message);
        String subject = message.getSubject();
        Date receivedDate = getMessageDate(message);
        String emailContent = contentExtractor.extractContent(message);

        int saved = saveEmailToDb(messageId, subject, sender, receivedDate, emailContent,
                "SENT_EMAIL", "LOW", null, userEmail, DIRECTION_OUTBOUND);
        if (saved == 0) {
            return 0;
        }

        System.out.println("[SENT] To: " + getRecipients(message) +
                " | Subject: " + subject);

        EmailRecord record = new EmailRecord(
                sender, subject, "SENT_EMAIL",
                "LOW", "Outbound email",
                emailContent, receivedDate
        );
        lowPriorityEmails.add(record);
        return saved;
    }

    private int saveEmailToDb(
            String messageId, String subject, String sender,
            Date receivedDate, String bodyParam, String category,
            String importance, String conversationId,
            String userEmail, String direction
    ) {
        if (emailRepository.existsByMessageIdAndUserEmail(messageId, userEmail)) {
            System.out.println("[DB SKIP] Already stored for user: " + truncate(subject, 50));
            return 0;
        }

        EmailMessage entity = new EmailMessage();
        entity.setMessageId(messageId);
        entity.setSubject(subject);
        entity.setSender(sender);
        entity.setBody(bodyParam);
        entity.setCategory(category);
        entity.setImportance(importance);
        entity.setConversationId(conversationId);
        entity.setUserEmail(userEmail);
        entity.setDirection(direction);

        if (receivedDate != null) {
            entity.setReceivedDate(
                    ZonedDateTime.ofInstant(
                            receivedDate.toInstant(), ZoneId.systemDefault()
                    ).toLocalDateTime());
        }

        emailRepository.save(entity);
        System.out.println("[DB SAVED] " + truncate(subject, 50) +
                " | " + category + " | " + direction);
        return 1;
    }

    private Properties createImapProperties() {
        Properties properties = new Properties();
        properties.put("mail.store.protocol", "imaps");
        properties.put("mail.imaps.host", HOST);
        properties.put("mail.imaps.port", PORT);
        properties.put("mail.imaps.ssl.enable", "true");
        properties.put("mail.imaps.connectiontimeout", "10000");
        properties.put("mail.imaps.timeout", "10000");
        return properties;
    }

    private List<Message> fetchMessagesFromFolder(Folder folder, Date cutoff) throws Exception {
        // cutoff is already calculated correctly by getFetchCutoff()
        // Use it directly — no extra day subtraction or time truncation
        SearchTerm searchTerm = new ReceivedDateTerm(
                jakarta.mail.search.ComparisonTerm.GE, cutoff);
        Message[] candidates = folder.search(searchTerm);
        System.out.println("[DEBUG] folder=" + folder.getName() +
                " | IMAP search(GE " + cutoff + ") returned: " + candidates.length);
        List<Message> messages = new ArrayList<>();
        for (Message msg : candidates) {
            messages.add(msg);
        }
        messages.sort((a, b) -> {
            Date dateA = getDateSafe(a);
            Date dateB = getDateSafe(b);
            if (dateA == null && dateB == null) return 0;
            if (dateA == null) return 1;
            if (dateB == null) return -1;
            return dateB.compareTo(dateA);
        });
        return messages;
    }

    private Folder findSentFolder(Store store) throws Exception {
        for (String name : SENT_FOLDER_NAMES) {
            try {
                Folder folder = store.getFolder(name);
                if (folder.exists()) {
                    System.out.println("[INFO] Found Sent folder: " + name);
                    return folder;
                }
            } catch (Exception e) {}
        }
        Folder[] allFolders = store.getDefaultFolder().list("*");
        for (Folder f : allFolders) {
            if (f.getName().toLowerCase().contains("sent")) {
                System.out.println("[INFO] Found Sent (auto): " + f.getName());
                return f;
            }
        }
        return null;
    }

    private String extractMessageId(Message message) {
        try {
            String[] headers = message.getHeader("Message-ID");
            if (headers != null && headers.length > 0 && !headers[0].isBlank()) {
                return headers[0].trim();
            }
        } catch (jakarta.mail.MessagingException ignored) {
            System.err.println("[WARN] Unable to read Message-ID header; using a fallback identifier.");
        }

        String subject = "";
        String date = "";
        String sender = "";
        String folder = "";
        try {
            String messageSubject = message.getSubject();
            subject = messageSubject == null ? "" : messageSubject;
        } catch (jakarta.mail.MessagingException ignored) {
            System.err.println("[WARN] Unable to read subject while creating fallback message ID.");
        }
        Date messageDate = getMessageDate(message);
        if (messageDate != null) {
            date = messageDate.toString();
        }
        try {
            sender = getSender(message);
        } catch (jakarta.mail.MessagingException ignored) {
            System.err.println("[WARN] Unable to read sender while creating fallback message ID.");
        }
        Folder messageFolder = message.getFolder();
        if (messageFolder != null) {
            folder = messageFolder.getFullName();
        }
        String fallback = folder + ":" + message.getMessageNumber() + ":" +
                subject + ":" + date + ":" + sender;
        return "NO-HEADER-" + java.util.UUID.nameUUIDFromBytes(
                fallback.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String getSender(Message message) throws jakarta.mail.MessagingException {
        Address[] from = message.getFrom();
        if (from != null && from.length > 0) return from[0].toString();
        return "Unknown";
    }

    private String getRecipients(Message message) throws jakarta.mail.MessagingException {
        StringBuilder sb = new StringBuilder();
        Address[] all = message.getAllRecipients();
        if (all != null) {
            for (int i = 0; i < all.length; i++) {
                if (i > 0) sb.append(", ");
                sb.append(all[i].toString());
            }
        }
        return sb.length() > 0 ? sb.toString() : "Unknown";
    }

    private Date getDateSafe(Message message) {
        try { return message.getReceivedDate(); }
        catch (jakarta.mail.MessagingException e) { return null; }
    }

    private Date getMessageDate(Message message) {
        Date receivedDate = getDateSafe(message);
        if (receivedDate != null) {
            return receivedDate;
        }
        try {
            return message.getSentDate();
        } catch (jakarta.mail.MessagingException e) {
            return null;
        }
    }

    /**
     * Re-read a 24-hour overlap before the last successful scan. Message ID
     * idempotency makes the overlap safe and protects against late arrivals.
     */
    LocalDateTime getFetchCutoff(String userEmail) {
        return checkpointRepository.findByUserEmail(userEmail)
                .map(checkpoint -> {
                    System.out.println("[CHECKPOINT] Previous run: " + checkpoint.getLastRunAt() +
                            " | Processed up to: " + checkpoint.getLastProcessedAt() +
                            " | Emails: " + checkpoint.getEmailsProcessed());
                    return checkpoint.getLastProcessedAt()
                            .minusHours(CHECKPOINT_OVERLAP_HOURS);
                })
                .orElseGet(() -> {
                    LocalDateTime cutoff = LocalDateTime.now().minusHours(24);
                    System.out.println("[CHECKPOINT] First run — fetching last 24h from: " + cutoff);
                    return cutoff;
                });
    }

    /**
     * A partial message failure leaves the prior checkpoint unchanged so the
     * next run retries the entire overlap window.
     */
    void completeFetch(String userEmail, BatchResult result) {
        if (result.retryableFailures() > 0) {
            System.err.println("[CHECKPOINT] Not advanced for " + userEmail +
                    " — " + result.retryableFailures() +
                    " message(s) will be retried.");
            return;
        }
        if (result.deadLettered() > 0) {
            System.err.println("[CHECKPOINT] Advancing with " + result.deadLettered() +
                    " message(s) in dead-letter state.");
        }
        updateCheckpoint(userEmail, result.saved());
    }

    private void updateCheckpoint(String userEmail, int emailsNew) {
        com.company.maildigest.entity.ProcessingCheckpoint checkpoint =
                checkpointRepository.findByUserEmail(userEmail)
                        .orElseGet(() -> {
                            com.company.maildigest.entity.ProcessingCheckpoint cp =
                                    new com.company.maildigest.entity.ProcessingCheckpoint();
                            cp.setUserEmail(userEmail);
                            return cp;
                        });

        LocalDateTime completedAt = LocalDateTime.now();
        checkpoint.setLastProcessedAt(completedAt);
        checkpoint.setLastRunAt(completedAt);
        checkpoint.setEmailsProcessed(emailsNew);

        checkpointRepository.save(checkpoint);

        System.out.println("\n[CHECKPOINT] Updated: " + userEmail +
                " | lastProcessedAt=" + completedAt +
                " | newEmails=" + emailsNew);
    }

    private void printDeploymentSummary(
            List<DeploymentAggregationService.DeploymentNotification> deploymentNotifications) {
        List<DeploymentAggregationService.DeploymentSummary> summaries =
                aggregationService.aggregate(deploymentNotifications);
        if (!summaries.isEmpty()) {
            aggregationService.printSummary(summaries);
        } else {
            System.out.println("\nNo deployment notifications found.");
        }
    }

    private void printPrioritySummary(
            List<EmailRecord> high, List<EmailRecord> medium, List<EmailRecord> low) {
        System.out.println("\n========== PRIORITY SUMMARY ==========");
        System.out.println("High: " + high.size() + " | Medium: " + medium.size() + " | Low: " + low.size());
        System.out.println("\n--- HIGH ---");
        for (EmailRecord e : high) {
            System.out.println("  " + e.subject() + " | " + e.sender() + " | " + e.reason());
        }
        System.out.println("\n--- MEDIUM ---");
        for (EmailRecord e : medium) {
            System.out.println("  " + e.subject() + " | " + e.sender());
        }
        System.out.println("\n--- LOW ---");
        for (EmailRecord e : low) {
            System.out.println("  " + e.subject() + " | " + e.sender() + " | " + e.category());
        }
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "(null)";
        return text.length() > maxLen ? text.substring(0, maxLen) + "..." : text;
    }
}
