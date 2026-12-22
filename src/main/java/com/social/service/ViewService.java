package com.social.service;

import com.social.dto.Dtos.PostView;
import com.social.dto.Dtos.UserView;
import com.social.model.Post;
import com.social.model.User;
import com.social.repository.CommentRepository;
import com.social.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Converts database entities to the JSON views returned by the API (never exposes passwords). */
@Service
public class ViewService {
    private final UserRepository users;
    private final CommentRepository comments;
    private final RealtimeHandler realtime;

    public ViewService(UserRepository users, CommentRepository comments, RealtimeHandler realtime) {
        this.users = users;
        this.comments = comments;
        this.realtime = realtime;
    }

    public UserView user(User u, String viewerId) {
        boolean followed = false;
        if (viewerId != null && !viewerId.equals(u.getId())) {
            followed = users.findById(viewerId).map(v -> v.getFollowing().contains(u.getId())).orElse(false);
        }
        return new UserView(u.getId(), u.getUsername(), u.getDisplayName(), u.getBio(),
                u.getAvatarUrl(), u.getBannerUrl(),
                users.countFollowers(u.getId()), u.getFollowing().size(), followed, u.getCreatedAt(),
                realtime.isOnline(u.getId()), u.getLastSeen());
    }

    /** Single post: looks up the author's profile picture. */
    public PostView post(Post p, String viewerId) {
        String avatar = users.findById(p.getAuthorId()).map(User::getAvatarUrl).orElse(null);
        return post(p, viewerId, avatar);
    }

    /** Many posts at once: loads all authors with one query. */
    public List<PostView> posts(List<Post> list, String viewerId) {
        Set<String> ids = list.stream().map(Post::getAuthorId).collect(Collectors.toSet());
        Map<String, String> avatars = new HashMap<>();
        users.findAllById(ids).forEach(u -> avatars.put(u.getId(), u.getAvatarUrl()));
        return list.stream().map(p -> post(p, viewerId, avatars.get(p.getAuthorId()))).toList();
    }

    private PostView post(Post p, String viewerId, String authorAvatarUrl) {
        return new PostView(p.getId(), p.getAuthorId(), p.getAuthorUsername(), authorAvatarUrl,
                p.getContent(), p.getImageUrl(),
                p.getCreatedAt(), p.getLikes().size(), p.getLikes().contains(viewerId),
                comments.countByPostId(p.getId()));
    }
}
