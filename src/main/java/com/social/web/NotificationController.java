package com.social.web;

import com.social.model.Notification;
import com.social.repository.NotificationRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationRepository notifications;

    public NotificationController(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public List<Notification> list(Authentication auth) {
        return notifications.findByUserIdOrderByCreatedAtDesc(auth.getName(), PageRequest.of(0, 50));
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount(Authentication auth) {
        return Map.of("count", notifications.countByUserIdAndSeenFalse(auth.getName()));
    }

    @PostMapping("/read-chat/{actorId}")
    public Map<String, Long> markChatRead(@PathVariable String actorId, Authentication auth) {
        List<Notification> list = notifications
                .findByUserIdAndActorIdAndTypeAndSeenFalse(auth.getName(), actorId, "MESSAGE");
        list.forEach(n -> n.setSeen(true));
        notifications.saveAll(list);
        return Map.of("count", notifications.countByUserIdAndSeenFalse(auth.getName()));
    }

    @PostMapping("/read")
    public Map<String, Long> markAllRead(Authentication auth) {
        List<Notification> unseen = notifications.findByUserIdAndSeenFalse(auth.getName());
        unseen.forEach(n -> n.setSeen(true));
        notifications.saveAll(unseen);
        return Map.of("count", 0L);
    }
}
