package com.social.repository;

import com.social.model.DeletionCode;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface DeletionCodeRepository extends MongoRepository<DeletionCode, String> {
}
