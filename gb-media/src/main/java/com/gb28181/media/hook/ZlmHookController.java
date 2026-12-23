package com.gb28181.media.hook;

import com.gb28181.media.event.CloudRecordCreatedEvent;
import com.gb28181.media.event.StreamChangedEvent;
import com.gb28181.media.event.StreamNoneReaderEvent;
import com.gb28181.media.service.MediaNodeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * ZLMediaKit WebHook 回调入口。
 * ZLM 侧需在 config.ini 中配置 [hook] 指向本服务 /index/hook/*。
 */
@Slf4j
@RestController
@RequestMapping("/index/hook")
@RequiredArgsConstructor
public class ZlmHookController {

    private final ApplicationEventPublisher eventPublisher;
    private final MediaNodeService mediaNodeService;

    @PostMapping("/on_stream_changed")
    public Map<String, Object> onStreamChanged(@RequestBody Map<String, Object> body) {
        boolean regist = Boolean.TRUE.equals(body.get("regist"));
        String app = String.valueOf(body.getOrDefault("app", ""));
        String stream = String.valueOf(body.getOrDefault("stream", ""));
        String mediaServerId = String.valueOf(body.getOrDefault("mediaServerId", ""));
        log.info("ZLM Hook on_stream_changed: server={}, app={}, stream={}, regist={}",
                mediaServerId, app, stream, regist);
        eventPublisher.publishEvent(new StreamChangedEvent(this, mediaServerId, app, stream, regist));
        return Map.of("code", 0, "msg", "success");
    }

    @PostMapping("/on_stream_none_reader")
    public Map<String, Object> onStreamNoneReader(@RequestBody Map<String, Object> body) {
        String app = String.valueOf(body.getOrDefault("app", ""));
        String stream = String.valueOf(body.getOrDefault("stream", ""));
        String mediaServerId = String.valueOf(body.getOrDefault("mediaServerId", ""));
        log.info("ZLM Hook on_stream_none_reader: server={}, app={}, stream={}", mediaServerId, app, stream);
        eventPublisher.publishEvent(new StreamNoneReaderEvent(this, mediaServerId, app, stream));
        return Map.of("code", 0, "close", true);
    }

    @PostMapping("/on_rtp_server_timeout")
    public Map<String, Object> onRtpServerTimeout(@RequestBody Map<String, Object> body) {
        String stream = String.valueOf(body.getOrDefault("stream_id", ""));
        String mediaServerId = String.valueOf(body.getOrDefault("mediaServerId", ""));
        log.warn("ZLM Hook on_rtp_server_timeout: server={}, streamId={}", mediaServerId, stream);
        eventPublisher.publishEvent(new StreamNoneReaderEvent(this, mediaServerId, "rtp", stream));
        return Map.of("code", 0, "msg", "success");
    }

    @PostMapping("/on_play")
    public Map<String, Object> onPlay(@RequestBody Map<String, Object> body) {
        String app = String.valueOf(body.getOrDefault("app", ""));
        String stream = String.valueOf(body.getOrDefault("stream", ""));
        String params = String.valueOf(body.getOrDefault("params", ""));
        boolean allowed = mediaNodeService.verifyPlayToken(app, stream, params);
        if (!allowed) {
            log.warn("拒绝未授权拉流请求: app={}, stream={}, params={}", app, stream, params);
            return Map.of("code", 401, "msg", "play token invalid or expired");
        }
        return Map.of("code", 0, "msg", "success");
    }

    @PostMapping("/on_server_keepalive")
    public Map<String, Object> onServerKeepalive(@RequestBody Map<String, Object> body) {
        String mediaServerId = String.valueOf(body.getOrDefault("mediaServerId", ""));
        mediaNodeService.updateKeepalive(mediaServerId);
        return Map.of("code", 0, "msg", "success");
    }

    /**
     * ZLM 完成单个 MP4 云端录像切片后回调，自动写入云端录像索引表
     */
    @PostMapping("/on_record_mp4")
    public Map<String, Object> onRecordMp4(@RequestBody Map<String, Object> body) {
        String mediaServerId = String.valueOf(body.getOrDefault("mediaServerId", ""));
        String app = String.valueOf(body.getOrDefault("app", "rtp"));
        String stream = String.valueOf(body.getOrDefault("stream", ""));
        String fileName = String.valueOf(body.getOrDefault("file_name", ""));
        String filePath = String.valueOf(body.getOrDefault("file_path", ""));
        String urlPath = String.valueOf(body.getOrDefault("url", ""));
        long fileSize = toLong(body.get("file_size"), 0L);
        long startTime = toLong(body.get("start_time"), System.currentTimeMillis() / 1000);
        double duration = toDouble(body.get("time_len"), 0.0);

        log.info("ZLM Hook on_record_mp4: server={}, stream={}, file={}, size={}B, len={}s",
                mediaServerId, stream, fileName, fileSize, duration);
        eventPublisher.publishEvent(CloudRecordCreatedEvent.builder()
                .source(this)
                .mediaServerId(mediaServerId)
                .app(app)
                .streamId(stream)
                .fileName(fileName)
                .filePath(filePath)
                .urlPath(urlPath)
                .fileSize(fileSize)
                .startEpochSec(startTime)
                .durationSec(duration)
                .build());
        return Map.of("code", 0, "msg", "success");
    }

    private long toLong(Object val, long def) {
        if (val instanceof Number num) {
            return num.longValue();
        }
        try {
            return val != null ? Long.parseLong(String.valueOf(val)) : def;
        } catch (Exception e) {
            return def;
        }
    }

    private double toDouble(Object val, double def) {
        if (val instanceof Number num) {
            return num.doubleValue();
        }
        try {
            return val != null ? Double.parseDouble(String.valueOf(val)) : def;
        } catch (Exception e) {
            return def;
        }
    }
}
