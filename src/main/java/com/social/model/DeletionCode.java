package com.social.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Email code that confirms an account deletion. MongoDB removes it automatically after expiresAt. */
@Document("deletion_codes")
@Getter
@Setter
@NoArgsConstructor
public class DeletionCode {
    @Id
    private String userId;
    /** BCrypt hash of the code (the code itself is never stored). */
    private String otpHash;
    private int attempts;
    private Instant lastSentAt;

    @Indexed(expireAfter = "0s")
    private Instant expiresAt;
}
