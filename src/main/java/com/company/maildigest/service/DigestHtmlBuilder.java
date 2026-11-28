package com.company.maildigest.service;

import com.company.maildigest.model.CommunicationRow;
import com.company.maildigest.model.DeploymentRow;
import com.company.maildigest.model.DigestData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;

@Service
public class DigestHtmlBuilder {

    private static final Logger log = LoggerFactory.getLogger(DigestHtmlBuilder.class);
    private static final String TEMPLATE_PATH = "templates/digest-email.html";

    private final ThreadLocal<String> templateCache = ThreadLocal.withInitial(() -> loadTemplate());

    /**
     * Renders a DigestData object into an HTML email string.
     */
    public String render(DigestData data) {
        return templateCache.get()
                .replace("{{DATE}}", data.date().format(DateTimeFormatter.ofPattern("dd MMMM yyyy")))
                .replace("{{TOTAL}}", String.valueOf(data.total()))
                .replace("{{DEPLOYMENTS}}", String.valueOf(data.deployments()))
                .replace("{{IMPORTANT}}", String.valueOf(data.important()))
                .replace("{{GENERAL}}", String.valueOf(data.general()))
                .replace("{{DEPLOY_TABLE}}", buildDeployTable(data.deploymentRows()))
                .replace("{{GENERAL_LIST}}", buildCommList(data.generalRows(), "gen-item"))
                .replace("{{IMPORTANT_LIST}}", buildCommList(data.importantRows(), "imp-item"))
                .replace("{{TIMESTAMP}}", data.date().toString());
    }

    private String buildDeployTable(java.util.List<DeploymentRow> rows) {
        if (rows.isEmpty()) return "<p>No deployments in the last 24 hours.</p>";
        StringBuilder sb = new StringBuilder();
        sb.append("<table class='deploy'>");
        sb.append("<tr><th>Service</th><th>Version</th><th>Count</th></tr>");
        for (DeploymentRow r : rows) {
            sb.append("<tr><td>").append(escHtml(r.service()))
              .append("</td><td>").append(escHtml(r.version()))
              .append("</td><td>").append(r.count()).append("</td></tr>");
        }
        sb.append("</table>");
        return sb.toString();
    }

    private String buildCommList(java.util.List<CommunicationRow> rows, String cssClass) {
        if (rows.isEmpty()) return "<p>No communications in the last 24 hours.</p>";
        StringBuilder sb = new StringBuilder();
        int i = 1;
        for (CommunicationRow r : rows) {
            sb.append("<div class='").append(cssClass).append("'>");
            sb.append("<div class='subj'>").append(i).append(". ")
              .append(escHtml(r.subject())).append("</div>");
            sb.append("<div class='meta'>From: ").append(escHtml(r.sender()));
            if (r.date() != null)
                sb.append(" | ").append(r.date().format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm")));
            if (r.priority() != null && !"GENERAL".equals(r.priority()))
                sb.append(" | Priority: ").append(r.priority());
            sb.append("</div></div>");
            i++;
        }
        return sb.toString();
    }

    private String loadTemplate() {
        try (InputStream is = new ClassPathResource(TEMPLATE_PATH).getInputStream()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("[HTML] Template load error: {}", e.getMessage());
            return "<html><body><p>Error loading digest template.</p></body></html>";
        }
    }

    private String escHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;").replace("<", "&lt;")
                   .replace(">", "&gt;").replace("\"", "&quot;");
    }
}