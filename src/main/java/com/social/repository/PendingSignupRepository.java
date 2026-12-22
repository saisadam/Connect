package com.social.repository;

import com.social.model.PendingSignup;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PendingSignupRepository extends MongoRepository<PendingSignup, String> {
}
