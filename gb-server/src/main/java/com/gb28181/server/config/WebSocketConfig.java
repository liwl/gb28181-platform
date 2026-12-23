package com.gb28181.server.config;

import com.gb28181.server.ws.AlarmWebSocketHandler;
import com.gb28181.server.ws.TvWallWebSocketHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketConfigurer {

    private final AlarmWebSocketHandler alarmWebSocketHandler;
    private final TvWallWebSocketHandler tvWallWebSocketHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(alarmWebSocketHandler, "/ws/alarm")
                .setAllowedOriginPatterns("*");
        registry.addHandler(tvWallWebSocketHandler, "/ws/tvwall")
                .setAllowedOriginPatterns("*");
    }
}
