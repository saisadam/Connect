package com.social.service;

import com.social.model.Comment;
import com.social.model.DeletionCode;
import com.social.model.Message;
import com.social.model.Notification;
import com.social.model.PendingSignup;
import com.social.model.Post;
import com.social.model.User;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.List;

/** Permanently removes a user and everything that belongs to them. */
@Service
public class AccountService {
    private final MongoTemplate mongo;
    private final ImageService images;
    private final RealtimeHandler realtime;

    public AccountService(MongoTemplate mongo, ImageService images, RealtimeHandler realtime) {
        this.mongo = mongo;
        this.images = images;
        this.realtime = realtime;
    }

    public void delete(User user) {
        String id = user.getId();

        // own posts, with their photos and every comment on them
        List<Post> own = mongo.find(Query.query(Criteria.where("authorId").is(id)), Post.class);
        for (Post p : own) {
            images.delete(p.getImageFileId());
            mongo.remove(Query.query(Criteria.where("postId").is(p.getId())), Comment.class);
            mongo.remove(p);
        }

        // what the user left on other people's content
        mongo.remove(Query.query(Criteria.where("authorId").is(id)), Comment.class);
        mongo.updateMulti(Query.query(Criteria.where("likes").is(id)), new Update().pull("likes", id), Post.class);
        mongo.updateMulti(Query.query(Criteria.where("following").is(id)), new Update().pull("following", id), User.class);

        // chats (both directions) and notifications received or caused
        mongo.remove(Query.query(new Criteria().orOperator(
                Criteria.where("senderId").is(id), Criteria.where("recipientId").is(id))), Message.class);
        mongo.remove(Query.query(new Criteria().orOperator(
                Criteria.where("userId").is(id), Criteria.where("actorId").is(id))), Notification.class);

        images.delete(user.getAvatarFileId());
        images.delete(user.getBannerFileId());
        mongo.remove(Query.query(Criteria.where("_id").is(user.getEmail())), PendingSignup.class);
        mongo.remove(Query.query(Criteria.where("_id").is(id)), DeletionCode.class);

        // the account goes last, so a failure above can simply be retried
        mongo.remove(Query.query(Criteria.where("_id").is(id)), User.class);
        realtime.disconnect(id);
    }
}
