package com.social.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Checks the ID token that "Continue with Google" gives the browser, using Google's tokeninfo endpoint. */
@Service
public class GoogleAuthService {
    private static final Logger log = LoggerFactory.getLogger(GoogleAuthService.class);

    public record GoogleUser(String email, String name, String picture) {}

    private final String clientId;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    public GoogleAuthService(@Value("${google.client-id:}") String clientId, ObjectMapper mapper) {
        this.clientId = clientId.trim();
        this.mapper = mapper;
    }

    public String clientId() {
        return clientId;
    }

    public GoogleUser verify(String credential) {
        if (clientId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Google sign-in is not configured. Set the GOOGLE_CLIENT_ID environment variable.");
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(
                            "https://oauth2.googleapis.com/tokeninfo?id_token="
                                    + URLEncoder.encode(credential, StandardCharsets.UTF_8)))
                    .timeout(Duration.ofSeconds(10)).GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google sign-in failed. Try again.");
            }
            JsonNode token = mapper.readTree(response.body());
            String iss = token.path("iss").asText();
            boolean issuerOk = iss.equals("accounts.google.com") || iss.equals("https://accounts.google.com");
            // the token must be made for THIS app, from Google, with a verified email
            if (!clientId.equals(token.path("aud").asText()) || !issuerOk
                    || !"true".equals(token.path("email_verified").asText())) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google sign-in failed. Try again.");
            }
            String email = token.path("email").asText("").toLowerCase();
            if (email.isBlank()) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google did not share an email address.");
            }
            return new GoogleUser(email, token.path("name").asText(""), token.path("picture").asText(""));
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Google token check failed", e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not reach Google. Try again.");
        }
    }
}
