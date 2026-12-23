package com.gb28181.server.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 电视墙双屏协同 WebSocket 中心 (/ws/tvwall?wallCode=xxx&role=screen|console)：
 * 支持操作端实时驱动大屏展示端执行上墙、清屏、分屏切换、场景预案切换与告警弹屏。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TvWallWebSocketHandler extends TextWebSocketHandler {

    private final ObjectMapper objectMapper;

    /** key = wallCode, value = 该电视墙下所有在线连接（大屏端 + 控制台） */
    private final ConcurrentHashMap<String, Set<WebSocketSession>> wallRooms = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String wallCode = extractQueryParam(session.getUri(), "wallCode");
        if (wallCode == null || wallCode.isBlank()) {
            wallCode = "DEFAULT";
        }
        String role = extractQueryParam(session.getUri(), "role");
        session.getAttributes().put("wallCode", wallCode);
        session.getAttributes().put("role", role != null ? role : "screen");
        wallRooms.computeIfAbsent(wallCode, k -> new CopyOnWriteArraySet<>()).add(session);
        log.info("电视墙 WebSocket 上线: wallCode={}, role={}, sessionId={}, onlineCount={}",
                wallCode, role, session.getId(), countOnlineScreens(wallCode));
        broadcastRoomPresence(wallCode);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String wallCode = String.valueOf(session.getAttributes().getOrDefault("wallCode", "DEFAULT"));
        Set<WebSocketSession> set = wallRooms.get(wallCode);
        if (set != null) {
            set.remove(session);
            if (set.isEmpty()) {
                wallRooms.remove(wallCode);
            }
        }
        broadcastRoomPresence(wallCode);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // 兼容心跳 ping 消息
        if ("ping".equalsIgnoreCase(message.getPayload())) {
            try {
                session.sendMessage(new TextMessage("{\"type\":\"PONG\"}"));
            } catch (Exception ignored) {
                // ignore
            }
        }
    }

    public int countOnlineScreens(String wallCode) {
        Set<WebSocketSession> set = wallRooms.get(wallCode);
        if (set == null) {
            return 0;
        }
        int count = 0;
        for (WebSocketSession s : set) {
            if (s.isOpen() && "screen".equalsIgnoreCase(String.valueOf(s.getAttributes().get("role")))) {
                count++;
            }
        }
        return count;
    }

    public void broadcastToWall(String wallCode, String type, Object data) {
        Set<WebSocketSession> set = wallRooms.get(wallCode);
        if (set == null || set.isEmpty()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                    "type", type,
                    "wallCode", wallCode,
                    "timestamp", System.currentTimeMillis(),
                    "data", data != null ? data : Map.of()
            ));
            TextMessage msg = new TextMessage(json);
            for (WebSocketSession s : set) {
                if (s.isOpen()) {
                    synchronized (s) {
                        s.sendMessage(msg);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("电视墙 WS 广播失败: wallCode={}, type={}, err={}", wallCode, type, e.getMessage());
        }
    }

    private void broadcastRoomPresence(String wallCode) {
        broadcastToWall(wallCode, "PRESENCE", Map.of("onlineScreens", countOnlineScreens(wallCode)));
    }

    private String extractQueryParam(URI uri, String key) {
        if (uri == null) {
            return null;
        }
        return UriComponentsBuilder.fromUri(uri).build().getQueryParams().getFirst(key);
    }
}
