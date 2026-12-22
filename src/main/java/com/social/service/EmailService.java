package com.social.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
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
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    public EmailService(@Value("${brevo.api-key:}") String apiKey,
                        @Value("${mail.from-email:}") String fromEmail,
                        @Value("${mail.from-name:Connect}") String fromName,
                        ObjectMapper mapper) {
        this.apiKey = apiKey;
        this.fromEmail = fromEmail;
        this.fromName = fromName;
        this.mapper = mapper;
    }

    public boolean isConfigured() {
        return !apiKey.isBlank() && !fromEmail.isBlank();
    }

    public void sendOtp(String to, String otp) {
        if (!isConfigured()) {
            // Development convenience: no email provider set up, so show the code in the server console.
            log.warn("EMAIL NOT CONFIGURED - verification code for {} is {} (development only)", to, otp);
            return;
        }
        try {
            String html = "<div style=\"font-family:Arial,sans-serif;max-width:420px\">"
                    + "<h2>Verify your email</h2>"
                    + "<p>Your verification code is:</p>"
                    + "<p style=\"font-size:32px;font-weight:bold;letter-spacing:6px\">" + otp + "</p>"
                    + "<p>It expires in 10 minutes. If you did not try to sign up, you can ignore this email.</p></div>";
            Map<String, Object> body = Map.of(
                    "sender", Map.of("name", fromName, "email", fromEmail),
                    "to", List.of(Map.of("email", to)),
                    "subject", "Your " + fromName + " verification code: " + otp,
                    "htmlContent", html);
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
            log.error("Could not send the verification email", e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not send the verification email. Check the address and try again.");
        }
    }
}
