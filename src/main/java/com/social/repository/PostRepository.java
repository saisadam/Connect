package com.social.repository;

import com.social.model.Post;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;

public interface PostRepository extends MongoRepository<Post, String> {
    List<Post> findByAuthorIdInOrderByCreatedAtDesc(Collection<String> authorIds, Pageable pageable);

    List<Post> findByAuthorIdOrderByCreatedAtDesc(String authorId);
}
