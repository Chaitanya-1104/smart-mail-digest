package com.company.maildigest.service;

import com.company.maildigest.entity.EmailProcessingFailure;
import com.company.maildigest.entity.ProcessingCheckpoint;
import com.company.maildigest.repository.EmailProcessingFailureRepository;
import com.company.maildigest.repository.ProcessingCheckpointRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailFailureTrackingServiceTest {

    @Mock
    private EmailProcessingFailureRepository failureRepository;

    @Mock
    private ProcessingCheckpointRepository checkpointRepository;

    @Test
    void failuresBecomeDeadLetteredAtConfiguredAttemptLimitWithoutStoringMessageText() {
        AtomicReference<EmailProcessingFailure> storedFailure = new AtomicReference<>();
        when(failureRepository.findByUserEmailAndMessageId(anyString(), anyString()))
                .thenAnswer(invocation -> Optional.ofNullable(storedFailure.get()));
        when(failureRepository.save(any(EmailProcessingFailure.class)))
                .thenAnswer(invocation -> {
                    EmailProcessingFailure failure = invocation.getArgument(0);
                    storedFailure.set(failure);
                    return failure;
                });
        EmailFailureTrackingService service = new EmailFailureTrackingService(
                failureRepository, checkpointRepository, 2);
        Exception failure = new IllegalStateException("private email body text");

        assertEquals(EmailFailureTrackingService.RETRYABLE, service.recordFailure(
                "alice@example.test", "<mail-1>", "INBOUND", null, failure));
        assertEquals(EmailFailureTrackingService.DEAD_LETTER, service.recordFailure(
                "alice@example.test", "<mail-1>", "INBOUND", null, failure));
        assertEquals(2, storedFailure.get().getAttemptCount());
        assertEquals("IllegalStateException", storedFailure.get().getLastError());
        assertFalse(storedFailure.get().getLastError().contains("private email body text"));
    }

    @Test
    void requeueResetsAttemptsAndRewindsOnlyTheOwningUsersCheckpoint() {
        LocalDateTime receivedDate = LocalDateTime.of(2026, 11, 28, 8, 30);
        EmailProcessingFailure failure = new EmailProcessingFailure();
        failure.setUserEmail("alice@example.test");
        failure.setMessageId("<mail-1>");
        failure.setReceivedDate(receivedDate);
        failure.setAttemptCount(5);
        failure.setStatus(EmailFailureTrackingService.DEAD_LETTER);

        ProcessingCheckpoint checkpoint = new ProcessingCheckpoint();
        checkpoint.setUserEmail("alice@example.test");
        checkpoint.setLastProcessedAt(receivedDate.plusDays(3));
        when(failureRepository.findByIdAndUserEmail(17L, "alice@example.test"))
                .thenReturn(Optional.of(failure));
        when(checkpointRepository.findByUserEmail("alice@example.test"))
                .thenReturn(Optional.of(checkpoint));
        when(failureRepository.save(any(EmailProcessingFailure.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(checkpointRepository.save(any(ProcessingCheckpoint.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EmailFailureTrackingService service = new EmailFailureTrackingService(
                failureRepository, checkpointRepository, 5);
        service.requeue(17L, "alice@example.test");

        assertEquals(0, failure.getAttemptCount());
        assertEquals(EmailFailureTrackingService.RETRYABLE, failure.getStatus());
        assertEquals("Requeued", failure.getLastError());
        assertEquals(receivedDate.plusHours(24), checkpoint.getLastProcessedAt());
        ArgumentCaptor<ProcessingCheckpoint> checkpointCaptor =
                ArgumentCaptor.forClass(ProcessingCheckpoint.class);
        verify(checkpointRepository).save(checkpointCaptor.capture());
        assertEquals("alice@example.test", checkpointCaptor.getValue().getUserEmail());
    }
}
