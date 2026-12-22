package com.social.service;

import com.social.model.Notification;
import com.social.model.User;
import com.social.repository.NotificationRepository;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {
    private final NotificationRepository notifications;
    private final RealtimeHandler realtime;

    public NotificationService(NotificationRepository notifications, RealtimeHandler realtime) {
        this.notifications = notifications;
        this.realtime = realtime;
    }

    /** Stores a notification and pushes it live. Nothing is created for actions on your own content. */
    public void create(String recipientId, User actor, String type, String text, String refId) {
        if (recipientId.equals(actor.getId())) return;
        Notification n = null;
        if ("MESSAGE".equals(type)) {
            // one alert per sender: reuse the unread one instead of flooding the list
            n = notifications.findByUserIdAndActorIdAndTypeAndSeenFalse(recipientId, actor.getId(), type)
                    .stream().findFirst().orElse(null);
        }
        if (n == null) {
            n = new Notification();
            n.setUserId(recipientId);
            n.setActorId(actor.getId());
            n.setActorUsername(actor.getUsername());
            n.setType(type);
            n.setRefId(refId);
        }
        n.setText(text);
        n.setCreatedAt(java.time.Instant.now());
        n = notifications.save(n);
        realtime.push(recipientId, "notification", n);
    }
}
