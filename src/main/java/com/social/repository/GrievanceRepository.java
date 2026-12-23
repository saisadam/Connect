package com.social.repository;

import com.social.model.Grievance;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;

public interface GrievanceRepository extends MongoRepository<Grievance, String> {
    long countByEmailAndCreatedAtAfter(String email, Instant after);

    long countByCreatedAtAfter(Instant after);
}
