package com.social.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.social.model.User;
import com.social.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket endpoint (/ws?token=JWT). Keeps track of connected users and pushes
 * real-time events (new chat messages, notifications) to them.
 */
@Component
public class RealtimeHandler extends TextWebSocketHandler {
    private static final Logger log = LoggerFactory.getLogger(RealtimeHandler.class);

    private final Map<String, Set<WebSocketSession>> sessions = new ConcurrentHashMap<>();
    private final JwtService jwtService;
    private final ObjectMapper mapper;
    private final MongoTemplate mongo;

    public RealtimeHandler(JwtService jwtService, ObjectMapper mapper, MongoTemplate mongo) {
        this.jwtService = jwtService;
        this.mapper = mapper;
        this.mongo = mongo;
    }

    /** True while the user has at least one open connection (any tab or device). */
    public boolean isOnline(String userId) {
        Set<WebSocketSession> set = sessions.get(userId);
        return set != null && !set.isEmpty();
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String token = session.getUri() == null ? null
                : UriComponentsBuilder.fromUri(session.getUri()).build().getQueryParams().getFirst("token");
        String userId = token == null ? null : jwtService.validate(token);
        if (userId == null) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        session.getAttributes().put("uid", userId);
        boolean wasOffline = !isOnline(userId);
        sessions.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).add(session);
        if (wasOffline) {
            pushAll("presence", Map.of("userId", userId, "online", true));
        }
    }

    /** The only thing the browser sends: {"type":"typing","to":userId,"typing":true|false}. */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Object uid = session.getAttributes().get("uid");
        if (uid == null || message.getPayloadLength() > 500) return;
        try {
            JsonNode in = mapper.readTree(message.getPayload());
            String to = in.path("to").asText("");
            if ("typing".equals(in.path("type").asText()) && !to.isEmpty()) {
                // the sender id comes from the login token, never from the browser
                push(to, "typing", Map.of("from", uid.toString(), "typing", in.path("typing").asBoolean()));
            }
        } catch (Exception e) {
            log.debug("Ignored a malformed socket message: {}", e.getMessage());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Object uid = session.getAttributes().get("uid");
        if (uid != null) {
            Set<WebSocketSession> set = sessions.get(uid.toString());
            if (set != null) {
                set.remove(session);
                if (set.isEmpty()) {
                    sessions.remove(uid.toString());
                    // last connection closed: the user is now offline
                    Instant now = Instant.now();
                    try {
                        mongo.updateFirst(Query.query(Criteria.where("_id").is(uid.toString())),
                                new Update().set("lastSeen", now), User.class);
                    } catch (Exception e) {
                        log.debug("Could not save last-seen time: {}", e.getMessage());
                    }
                    pushAll("presence", Map.of("userId", uid.toString(), "online", false, "lastSeen", now.toString()));
                }
            }
        }
    }

    /** Closes every connection of a user, for example after the account is deleted. */
    public void disconnect(String userId) {
        Set<WebSocketSession> set = sessions.get(userId);
        if (set == null) return;
        for (WebSocketSession s : Set.copyOf(set)) {
            try {
                s.close(CloseStatus.NORMAL);
            } catch (Exception e) {
                log.debug("Could not close a session of user {}: {}", userId, e.getMessage());
            }
        }
    }

    /** Sends an event to every connected user (used for online / offline changes). */
    public void pushAll(String type, Object data) {
        for (String userId : sessions.keySet()) push(userId, type, data);
    }

    /** Sends {"type": type, "data": data} to every open connection of the user. */
    public void push(String userId, String type, Object data) {
        Set<WebSocketSession> set = sessions.get(userId);
        if (set == null) return;
        try {
            TextMessage msg = new TextMessage(mapper.writeValueAsString(Map.of("type", type, "data", data)));
            for (WebSocketSession s : set) {
                if (!s.isOpen()) continue;
                try {
                    synchronized (s) {
                        s.sendMessage(msg);
                    }
                } catch (Exception e) {
                    log.debug("Could not push to a session of user {}: {}", userId, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("Could not serialise realtime event: {}", e.getMessage());
        }
    }
}
