package com.social.repository;

import com.social.model.Notification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface NotificationRepository extends MongoRepository<Notification, String> {
    List<Notification> findByUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);

    List<Notification> findByUserIdAndSeenFalse(String userId);

    long countByUserIdAndSeenFalse(String userId);

    List<Notification> findByUserIdAndActorIdAndTypeAndSeenFalse(String userId, String actorId, String type);
}
