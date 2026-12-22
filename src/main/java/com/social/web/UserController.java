package com.social.web;

import com.social.dto.Dtos.PostView;
import com.social.dto.Dtos.ProfileRequest;
import com.social.dto.Dtos.UserView;
import com.social.model.User;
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

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserRepository users;
    private final PostRepository posts;
    private final ViewService views;
    private final NotificationService notifications;
    private final ImageService images;

    public UserController(UserRepository users, PostRepository posts, ViewService views,
                          NotificationService notifications, ImageService images) {
        this.images = images;
        this.users = users;
        this.posts = posts;
        this.views = views;
        this.notifications = notifications;
    }

    private User find(String id) {
        return users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    @GetMapping("/me")
    public UserView me(Authentication auth) {
        return views.user(find(auth.getName()), auth.getName());
    }

    @PutMapping("/me")
    public UserView updateMe(@Valid @RequestBody ProfileRequest req, Authentication auth) {
        User u = find(auth.getName());
        if (req.displayName() != null && !req.displayName().isBlank()) u.setDisplayName(req.displayName().trim());
        if (req.bio() != null) u.setBio(req.bio().trim());
        return views.user(users.save(u), auth.getName());
    }

    /** Uploads a new profile picture (multipart field "image"). */
    @PostMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserView setAvatar(@RequestParam("image") MultipartFile image, Authentication auth) {
        User u = find(auth.getName());
        ImageService.Uploaded up = images.upload(image);
        String oldFileId = u.getAvatarFileId();
        u.setAvatarUrl(up.url());
        u.setAvatarFileId(up.fileId());
        users.save(u);
        images.delete(oldFileId);
        return views.user(u, auth.getName());
    }

    @DeleteMapping("/me/avatar")
    public UserView removeAvatar(Authentication auth) {
        User u = find(auth.getName());
        String oldFileId = u.getAvatarFileId();
        u.setAvatarUrl(null);
        u.setAvatarFileId(null);
        users.save(u);
        images.delete(oldFileId);
        return views.user(u, auth.getName());
    }

    /** Uploads a new profile banner (multipart field "image"). */
    @PostMapping(value = "/me/banner", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserView setBanner(@RequestParam("image") MultipartFile image, Authentication auth) {
        User u = find(auth.getName());
        ImageService.Uploaded up = images.upload(image);
        String oldFileId = u.getBannerFileId();
        u.setBannerUrl(up.url());
        u.setBannerFileId(up.fileId());
        users.save(u);
        images.delete(oldFileId);
        return views.user(u, auth.getName());
    }

    @DeleteMapping("/me/banner")
    public UserView removeBanner(Authentication auth) {
        User u = find(auth.getName());
        String oldFileId = u.getBannerFileId();
        u.setBannerUrl(null);
        u.setBannerFileId(null);
        users.save(u);
        images.delete(oldFileId);
        return views.user(u, auth.getName());
    }

    /** All registered users (newest first, up to 200), used by the People tab. */
    @GetMapping
    public List<UserView> all(Authentication auth) {
        return users.findAll(PageRequest.of(0, 200, Sort.by(Sort.Direction.DESC, "createdAt")))
                .stream()
                .filter(u -> !u.getId().equals(auth.getName()))
                .map(u -> views.user(u, auth.getName()))
                .toList();
    }

    @GetMapping("/search")
    public List<UserView> search(@RequestParam String q, Authentication auth) {
        String term = q.trim();
        if (term.isEmpty()) return List.of();
        return users.findTop20ByUsernameContainingIgnoreCaseOrDisplayNameContainingIgnoreCase(term, term)
                .stream().map(u -> views.user(u, auth.getName())).toList();
    }

    @GetMapping("/{id}")
    public UserView get(@PathVariable String id, Authentication auth) {
        return views.user(find(id), auth.getName());
    }

    /** People who follow this user. */
    @GetMapping("/{id}/followers")
    public List<UserView> followers(@PathVariable String id, Authentication auth) {
        find(id);
        return users.findByFollowingContaining(id).stream().map(u -> views.user(u, auth.getName())).toList();
    }

    /** People this user follows. */
    @GetMapping("/{id}/following")
    public List<UserView> following(@PathVariable String id, Authentication auth) {
        List<UserView> list = new ArrayList<>();
        users.findAllById(find(id).getFollowing()).forEach(u -> list.add(views.user(u, auth.getName())));
        return list;
    }

    @GetMapping("/{id}/posts")
    public List<PostView> userPosts(@PathVariable String id, Authentication auth) {
        find(id);
        return views.posts(posts.findByAuthorIdOrderByCreatedAtDesc(id), auth.getName());
    }

    @PostMapping("/{id}/follow")
    public UserView follow(@PathVariable String id, Authentication auth) {
        String meId = auth.getName();
        if (meId.equals(id)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot follow yourself");
        User target = find(id);
        User me = find(meId);
        if (me.getFollowing().add(id)) {
            users.save(me);
            notifications.create(id, me, "FOLLOW", "started following you", meId);
        }
        return views.user(target, meId);
    }

    @DeleteMapping("/{id}/follow")
    public UserView unfollow(@PathVariable String id, Authentication auth) {
        String meId = auth.getName();
        User target = find(id);
        User me = find(meId);
        if (me.getFollowing().remove(id)) users.save(me);
        return views.user(target, meId);
    }
}
