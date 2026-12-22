package com.social.web;

import com.social.dto.Dtos.CommentRequest;
import com.social.dto.Dtos.PostRequest;
import com.social.dto.Dtos.PostView;
import com.social.model.Comment;
import com.social.model.Post;
import com.social.model.User;
import com.social.repository.CommentRepository;
import com.social.repository.PostRepository;
import com.social.repository.UserRepository;
import com.social.service.ImageService;
import com.social.service.NotificationService;
import com.social.service.ViewService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/posts")
public class PostController {
    private final PostRepository posts;
    private final CommentRepository comments;
    private final UserRepository users;
    private final ViewService views;
    private final NotificationService notifications;
    private final ImageService images;

    public PostController(PostRepository posts, CommentRepository comments, UserRepository users,
                          ViewService views, NotificationService notifications, ImageService images) {
        this.posts = posts;
        this.comments = comments;
        this.users = users;
        this.views = views;
        this.notifications = notifications;
        this.images = images;
    }

    private User me(Authentication auth) {
        return users.findById(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));
    }

    private Post findPost(String id) {
        return posts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Post not found"));
    }

    @PostMapping
    public PostView create(@Valid @RequestBody PostRequest req, Authentication auth) {
        User u = me(auth);
        Post p = new Post();
        p.setAuthorId(u.getId());
        p.setAuthorUsername(u.getUsername());
        p.setContent(req.content().trim());
        p.setImageUrl(req.imageUrl() == null || req.imageUrl().isBlank() ? null : req.imageUrl().trim());
        return views.post(posts.save(p), u.getId());
    }

    /** Creates a post with a photo picked on the user's device (multipart/form-data). Text is optional. */
    @PostMapping(value = "/with-image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PostView createWithImage(@RequestParam(value = "content", required = false, defaultValue = "") String content,
                                    @RequestParam(value = "image", required = false) MultipartFile image,
                                    Authentication auth) {
        User u = me(auth);
        String text = content.trim();
        boolean hasImage = image != null && !image.isEmpty();
        if (text.isEmpty() && !hasImage) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Write something or choose an image");
        }
        if (text.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Post text is too long (max 1000 characters)");
        }
        Post p = new Post();
        p.setAuthorId(u.getId());
        p.setAuthorUsername(u.getUsername());
        p.setContent(text);
        if (hasImage) {
            ImageService.Uploaded up = images.upload(image);
            p.setImageUrl(up.url());
            p.setImageFileId(up.fileId());
        }
        return views.post(posts.save(p), u.getId());
    }

    /** Home feed: posts from the people you follow, plus your own, newest first. */
    @GetMapping("/feed")
    public List<PostView> feed(Authentication auth) {
        User u = me(auth);
        Set<String> authorIds = new HashSet<>(u.getFollowing()); // copy, so the user is not modified
        authorIds.add(u.getId());
        return views.posts(posts.findByAuthorIdInOrderByCreatedAtDesc(authorIds, PageRequest.of(0, 100)), u.getId());
    }

    /** Explore: posts from everyone, to discover people to follow. */
    @GetMapping("/explore")
    public List<PostView> explore(Authentication auth) {
        User u = me(auth);
        return views.posts(posts.findAll(PageRequest.of(0, 100, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent(), u.getId());
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable String id, Authentication auth) {
        Post p = findPost(id);
        if (!p.getAuthorId().equals(auth.getName())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only delete your own posts");
        }
        comments.deleteByPostId(id);
        posts.delete(p);
        images.delete(p.getImageFileId());
    }

    /** Toggles the like of the current user. */
    @PostMapping("/{id}/like")
    public PostView like(@PathVariable String id, Authentication auth) {
        User u = me(auth);
        Post p = findPost(id);
        if (p.getLikes().remove(u.getId())) {
            posts.save(p);
        } else {
            p.getLikes().add(u.getId());
            posts.save(p);
            notifications.create(p.getAuthorId(), u, "LIKE", "liked your post", p.getId());
        }
        return views.post(p, u.getId());
    }

    @GetMapping("/{id}/comments")
    public List<Comment> listComments(@PathVariable String id) {
        findPost(id);
        return comments.findByPostIdOrderByCreatedAtAsc(id);
    }

    @PostMapping("/{id}/comments")
    public Comment addComment(@PathVariable String id, @Valid @RequestBody CommentRequest req, Authentication auth) {
        User u = me(auth);
        Post p = findPost(id);
        Comment c = new Comment();
        c.setPostId(id);
        c.setAuthorId(u.getId());
        c.setAuthorUsername(u.getUsername());
        c.setText(req.text().trim());
        c = comments.save(c);
        notifications.create(p.getAuthorId(), u, "COMMENT", "commented on your post", p.getId());
        return c;
    }
}
