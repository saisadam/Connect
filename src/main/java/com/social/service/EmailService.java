package com.social.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.social.model.Grievance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sends the verification code by email through the Brevo HTTPS API (https://www.brevo.com).
 * An HTTP API is used instead of SMTP because free hosting plans (for example Render) block SMTP ports.
 */
@Service
public class EmailService {
    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final String apiKey;
    private final String fromEmail;
    private final String fromName;
    private final ObjectMapper mapper;
    private final String supportEmail;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    public EmailService(@Value("${brevo.api-key:}") String apiKey,
                        @Value("${mail.from-email:}") String fromEmail,
                        @Value("${mail.from-name:Connect}") String fromName,
                        @Value("${app.support-email}") String supportEmail,
                        ObjectMapper mapper) {
        this.supportEmail = supportEmail;
        this.apiKey = apiKey;
        this.fromEmail = fromEmail;
        this.fromName = fromName;
        this.mapper = mapper;
    }

    public boolean isConfigured() {
        return !apiKey.isBlank() && !fromEmail.isBlank();
    }

    public void sendOtp(String to, String otp) {
        sendCode(to, otp, "Verify your email", "Your " + fromName + " verification code: " + otp,
                "If you did not try to sign up, you can ignore this email.", "verification");
    }

    public void sendParentConsentCode(String to, String otp, String childName, String childEmail) {
        sendCode(to, otp, "Parent consent needed", fromName + ": parent consent code",
                escape(childName) + " (" + escape(childEmail) + ") is under 18 and wants to join " + fromName
                        + ", where users share posts and photos, follow each other and chat. We collect their name, "
                        + "email, date of birth, gender, address and what they post. Give this code to them only if "
                        + "you are their parent or guardian and you agree. Read the Privacy Policy and Terms on the "
                        + "Connect website first. To withdraw consent later, write to " + supportEmail + ".",
                "parent consent");
    }

    public void sendDeletionCode(String to, String otp) {
        sendCode(to, otp, "Confirm account deletion", "Your " + fromName + " account deletion code: " + otp,
                "Entering this code permanently deletes your account. If you did not ask for this, "
                        + "do not share the code, and change your password or contact us.", "account deletion");
    }

    /** Forwards a Contact / Grievance message to the team; "reply" goes straight to the sender. */
    public void sendGrievance(Grievance g) {
        if (!isConfigured()) {
            log.warn("EMAIL NOT CONFIGURED - grievance {} is only saved in the database", g.getReference());
            return;
        }
        String html = "<div style=\"font-family:Arial,sans-serif\"><h2>" + escape(g.getCategory()) + "</h2>"
                + "<p><b>Reference:</b> " + g.getReference() + "<br><b>From:</b> " + escape(g.getName())
                + " (" + escape(g.getEmail()) + ")</p>"
                + "<p style=\"white-space:pre-wrap\">" + escape(g.getMessage()) + "</p></div>";
        send(supportEmail, "[" + g.getReference() + "] " + g.getCategory(), html, g.getEmail());
    }

    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text, "UTF-8");
    }

    private void sendCode(String to, String otp, String heading, String subject, String note, String purpose) {
        if (!isConfigured()) {
            // Development convenience: no email provider set up, so show the code in the server console.
            log.warn("EMAIL NOT CONFIGURED - {} code for {} is {} (development only)", purpose, to, otp);
            return;
        }
        String html = "<div style=\"font-family:Arial,sans-serif;max-width:420px\">"
                + "<h2>" + heading + "</h2>"
                + "<p>Your code is:</p>"
                + "<p style=\"font-size:32px;font-weight:bold;letter-spacing:6px\">" + otp + "</p>"
                + "<p>It expires in 10 minutes. " + note + "</p></div>";
        send(to, subject, html, null);
    }

    private void send(String to, String subject, String html, String replyTo) {
        try {
            Map<String, Object> body = new HashMap<>(Map.of(
                    "sender", Map.of("name", fromName, "email", fromEmail),
                    "to", List.of(Map.of("email", to)),
                    "subject", subject,
                    "htmlContent", html));
            if (replyTo != null) body.put("replyTo", Map.of("email", replyTo));
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.brevo.com/v3/smtp/email"))
                    .timeout(Duration.ofSeconds(15))
                    .header("api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                log.error("Brevo rejected the email ({}): {}", response.statusCode(), response.body());
                String reason = "";
                try {
                    reason = mapper.readTree(response.body()).path("message").asText("");
                } catch (Exception ignored) { /* body was not JSON */ }
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Email service refused to send (" + response.statusCode() + "): "
                                + (reason.isBlank() ? "no reason given" : reason));
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Could not send the email", e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not send the email. Check the address and try again.");
        }
    }
}
