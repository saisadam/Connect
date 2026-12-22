package com.social.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("notifications")
@Getter
@Setter
@NoArgsConstructor
public class Notification {
    @Id
    private String id;

    /** The user who receives the notification. */
    @Indexed
    private String userId;

    private String actorId;
    private String actorUsername;

    /** FOLLOW, LIKE or COMMENT. */
    private String type;
    private String text;

    /** Related object (post id or user id). */
    private String refId;
    private boolean seen = false;
    private Instant createdAt = Instant.now();
}
