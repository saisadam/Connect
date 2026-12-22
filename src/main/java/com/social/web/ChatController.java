package com.social.web;

import com.social.dto.Dtos.ConversationView;
import com.social.dto.Dtos.MessageRequest;
import com.social.model.Message;
import com.social.model.User;
import com.social.repository.MessageRepository;
import com.social.repository.UserRepository;
import com.social.service.NotificationService;
import com.social.service.RealtimeHandler;
import com.social.service.ViewService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
    private final MessageRepository messages;
    private final UserRepository users;
    private final ViewService views;
    private final RealtimeHandler realtime;
    private final NotificationService notifications;
    private final MongoTemplate mongo;

    public ChatController(MessageRepository messages, UserRepository users, ViewService views,
                          RealtimeHandler realtime, NotificationService notifications,
                          MongoTemplate mongo) {
        this.mongo = mongo;
        this.messages = messages;
        this.users = users;
        this.views = views;
        this.realtime = realtime;
        this.notifications = notifications;
    }

    /** One entry per person you have chatted with, most recent first. */
    @GetMapping("/conversations")
    public List<ConversationView> conversations(Authentication auth) {
        String me = auth.getName();
        List<Message> all = messages.findAllFor(me, Sort.by(Sort.Direction.DESC, "createdAt"));
        Map<String, Message> lastByPartner = new LinkedHashMap<>();
        for (Message m : all) {
            String other = m.getSenderId().equals(me) ? m.getRecipientId() : m.getSenderId();
            lastByPartner.putIfAbsent(other, m);
        }
        return lastByPartner.entrySet().stream()
                .map(e -> users.findById(e.getKey()).map(u ->
                        new ConversationView(views.user(u, me), e.getValue().getText(), e.getValue().getCreatedAt())))
                .flatMap(Optional::stream)
                .toList();
    }

    @GetMapping("/{userId}")
    public List<Message> thread(@PathVariable String userId, Authentication auth) {
        return messages.findConversation(auth.getName(), userId, Sort.by(Sort.Direction.ASC, "createdAt"));
    }

    /** Marks everything this person sent you as seen and tells them live. */
    @PostMapping("/{userId}/read")
    public Map<String, Object> markRead(@PathVariable String userId, Authentication auth) {
        String me = auth.getName();
        Instant now = Instant.now();
        long updated = mongo.updateMulti(
                Query.query(Criteria.where("senderId").is(userId).and("recipientId").is(me).and("readAt").is(null)),
                new Update().set("readAt", now), Message.class).getModifiedCount();
        if (updated > 0) realtime.push(userId, "seen", Map.of("byUserId", me, "at", now.toString()));
        return Map.of("updated", updated);
    }

    @PostMapping("/{userId}")
    public Message send(@PathVariable String userId, @Valid @RequestBody MessageRequest req, Authentication auth) {
        String meId = auth.getName();
        if (meId.equals(userId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot message yourself");
        }
        users.findById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        User me = users.findById(meId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));

        Message m = new Message();
        m.setSenderId(meId);
        m.setRecipientId(userId);
        m.setText(req.text().trim());
        m = messages.save(m);

        // alert for the recipient (shown in the Alerts tab and as a browser notification)
        String preview = m.getText().length() > 60 ? m.getText().substring(0, 60) + "…" : m.getText();
        notifications.create(userId, me, "MESSAGE", "sent you a message: " + preview, meId);

        // deliver instantly if the recipient is online
        realtime.push(userId, "message", Map.of("message", m, "fromUsername", me.getUsername()));
        return m;
    }
}
