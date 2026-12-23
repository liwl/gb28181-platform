package com.gb28181.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.domain.entity.GbMediaServer;
import com.gb28181.domain.mapper.GbMediaServerMapper;
import com.gb28181.media.config.MediaProperties;
import com.gb28181.media.model.PlayUrlResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 流媒体节点负载选择与多协议签名播放地址生成服务
 */
@Service
@RequiredArgsConstructor
public class MediaNodeService {

    private final GbMediaServerMapper mediaServerMapper;
    private final MediaProperties mediaProperties;

    /**
     * 选择流媒体节点：优先使用设备绑定节点，否则按在线权重择优
     */
    public GbMediaServer selectNode(String preferredServerId) {
        if (preferredServerId != null && !preferredServerId.isBlank()) {
            GbMediaServer bound = mediaServerMapper.selectOne(new LambdaQueryWrapper<GbMediaServer>()
                    .eq(GbMediaServer::getServerId, preferredServerId)
                    .eq(GbMediaServer::getOnlineStatus, 1));
            if (bound != null) {
                return bound;
            }
        }
        List<GbMediaServer> onlineNodes = mediaServerMapper.selectList(new LambdaQueryWrapper<GbMediaServer>()
                .eq(GbMediaServer::getOnlineStatus, 1)
                .orderByDesc(GbMediaServer::getWeight));
        if (onlineNodes.isEmpty()) {
            throw new BizException(503, "当前无可用在线流媒体节点 (ZLMediaKit)");
        }
        return onlineNodes.get(0);
    }

    public GbMediaServer findByServerId(String serverId) {
        return mediaServerMapper.selectOne(new LambdaQueryWrapper<GbMediaServer>()
                .eq(GbMediaServer::getServerId, serverId));
    }

    public void updateKeepalive(String serverId) {
        GbMediaServer server = findByServerId(serverId);
        if (server != null) {
            server.setOnlineStatus(1);
            server.setLastKeepaliveTime(LocalDateTime.now());
            server.setUpdateTime(LocalDateTime.now());
            mediaServerMapper.updateById(server);
        }
    }

    /**
     * 构造带国密 SM3 防盗链签名的多协议播放地址
     */
    public PlayUrlResult buildPlayUrls(GbMediaServer node, String app, String streamId, String ssrc) {
        long expire = Instant.now().getEpochSecond() + mediaProperties.getPlayTokenExpireSeconds();
        String sign = computePlaySign(app, streamId, expire);
        String query = "expire=" + expire + "&sign=" + sign;

        String host = node.getStreamIp();
        int httpPort = node.getHttpPort();
        int rtspPort = node.getRtspPort() != null ? node.getRtspPort() : 554;

        return PlayUrlResult.builder()
                .app(app)
                .streamId(streamId)
                .mediaServerId(node.getServerId())
                .ssrc(ssrc)
                .webrtcUrl(String.format("http://%s:%d/index/api/webrtc?app=%s&stream=%s&type=play&%s",
                        host, httpPort, app, streamId, query))
                .wsFlvUrl(String.format("ws://%s:%d/%s/%s.live.flv?%s",
                        host, httpPort, app, streamId, query))
                .httpFlvUrl(String.format("http://%s:%d/%s/%s.live.flv?%s",
                        host, httpPort, app, streamId, query))
                .hlsUrl(String.format("http://%s:%d/%s/%s/hls.m3u8?%s",
                        host, httpPort, app, streamId, query))
                .rtspUrl(String.format("rtsp://%s:%d/%s/%s?%s",
                        host, rtspPort, app, streamId, query))
                .build();
    }

    /**
     * 构造带 SM3 签名的 ZLM WebRTC 音频推流地址（用于前端麦克风语音广播/对讲）
     */
    public String buildWebRtcPushUrl(GbMediaServer node, String app, String streamId) {
        long expire = Instant.now().getEpochSecond() + mediaProperties.getPlayTokenExpireSeconds();
        String sign = computePlaySign(app, streamId, expire);
        String query = "expire=" + expire + "&sign=" + sign;
        return String.format("http://%s:%d/index/api/webrtc?app=%s&stream=%s&type=push&%s",
                node.getStreamIp(), node.getHttpPort(), app, streamId, query);
    }

    /**
     * 校验 ZLM on_play 回调中的 SM3 签名，防止拉流地址泄露盗刷
     */
    public boolean verifyPlayToken(String app, String streamId, String params) {
        if (!mediaProperties.isEnablePlayAuth()) {
            return true;
        }
        if (params == null || params.isBlank()) {
            return false;
        }
        String expireStr = null;
        String sign = null;
        for (String pair : params.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) {
                if ("expire".equals(kv[0])) {
                    expireStr = kv[1];
                } else if ("sign".equals(kv[0])) {
                    sign = kv[1];
                }
            }
        }
        if (expireStr == null || sign == null) {
            return false;
        }
        try {
            long expire = Long.parseLong(expireStr);
            if (Instant.now().getEpochSecond() > expire) {
                return false;
            }
            return computePlaySign(app, streamId, expire).equalsIgnoreCase(sign);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private String computePlaySign(String app, String streamId, long expire) {
        return DigestAuthHelper.sm3Hex(app + "/" + streamId + ":" + expire + ":" + mediaProperties.getPlayTokenSecret());
    }
}
