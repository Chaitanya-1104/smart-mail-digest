package com.company.maildigest.repository;

import com.company.maildigest.entity.ProcessingCheckpoint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProcessingCheckpointRepository extends JpaRepository<ProcessingCheckpoint, Long> {

    Optional<ProcessingCheckpoint> findByUserEmail(String userEmail);
}
