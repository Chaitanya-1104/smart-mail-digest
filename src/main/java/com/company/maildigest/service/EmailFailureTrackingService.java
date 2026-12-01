package com.company.maildigest.service;

import com.company.maildigest.entity.EmailProcessingFailure;
import com.company.maildigest.entity.ProcessingCheckpoint;
import com.company.maildigest.repository.EmailProcessingFailureRepository;
import com.company.maildigest.repository.ProcessingCheckpointRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class EmailFailureTrackingService {

    public static final String RETRYABLE = "RETRYABLE";
    public static final String DEAD_LETTER = "DEAD_LETTER";

    private final EmailProcessingFailureRepository failureRepository;
    private final ProcessingCheckpointRepository checkpointRepository;
    private final int maxAttempts;

    public EmailFailureTrackingService(
            EmailProcessingFailureRepository failureRepository,
            ProcessingCheckpointRepository checkpointRepository,
            @Value("${mail.processing.max-attempts:5}") int maxAttempts) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("mail.processing.max-attempts must be at least 1");
        }
        this.failureRepository = failureRepository;
        this.checkpointRepository = checkpointRepository;
        this.maxAttempts = maxAttempts;
    }

    public boolean isDeadLettered(String userEmail, String messageId) {
        return failureRepository.findByUserEmailAndMessageId(userEmail, messageId)
                .map(failure -> DEAD_LETTER.equals(failure.getStatus()))
                .orElse(false);
    }

    @Transactional
    public String recordFailure(
            String userEmail,
            String messageId,
            String direction,
            LocalDateTime receivedDate,
            Exception error) {
        LocalDateTime now = LocalDateTime.now();
        EmailProcessingFailure failure = failureRepository
                .findByUserEmailAndMessageId(userEmail, messageId)
                .orElseGet(() -> {
                    EmailProcessingFailure created = new EmailProcessingFailure();
                    created.setUserEmail(userEmail);
                    created.setMessageId(messageId);
                    created.setFirstFailedAt(now);
                    created.setAttemptCount(0);
                    return created;
                });

        if (DEAD_LETTER.equals(failure.getStatus())) {
            return DEAD_LETTER;
        }

        failure.setDirection(direction);
        failure.setAttemptCount(failure.getAttemptCount() + 1);
        failure.setStatus(failure.getAttemptCount() >= maxAttempts ? DEAD_LETTER : RETRYABLE);
        failure.setLastError(error.getClass().getSimpleName());
        failure.setReceivedDate(receivedDate);
        failure.setLastFailedAt(now);
        failureRepository.save(failure);
        return failure.getStatus();
    }

    @Transactional
    public void resolve(String userEmail, String messageId) {
        failureRepository.deleteByUserEmailAndMessageId(userEmail, messageId);
    }

    public List<EmailProcessingFailure> listForUser(String userEmail) {
        return failureRepository.findTop100ByUserEmailOrderByLastFailedAtDesc(userEmail);
    }

    @Transactional
    public void requeue(Long failureId, String userEmail) {
        EmailProcessingFailure failure = failureRepository.findByIdAndUserEmail(failureId, userEmail)
                .orElseThrow(() -> new FailureNotFoundException("Failed message not found"));
        if (!DEAD_LETTER.equals(failure.getStatus())) {
            throw new FailureNotRetryableException("Only dead-lettered messages can be requeued");
        }
        if (failure.getReceivedDate() == null) {
            throw new FailureNotRetryableException(
                    "This message has no usable date and cannot be requeued automatically");
        }

        failure.setAttemptCount(0);
        failure.setStatus(RETRYABLE);
        failure.setLastError("Requeued");
        failure.setLastFailedAt(LocalDateTime.now());
        failureRepository.save(failure);

        LocalDateTime rewindTo = failure.getReceivedDate().plusHours(24);
        ProcessingCheckpoint checkpoint = checkpointRepository.findByUserEmail(userEmail)
                .orElseGet(() -> {
                    ProcessingCheckpoint created = new ProcessingCheckpoint();
                    created.setUserEmail(userEmail);
                    created.setLastRunAt(LocalDateTime.now());
                    created.setEmailsProcessed(0);
                    return created;
                });
        if (checkpoint.getLastProcessedAt() == null
                || rewindTo.isBefore(checkpoint.getLastProcessedAt())) {
            checkpoint.setLastProcessedAt(rewindTo);
        }
        checkpointRepository.save(checkpoint);
    }

    public static class FailureNotFoundException extends RuntimeException {
        public FailureNotFoundException(String message) {
            super(message);
        }
    }

    public static class FailureNotRetryableException extends RuntimeException {
        public FailureNotRetryableException(String message) {
            super(message);
        }
    }
}
