package com.company.maildigest.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "users", uniqueConstraints = {
    @UniqueConstraint(name = "uk_user_email", columnNames = "email")
})
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String email;

    /**
     * IMAP password encrypted with AES-256-GCM.
     * Never store plaintext passwords here.
     */
    @Column(name = "imap_password_encrypted", nullable = false, length = 1000)
    private String imapPasswordEncrypted;

    @Column(nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "oauth_provider", length = 50)
    private String oauthProvider;

    @Column(name = "oauth_email", length = 255)
    private String oauthEmail;

    @Column(name = "oauth_access_token_encrypted", length = 2000)
    private String oauthAccessTokenEncrypted;

    @Column(name = "oauth_refresh_token_encrypted", length = 2000)
    private String oauthRefreshTokenEncrypted;

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    public User() {
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    // --- Getters and Setters ---

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getImapPasswordEncrypted() {
        return imapPasswordEncrypted;
    }

    public void setImapPasswordEncrypted(String imapPasswordEncrypted) {
        this.imapPasswordEncrypted = imapPasswordEncrypted;
    }

    public Boolean getIsActive() {
        return isActive;
    }

    public void setIsActive(Boolean isActive) {
        this.isActive = isActive;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getOauthProvider() {
        return oauthProvider;
    }

    public void setOauthProvider(String oauthProvider) {
        this.oauthProvider = oauthProvider;
    }

    public String getOauthEmail() {
        return oauthEmail;
    }

    public void setOauthEmail(String oauthEmail) {
        this.oauthEmail = oauthEmail;
    }

    public String getOauthAccessTokenEncrypted() {
        return oauthAccessTokenEncrypted;
    }

    public void setOauthAccessTokenEncrypted(String oauthAccessTokenEncrypted) {
        this.oauthAccessTokenEncrypted = oauthAccessTokenEncrypted;
    }

    public String getOauthRefreshTokenEncrypted() {
        return oauthRefreshTokenEncrypted;
    }

    public void setOauthRefreshTokenEncrypted(String oauthRefreshTokenEncrypted) {
        this.oauthRefreshTokenEncrypted = oauthRefreshTokenEncrypted;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
