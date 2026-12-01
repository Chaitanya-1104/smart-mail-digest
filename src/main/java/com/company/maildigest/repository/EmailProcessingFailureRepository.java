package com.company.maildigest.repository;

import com.company.maildigest.entity.EmailProcessingFailure;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EmailProcessingFailureRepository
        extends JpaRepository<EmailProcessingFailure, Long> {

    Optional<EmailProcessingFailure> findByUserEmailAndMessageId(
            String userEmail, String messageId);

    Optional<EmailProcessingFailure> findByIdAndUserEmail(Long id, String userEmail);

    List<EmailProcessingFailure> findTop100ByUserEmailOrderByLastFailedAtDesc(
            String userEmail);

    void deleteByUserEmailAndMessageId(String userEmail, String messageId);
}
