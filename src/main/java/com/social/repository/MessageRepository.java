package com.social.repository;

import com.social.model.Message;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.util.List;

public interface MessageRepository extends MongoRepository<Message, String> {
    @Query("{ $or: [ { senderId: ?0, recipientId: ?1 }, { senderId: ?1, recipientId: ?0 } ] }")
    List<Message> findConversation(String userA, String userB, Sort sort);

    @Query("{ $or: [ { senderId: ?0 }, { recipientId: ?0 } ] }")
    List<Message> findAllFor(String userId, Sort sort);
}
