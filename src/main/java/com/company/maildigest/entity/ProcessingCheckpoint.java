package com.company.maildigest.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Tracks the completion time of the last fully successful mailbox scan.
 * Fetches overlap this timestamp to safely retry late-arriving messages.
 */
@Entity
@Table(name = "processing_checkpoints", uniqueConstraints = {
    @UniqueConstraint(name = "uk_checkpoint_user", columnNames = "user_email")
})
public class ProcessingCheckpoint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_email", nullable = false, length = 255)
    private String userEmail;

    /**
     * The completion time of the last successful scan. The fetch service
     * subtracts its overlap window when calculating the next mailbox query.
     */
    @Column(name = "last_processed_at", nullable = false)
    private LocalDateTime lastProcessedAt;

    /**
     * When the last run completed successfully.
     */
    @Column(name = "last_run_at", nullable = false)
    private LocalDateTime lastRunAt;

    /**
     * How many new emails were processed in the last run.
     */
    @Column(name = "emails_processed")
    private Integer emailsProcessed = 0;

    public ProcessingCheckpoint() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public void setUserEmail(String userEmail) {
        this.userEmail = userEmail;
    }

    public LocalDateTime getLastProcessedAt() {
        return lastProcessedAt;
    }

    public void setLastProcessedAt(LocalDateTime lastProcessedAt) {
        this.lastProcessedAt = lastProcessedAt;
    }

    public LocalDateTime getLastRunAt() {
        return lastRunAt;
    }

    public void setLastRunAt(LocalDateTime lastRunAt) {
        this.lastRunAt = lastRunAt;
    }

    public Integer getEmailsProcessed() {
        return emailsProcessed;
    }

    public void setEmailsProcessed(Integer emailsProcessed) {
        this.emailsProcessed = emailsProcessed;
    }
}
