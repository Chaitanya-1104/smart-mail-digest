package com.company.maildigest.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Tracks the last successful processing time per user.
 * Used for incremental fetching — only fetch emails newer than lastProcessedAt.
 */
@Entity
@Table(name = "processing_checkpoints", uniqueConstraints = {
    @UniqueConstraint(name = "uk_checkpoint_user", columnNames = "user_email")
})
public class ProcessingCheckpoint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_email", nullable = false, unique = true, length = 255)
    private String userEmail;

    /**
     * The cutoff date. Only emails received AFTER this time are fetched.
     * Updated after every successful run.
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
