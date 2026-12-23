package com.social.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Document("users")
@Getter
@Setter
@NoArgsConstructor
public class User {
    @Id
    private String id;

    @Indexed(unique = true)
    private String username;

    @Indexed(unique = true)
    private String email;

    private String password;
    private String displayName;
    private String bio = "";

    /** Private sign-up details: never include these in UserView. */
    private String dob;          // yyyy-MM-dd
    private String gender;
    private String address;
    /** For users who signed up under 18: who consented, and when. */
    private String parentEmail;
    private Instant parentConsentAt;

    /** Profile picture and banner (stored on ImageKit; the file ids let us delete replaced images). */
    private String avatarUrl;
    private String avatarFileId;
    private String bannerUrl;
    private String bannerFileId;

    /** True once the email address was confirmed (by one-time code or by Google). */
    private boolean emailVerified;

    /** When the user last disconnected (used for the "last seen" text in chat). */
    private Instant lastSeen;

    /** IDs of the users this user follows. */
    private Set<String> following = new HashSet<>();

    private Instant createdAt = Instant.now();
}
