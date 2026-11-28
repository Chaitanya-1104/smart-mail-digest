package com.company.maildigest.model;

import java.time.LocalDateTime;

public record DeploymentRow(String service, String version, long count) {}