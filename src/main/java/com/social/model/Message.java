package com.social.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("messages")
@Getter
@Setter
@NoArgsConstructor
public class Message {
    @Id
    private String id;

    @Indexed
    private String senderId;

    @Indexed
    private String recipientId;
    private String text;
    private Instant createdAt = Instant.now();

    /** When the recipient saw the message; null while it is still unseen. */
    private Instant readAt;
}
