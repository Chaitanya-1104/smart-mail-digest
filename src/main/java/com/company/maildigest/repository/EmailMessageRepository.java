package com.company.maildigest.repository;

import com.company.maildigest.entity.EmailMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EmailMessageRepository extends JpaRepository<EmailMessage, Long> {

    Optional<EmailMessage> findByMessageId(String messageId);

    boolean existsByMessageId(String messageId);

    List<EmailMessage> findByUserEmail(String userEmail);

    List<EmailMessage> findByUserEmailAndDirection(String userEmail, String direction);

    // Duplicate check per user (same Message-ID can exist for different users)
    boolean existsByMessageIdAndUserEmail(String messageId, String userEmail);

    // ---- Date range queries ----
    List<EmailMessage> findByReceivedDateBetween(LocalDateTime start, LocalDateTime end);

    List<EmailMessage> findByUserEmailAndReceivedDateBetween(
            String userEmail, LocalDateTime start, LocalDateTime end);

    // ---- Category filters ----
    List<EmailMessage> findByCategory(String category);

    List<EmailMessage> findByCategoryAndReceivedDateBetween(
            String category, LocalDateTime start, LocalDateTime end);

    List<EmailMessage> findByUserEmailAndCategory(
            String userEmail, String category);

    // ---- Importance filters ----
    List<EmailMessage> findByImportanceIn(List<String> importanceLevels);

    List<EmailMessage> findByUserEmailAndImportanceIn(
            String userEmail, List<String> importanceLevels);

    // ---- Search ----
    List<EmailMessage> findBySubjectContainingIgnoreCase(String keyword);

    @Query("SELECT e FROM EmailMessage e WHERE " +
           "LOWER(e.subject) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(e.body) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    List<EmailMessage> searchByKeyword(@Param("keyword") String keyword);

    // ---- Deployment-specific ----
    List<EmailMessage> findByCategoryAndUserEmail(
            String category, String userEmail);

    // ---- Latest N ----
    @Query("SELECT e FROM EmailMessage e ORDER BY e.receivedDate DESC")
    List<EmailMessage> findTop50ByOrderByReceivedDateDesc();
}
