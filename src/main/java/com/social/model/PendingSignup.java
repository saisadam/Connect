package com.social.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * A sign-up waiting for its email code. The account is only created after the code is verified.
 * MongoDB removes these documents automatically once expiresAt has passed.
 */
@Document("pending_signups")
@Getter
@Setter
@NoArgsConstructor
public class PendingSignup {
    /** The (lower-case) email address. */
    @Id
    private String email;

    private String username;
    private String displayName;
    /** Date of birth as yyyy-MM-dd (text, so time zones can never shift the day). */
    private String dob;
    private String gender;
    private String address;
    /** BCrypt hash of the password the user chose. */
    private String passwordHash;
    /** BCrypt hash of the one-time code (the code itself is never stored). */
    private String otpHash;
    /** Set only for users under 18. */
    private String parentEmail;
    private String parentOtpHash;
    private int attempts;
    private Instant lastSentAt;

    @Indexed(expireAfter = "0s")
    private Instant expiresAt;
}
