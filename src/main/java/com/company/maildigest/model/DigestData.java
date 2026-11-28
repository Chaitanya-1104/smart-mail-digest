package com.company.maildigest.model;

import java.time.LocalDateTime;
import java.util.List;

public record DigestData(
    String userEmail,
    LocalDateTime date,
    long total,
    long deployments,
    long important,
    long general,
    List<DeploymentRow> deploymentRows,
    List<CommunicationRow> generalRows,
    List<CommunicationRow> importantRows
) {}