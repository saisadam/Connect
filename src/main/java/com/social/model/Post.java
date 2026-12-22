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

@Document("posts")
@Getter
@Setter
@NoArgsConstructor
public class Post {
    @Id
    private String id;

    @Indexed
    private String authorId;
    private String authorUsername;
    private String content;
    private String imageUrl;
    /** ImageKit file id, kept so the image can be deleted together with the post. */
    private String imageFileId;

    /** IDs of the users who liked this post. */
    private Set<String> likes = new HashSet<>();

    private Instant createdAt = Instant.now();
}
