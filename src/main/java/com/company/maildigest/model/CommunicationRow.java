package com.company.maildigest.model;

import java.time.LocalDateTime;

public record CommunicationRow(String subject, String sender, LocalDateTime date, String priority) {}