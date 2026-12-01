package com.company.maildigest.service;

import com.company.maildigest.entity.ProcessingCheckpoint;
import com.company.maildigest.repository.EmailMessageRepository;
import com.company.maildigest.repository.ProcessingCheckpointRepository;
import com.company.maildigest.repository.UserRepository;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailFetchServiceTest {

    @Mock
    private EmailClassificationService classificationService;

    @Mock
    private DeploymentAggregationService aggregationService;

    @Mock
    private EmailContentExtractor contentExtractor;

    @Mock
    private ImportantEmailDetectionService importantService;

    @Mock
    private EmailConversationService conversationService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailMessageRepository emailRepository;

    @Mock
    private ProcessingCheckpointRepository checkpointRepository;

    @Mock
    private EmailFailureTrackingService failureTrackingService;

    @InjectMocks
    private EmailFetchService emailFetchService;

    @Test
    void extractionFailurePreventsCheckpointAdvancement() throws Exception {
        Message alreadyStored = mockMessageWithId("<mail-1>");
        when(emailRepository.existsByMessageIdAndUserEmail("<mail-1>", "alice@example.test"))
                .thenReturn(true);

        Message message = mockMessageWithId("<mail-2>");
        when(emailRepository.existsByMessageIdAndUserEmail("<mail-2>", "alice@example.test"))
                .thenReturn(false);
        when(message.getSubject()).thenReturn("Subject");
        when(message.getFrom()).thenReturn(null);
        when(contentExtractor.extractContent(message))
                .thenThrow(new MessagingException("content unavailable"));
        when(failureTrackingService.recordFailure(
                eq("alice@example.test"), eq("<mail-2>"), eq("INBOUND"), any(), any()))
                .thenReturn(EmailFailureTrackingService.RETRYABLE);

        EmailFetchService.BatchResult result = emailFetchService.processMessagesForUser(
                List.of(alreadyStored, message), "alice@example.test", "INBOUND");

        assertEquals(new EmailFetchService.BatchResult(0, 1, 0), result);
        emailFetchService.completeFetch("alice@example.test", result);

        verify(checkpointRepository, never()).save(any(ProcessingCheckpoint.class));
    }

    @Test
    void duplicateMessagesAreSuccessfulAndAllowCheckpointAdvancement() throws Exception {
        Message message = mockMessageWithId("<mail-1>");
        when(emailRepository.existsByMessageIdAndUserEmail("<mail-1>", "alice@example.test"))
                .thenReturn(true);

        EmailFetchService.BatchResult result = emailFetchService.processMessagesForUser(
                List.of(message), "alice@example.test", "INBOUND");

        assertEquals(new EmailFetchService.BatchResult(0, 0, 0), result);
        emailFetchService.completeFetch("alice@example.test", result);

        verify(checkpointRepository).save(any(ProcessingCheckpoint.class));
    }

    @Test
    void deadLetteredMessagesAreSkippedAndDoNotBlockCheckpoint() throws Exception {
        Message message = mockMessageWithId("<mail-1>");
        when(emailRepository.existsByMessageIdAndUserEmail("<mail-1>", "alice@example.test"))
                .thenReturn(false);
        when(failureTrackingService.isDeadLettered("alice@example.test", "<mail-1>"))
                .thenReturn(true);

        EmailFetchService.BatchResult result = emailFetchService.processMessagesForUser(
                List.of(message), "alice@example.test", "INBOUND");

        assertEquals(new EmailFetchService.BatchResult(0, 0, 1), result);
        emailFetchService.completeFetch("alice@example.test", result);

        verify(contentExtractor, never()).extractContent(message);
        verify(checkpointRepository).save(any(ProcessingCheckpoint.class));
    }

    @Test
    void nextFetchStartsOneOverlapWindowBeforeSuccessfulCheckpoint() {
        LocalDateTime lastSuccessfulScan = LocalDateTime.of(2026, 11, 30, 10, 0);
        ProcessingCheckpoint checkpoint = new ProcessingCheckpoint();
        checkpoint.setLastProcessedAt(lastSuccessfulScan);
        when(checkpointRepository.findByUserEmail("alice@example.test"))
                .thenReturn(Optional.of(checkpoint));

        assertEquals(lastSuccessfulScan.minusHours(24),
                emailFetchService.getFetchCutoff("alice@example.test"));
    }

    private Message mockMessageWithId(String messageId) throws MessagingException {
        Message message = org.mockito.Mockito.mock(Message.class);
        when(message.getHeader("Message-ID")).thenReturn(new String[]{messageId});
        return message;
    }
}
