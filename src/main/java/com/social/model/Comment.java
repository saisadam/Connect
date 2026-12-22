package com.social.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("comments")
@Getter
@Setter
@NoArgsConstructor
public class Comment {
    @Id
    private String id;

    @Indexed
    private String postId;
    private String authorId;
    private String authorUsername;
    private String text;
    private Instant createdAt = Instant.now();
}
