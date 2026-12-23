package com.social.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** A message sent through the Contact / Grievance page. */
@Document("grievances")
@Getter
@Setter
@NoArgsConstructor
public class Grievance {
    @Id
    private String id;

    /** Reference number shown to the sender, for example CN-7F3A9C21. */
    private String reference;
    private String name;

    @Indexed
    private String email;
    private String category;
    private String message;

    /** OPEN until the team changes it (for example in MongoDB Compass). */
    private String status = "OPEN";

    @Indexed
    private Instant createdAt = Instant.now();
}
