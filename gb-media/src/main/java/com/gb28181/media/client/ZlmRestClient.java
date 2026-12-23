package com.gb28181.media.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.gb28181.common.enums.StreamMode;
import com.gb28181.common.exception.BizException;
import com.gb28181.domain.entity.GbMediaServer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ZLMediaKit RESTful API 客户端（基于 Spring 6 RestClient）。
 * 统一使用 URL Query 参数调用 ZLM /index/api/*，避免不同 ZLM 版本对 POST Form Content-Type 解析差异导致 secret 丢失。
 */
@Slf4j
@Component
public class ZlmRestClient {

    private final RestClient restClient;

    public ZlmRestClient() {
        this.restClient = RestClient.builder().build();
    }

    /**
     * 创建 GB28181 RTP 收流服务（支持动态分配端口或固定单端口复用）
     *
     * @return ZLM 实际监听的 RTP 端口
     */
    public int openRtpServer(GbMediaServer node, String streamId, StreamMode streamMode, String ssrc) {
        if (node.getRtpMultiPort() != null && node.getRtpMultiPort() == 0) {
            return node.getRtpSinglePort();
        }
        int tcpMode = switch (streamMode) {
            case UDP -> 0;
            case TCP_PASSIVE -> 1;
            case TCP_ACTIVE -> 2;
        };
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("port", 0);
        params.put("tcp_mode", tcpMode);
        params.put("stream_id", streamId);
        params.put("only_audio", 0);

        JsonNode resp = getJson(node, "/index/api/openRtpServer", params);
        int code = resp.path("code").asInt(-1);
        if (code != 0) {
            String msg = resp.path("msg").asText();
            log.error("ZLM openRtpServer 失败: node={} ({}:{}), code={}, msg={}, 请确认节点 apiSecret 与 ZLM config.ini [api].secret 一致",
                    node.getServerId(), node.getApiIp(), node.getHttpPort(), code, msg);
            throw new BizException(502, "ZLM openRtpServer 失败: " + msg);
        }
        int port = resp.path("port").asInt(-1);
        log.info("ZLM 节点 [{}] 分配 RTP 收流端口成功: streamId={}, port={}, mode={}",
                node.getServerId(), streamId, port, streamMode);
        return port;
    }

    /**
     * 关闭 GB28181 RTP 收流服务，释放端口
     */
    public void closeRtpServer(GbMediaServer node, String streamId) {
        if (node == null || (node.getRtpMultiPort() != null && node.getRtpMultiPort() == 0)) {
            return;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("stream_id", streamId);
        try {
            JsonNode resp = getJson(node, "/index/api/closeRtpServer", params);
            log.info("ZLM 节点 [{}] 关闭 RTP 服务: streamId={}, resp={}", node.getServerId(), streamId, resp);
        } catch (Exception e) {
            log.warn("ZLM closeRtpServer 异常: serverId={}, streamId={}, err={}",
                    node.getServerId(), streamId, e.getMessage());
        }
    }

    /**
     * 查询流是否已在 ZLM 在线
     */
    public boolean isStreamOnline(GbMediaServer node, String app, String streamId) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("app", app);
        params.put("stream", streamId);
        try {
            JsonNode resp = getJson(node, "/index/api/getMediaList", params);
            return resp.path("code").asInt(-1) == 0 && resp.path("data").isArray() && !resp.path("data").isEmpty();
        } catch (Exception e) {
            log.warn("查询 ZLM 流状态失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 添加拉流代理（用于海康/大华 SDK 及第三方 RTSP 摄像头接入并统一由 ZLM 分发）
     *
     * @return ZLM 代理唯一 key（用于 delStreamProxy 关闭）
     */
    public String addStreamProxy(GbMediaServer node, String app, String streamId, String sourceUrl) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("vhost", "__defaultVhost__");
        params.put("app", app);
        params.put("stream", streamId);
        params.put("url", sourceUrl);
        params.put("rtp_type", 0); // 0=TCP 拉流，防丢包花屏
        params.put("enable_hls", 1);
        params.put("enable_rtsp", 1);
        params.put("enable_rtmp", 1);
        params.put("enable_fmp4", 1);
        params.put("enable_audio", 1);
        params.put("add_mute_audio", 1);
        params.put("auto_close", 1); // 无人观看自动断流

        JsonNode resp = getJson(node, "/index/api/addStreamProxy", params);
        int code = resp.path("code").asInt(-1);
        if (code != 0) {
            throw new BizException(502, "ZLM addStreamProxy 拉流代理失败: " + resp.path("msg").asText());
        }
        String key = resp.path("data").path("key").asText();
        log.info("ZLM 节点 [{}] 创建拉流代理成功: app={}, stream={}, key={}",
                node.getServerId(), app, streamId, key);
        return key;
    }

    /**
     * 关闭拉流代理
     */
    public void delStreamProxy(GbMediaServer node, String proxyKey) {
        if (node == null || proxyKey == null || proxyKey.isBlank()) {
            return;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("key", proxyKey);
        try {
            JsonNode resp = getJson(node, "/index/api/delStreamProxy", params);
            log.info("ZLM 节点 [{}] 关闭拉流代理: key={}, resp={}", node.getServerId(), proxyKey, resp);
        } catch (Exception e) {
            log.warn("ZLM delStreamProxy 异常: key={}, err={}", proxyKey, e.getMessage());
        }
    }

    /**
     * 向上级国标平台转发推流 (GB/T 28181 级联 RTP/PS 推送)
     *
     * @return ZLM 本地发流端口
     */
    public int startSendRtp(GbMediaServer node,
                            String app,
                            String streamId,
                            String ssrc,
                            String dstUrl,
                            int dstPort,
                            boolean isUdp) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("vhost", "__defaultVhost__");
        params.put("app", app);
        params.put("stream", streamId);
        params.put("ssrc", ssrc);
        params.put("dst_url", dstUrl);
        params.put("dst_port", dstPort);
        params.put("is_udp", isUdp ? 1 : 0);

        JsonNode resp = getJson(node, "/index/api/startSendRtp", params);
        int code = resp.path("code").asInt(-1);
        if (code != 0) {
            throw new BizException(502, "ZLM startSendRtp 向上级推流失败: " + resp.path("msg").asText());
        }
        int localPort = resp.path("local_port").asInt(0);
        log.info("ZLM 节点 [{}] 已开启向上级平台推流: streamId={}, dst={}:{}, ssrc={}, localPort={}",
                node.getServerId(), streamId, dstUrl, dstPort, ssrc, localPort);
        return localPort;
    }

    /**
     * 推送纯音频 RTP 流回设备（GB/T 28181 语音广播 / 双向对讲，默认 G.711A PT=8）
     */
    public int startSendAudioRtp(GbMediaServer node,
                                 String app,
                                 String streamId,
                                 String ssrc,
                                 String dstUrl,
                                 int dstPort,
                                 boolean isUdp,
                                 int payloadType) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("vhost", "__defaultVhost__");
        params.put("app", app);
        params.put("stream", streamId);
        params.put("ssrc", ssrc);
        params.put("dst_url", dstUrl);
        params.put("dst_port", dstPort);
        params.put("is_udp", isUdp ? 1 : 0);
        params.put("only_audio", 1);
        params.put("pt", payloadType > 0 ? payloadType : 8);
        params.put("use_ps", payloadType == 96 ? 1 : 0);

        JsonNode resp = getJson(node, "/index/api/startSendRtp", params);
        int code = resp.path("code").asInt(-1);
        if (code != 0) {
            throw new BizException(502, "ZLM startSendRtp 语音广播推流失败: " + resp.path("msg").asText());
        }
        int localPort = resp.path("local_port").asInt(0);
        log.info("ZLM 节点 [{}] 已开启语音广播音频推送: streamId={}, dst={}:{}, pt={}, localPort={}",
                node.getServerId(), streamId, dstUrl, dstPort, payloadType, localPort);
        return localPort;
    }

    /**
     * 停止向上级国标平台转发推流
     */
    public void stopSendRtp(GbMediaServer node, String app, String streamId, String ssrc) {
        if (node == null) {
            return;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("vhost", "__defaultVhost__");
        params.put("app", app);
        params.put("stream", streamId);
        if (ssrc != null && !ssrc.isBlank()) {
            params.put("ssrc", ssrc);
        }
        try {
            JsonNode resp = getJson(node, "/index/api/stopSendRtp", params);
            log.info("ZLM 节点 [{}] 停止向上级推流: streamId={}, ssrc={}, resp={}",
                    node.getServerId(), streamId, ssrc, resp);
        } catch (Exception e) {
            log.warn("ZLM stopSendRtp 异常: streamId={}, err={}", streamId, e.getMessage());
        }
    }

    /**
     * 开启 ZLM 云端 MP4 录制 (type=1 为 MP4 切片)
     */
    public boolean startRecord(GbMediaServer node, String app, String streamId, int maxSecond) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("type", 1);
        params.put("vhost", "__defaultVhost__");
        params.put("app", app);
        params.put("stream", streamId);
        params.put("max_second", Math.max(30, maxSecond));
        JsonNode resp = getJson(node, "/index/api/startRecord", params);
        boolean ok = resp.path("code").asInt(-1) == 0 && resp.path("result").asBoolean(true);
        log.info("ZLM 节点 [{}] 开启云端 MP4 录制: app={}, stream={}, ok={}",
                node.getServerId(), app, streamId, ok);
        return ok;
    }

    /**
     * 停止 ZLM 云端 MP4 录制
     */
    public boolean stopRecord(GbMediaServer node, String app, String streamId) {
        if (node == null) {
            return false;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secret", node.getApiSecret());
        params.put("type", 1);
        params.put("vhost", "__defaultVhost__");
        params.put("app", app);
        params.put("stream", streamId);
        try {
            JsonNode resp = getJson(node, "/index/api/stopRecord", params);
            return resp.path("code").asInt(-1) == 0;
        } catch (Exception e) {
            log.warn("ZLM stopRecord 异常: stream={}, err={}", streamId, e.getMessage());
            return false;
        }
    }

    /**
     * 调用 ZLM 截图接口（用于 GB2016 设备抓拍降级方案）
     */
    public byte[] getSnap(GbMediaServer node, String streamUrl, int timeoutSec, int expireSec) {
        URI uri = UriComponentsBuilder
                .fromHttpUrl(String.format("http://%s:%d/index/api/getSnap", node.getApiIp(), node.getHttpPort()))
                .queryParam("secret", node.getApiSecret())
                .queryParam("url", streamUrl)
                .queryParam("timeout_sec", timeoutSec)
                .queryParam("expire_sec", expireSec)
                .build()
                .encode()
                .toUri();
        return restClient.get()
                .uri(uri)
                .retrieve()
                .body(byte[].class);
    }

    private JsonNode getJson(GbMediaServer node, String path, Map<String, Object> params) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromHttpUrl(String.format("http://%s:%d%s", node.getApiIp(), node.getHttpPort(), path));
        params.forEach((k, v) -> {
            if (v != null) {
                builder.queryParam(k, v);
            }
        });
        URI uri = builder.build().encode().toUri();
        JsonNode body = restClient.get()
                .uri(uri)
                .retrieve()
                .body(JsonNode.class);
        if (body == null) {
            throw new BizException(502, "ZLM 返回空响应: " + path);
        }
        return body;
    }
}
