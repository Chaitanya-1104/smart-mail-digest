package com.company.maildigest.repository;

import com.company.maildigest.entity.EmailMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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
    List<EmailMessage> findByUserEmailAndReceivedDateBetween(
            String userEmail, LocalDateTime start, LocalDateTime end);

    @Query("SELECT e FROM EmailMessage e WHERE e.userEmail = :userEmail " +
            "AND e.receivedDate BETWEEN :start AND :end " +
            "AND (:direction IS NULL OR LOWER(e.direction) = LOWER(:direction)) " +
            "AND (:category IS NULL OR LOWER(e.category) = LOWER(:category))")
    Page<EmailMessage> findPageByUserAndFilters(
            @Param("userEmail") String userEmail,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end,
            @Param("direction") String direction,
            @Param("category") String category,
            Pageable pageable);

    // ---- Category filters ----
    List<EmailMessage> findByUserEmailAndCategory(
            String userEmail, String category);

    List<EmailMessage> findByUserEmailAndCategoryAndReceivedDateBetween(
            String userEmail, String category, LocalDateTime start, LocalDateTime end);

    // ---- Importance filters ----
    List<EmailMessage> findByUserEmailAndImportanceIn(
            String userEmail, List<String> importanceLevels);

    Page<EmailMessage> findByUserEmailAndImportanceIn(
            String userEmail, List<String> importanceLevels, Pageable pageable);

    @Query("SELECT e FROM EmailMessage e WHERE " +
           "e.userEmail = :userEmail AND (" +
           "LOWER(e.subject) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
           "LOWER(e.body) LIKE LOWER(CONCAT('%', :keyword, '%')))")
    List<EmailMessage> searchByKeywordAndUserEmail(
            @Param("keyword") String keyword, @Param("userEmail") String userEmail);

    @Query(
            value = "SELECT e FROM EmailMessage e WHERE e.userEmail = :userEmail AND (" +
                    "LOWER(e.subject) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
                    "LOWER(e.body) LIKE LOWER(CONCAT('%', :keyword, '%')))",
            countQuery = "SELECT COUNT(e) FROM EmailMessage e WHERE e.userEmail = :userEmail AND (" +
                    "LOWER(e.subject) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
                    "LOWER(e.body) LIKE LOWER(CONCAT('%', :keyword, '%')))")
    Page<EmailMessage> searchPageByKeywordAndUserEmail(
            @Param("keyword") String keyword,
            @Param("userEmail") String userEmail,
            Pageable pageable);

    // ---- Latest N ----
    @Query("SELECT e FROM EmailMessage e ORDER BY e.receivedDate DESC")
    List<EmailMessage> findTop50ByOrderByReceivedDateDesc();
}
