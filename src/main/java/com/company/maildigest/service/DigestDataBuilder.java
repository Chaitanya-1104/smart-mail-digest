package com.company.maildigest.service;

import com.company.maildigest.entity.EmailMessage;
import com.company.maildigest.model.CommunicationRow;
import com.company.maildigest.model.DeploymentRow;
import com.company.maildigest.model.DigestData;
import com.company.maildigest.repository.EmailMessageRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class DigestDataBuilder {

    private final EmailMessageRepository emailRepository;

    public DigestDataBuilder(EmailMessageRepository emailRepository) {
        this.emailRepository = emailRepository;
    }

    /**
     * Builds a DigestData object for a specific user from the last 24 hours of emails.
     */
    public DigestData buildForUser(String userEmail) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime since = now.minusDays(1);

        List<EmailMessage> emails = emailRepository
                .findByUserEmailAndReceivedDateBetween(userEmail, since, now)
                .stream()
                .sorted(Comparator.comparing(EmailMessage::getReceivedDate).reversed())
                .collect(Collectors.toList());

        long total = emails.size();
        long deployments = emails.stream()
                .filter(e -> "NEXUS_DEPLOYMENT".equals(e.getCategory())).count();
        long important = emails.stream()
                .filter(e -> "HIGH".equals(e.getImportance()) || "MEDIUM".equals(e.getImportance())).count();
        long general = total - deployments - important;

        return new DigestData(
                userEmail,
                now,
                total,
                deployments,
                important,
                general,
                buildDeploymentRows(emails),
                buildGeneralRows(emails),
                buildImportantRows(emails)
        );
    }

    private List<DeploymentRow> buildDeploymentRows(List<EmailMessage> emails) {
        Map<String, String> latestVersion = new LinkedHashMap<>();
        Map<String, Long> countMap = new LinkedHashMap<>();

        for (EmailMessage e : emails.stream()
                .filter(m -> "NEXUS_DEPLOYMENT".equals(m.getCategory()))
                .collect(Collectors.toList())) {
            String svc = extractService(e.getSubject());
            String ver = extractVersion(e.getSubject());
            latestVersion.merge(svc, ver, (first, second) -> first);
            countMap.merge(svc, 1L, Long::sum);
        }

        List<DeploymentRow> rows = new ArrayList<>();
        for (Map.Entry<String, String> entry : latestVersion.entrySet()) {
            rows.add(new DeploymentRow(entry.getKey(), entry.getValue(),
                    countMap.getOrDefault(entry.getKey(), 0L)));
        }
        return rows;
    }

    private List<CommunicationRow> buildGeneralRows(List<EmailMessage> emails) {
        return emails.stream()
                .filter(m -> !"NEXUS_DEPLOYMENT".equals(m.getCategory()))
                .filter(m -> !"SENT_EMAIL".equals(m.getCategory()))
                .filter(m -> !"OUTBOUND".equals(m.getDirection()))
                .map(m -> new CommunicationRow(m.getSubject(), m.getSender(),
                        m.getReceivedDate(), m.getCategory()))
                .collect(Collectors.toList());
    }

    private List<CommunicationRow> buildImportantRows(List<EmailMessage> emails) {
        return emails.stream()
                .filter(m -> "HIGH".equals(m.getImportance()) || "MEDIUM".equals(m.getImportance()))
                .map(m -> new CommunicationRow(m.getSubject(), m.getSender(),
                        m.getReceivedDate(), m.getImportance()))
                .collect(Collectors.toList());
    }

    String extractService(String subject) {
        if (subject == null) return "unknown";
        int be = subject.indexOf(']');
        if (be > 0) {
            String[] p = subject.substring(be + 1).trim().split("\\s+");
            return p.length > 0 ? p[0] : subject;
        }
        return subject;
    }

    String extractVersion(String subject) {
        if (subject == null) return "unknown";
        int bs = subject.indexOf('[');
        int be = subject.indexOf(']');
        return bs >= 0 && be > bs ? subject.substring(bs + 1, be) : "unknown";
    }
}