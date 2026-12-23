package com.gb28181.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gb28181.common.enums.StreamMode;
import com.gb28181.common.exception.BizException;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.entity.GbMediaServer;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.domain.model.GbStreamSession;
import com.gb28181.media.client.ZlmRestClient;
import com.gb28181.media.config.MediaProperties;
import com.gb28181.media.event.StreamChangedEvent;
import com.gb28181.media.event.StreamNoneReaderEvent;
import com.gb28181.media.model.PlayUrlResult;
import com.gb28181.media.service.MediaNodeService;
import com.gb28181.media.service.SsrcPoolManager;
import com.gb28181.sip.config.SipProperties;
import com.gb28181.sip.service.SipCommandSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 实时预览、历史回放与流生命周期核心编排服务：
 * <ul>
 *     <li>多端并发拉流复用（防止重复 INVITE）</li>
 *     <li>异步等待 ZLM on_stream_changed 就绪唤醒</li>
 *     <li>无人观看自动触发 SIP BYE 断流并回收 RTP 端口与 SSRC</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StreamPlayService {

    private static final String REDIS_SESSION_PREFIX = "gb:stream:session:";

    private final GbDeviceMapper deviceMapper;
    private final MediaNodeService mediaNodeService;
    private final ZlmRestClient zlmRestClient;
    private final SsrcPoolManager ssrcPoolManager;
    private final SipCommandSender sipCommandSender;
    private final SipProperties sipProperties;
    private final MediaProperties mediaProperties;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final SdkDeviceService sdkDeviceService;
    private final LicenseService licenseService;
    private final TenantQuotaService tenantQuotaService;

    private final ConcurrentHashMap<String, List<CompletableFuture<PlayUrlResult>>> pendingWaiters = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> streamLocks = new ConcurrentHashMap<>();

    /**
     * 发起实时预览（自动兼容国标 SIP 设备与多厂商 SDK 虚拟国标通道，支持复用已有在线流）
     */
    public CompletableFuture<PlayUrlResult> startLivePlay(String deviceId, String channelId, Integer streamNumber) {
        // 若目标属于 SDK 接入映射的虚拟国标设备，直接走 ZLM 拉流代理（实现 SDK 转国标统一播放与级联转发）
        PlayUrlResult sdkPlay = sdkDeviceService.tryStartPlayByVirtualGbId(deviceId, channelId, streamNumber);
        if (sdkPlay != null) {
            return CompletableFuture.completedFuture(sdkPlay);
        }

        GbDevice device = requireOnlineDevice(deviceId);
        String streamId = buildLiveStreamId(deviceId, channelId, streamNumber);
        Object lock = streamLocks.computeIfAbsent(streamId, k -> new Object());

        synchronized (lock) {
            // 1. 若流已在播且 ZLM 在线，直接复用返回签名地址
            GbStreamSession existing = loadSession(streamId);
            if (existing != null) {
                GbMediaServer node = mediaNodeService.findByServerId(existing.getMediaServerId());
                if (node != null && zlmRestClient.isStreamOnline(node, existing.getApp(), streamId)) {
                    log.info("复用已有活跃实时流: streamId={}", streamId);
                    PlayUrlResult urls = mediaNodeService.buildPlayUrls(node, existing.getApp(), streamId, existing.getSsrc());
                    return CompletableFuture.completedFuture(urls);
                }
            }

            // 2. 已有并发请求正在等待该流就绪，挂载到同一等待队列
            CompletableFuture<PlayUrlResult> future = new CompletableFuture<>();
            List<CompletableFuture<PlayUrlResult>> waiters = pendingWaiters.computeIfAbsent(
                    streamId, k -> new CopyOnWriteArrayList<>());
            boolean isFirstInitiator = waiters.isEmpty();
            waiters.add(future);
            if (!isFirstInitiator) {
                return future;
            }

            // 3. 商业 License 并发流上限与租户配额强制校验
            int activeCount = listActiveStreams().size();
            licenseService.assertStreamQuota(activeCount);
            tenantQuotaService.assertStreamQuota(activeCount);

            // 4. 首次触发点播：选节点 -> 分配 SSRC -> ZLM 开收流端口 -> 下发 SIP INVITE
            try {
                GbMediaServer node = mediaNodeService.selectNode(device.getMediaServerId());
                // GB/T 28181-2011 强制走 UDP 收流，确保与 SDP 传输协议严格一致
                StreamMode streamMode = "2011".equals(device.getGbVersion())
                        ? StreamMode.UDP
                        : StreamMode.fromString(device.getStreamMode());
                String ssrc = ssrcPoolManager.allocateLiveSsrc(sipProperties.getDomain());
                int rtpPort = zlmRestClient.openRtpServer(node, streamId, streamMode, ssrc);
                String callId = sipCommandSender.sendInvitePlay(
                        device, channelId, node.getSdpIp(), rtpPort, ssrc, streamMode, streamNumber);

                GbStreamSession session = new GbStreamSession();
                session.setApp(mediaProperties.getRtpApp());
                session.setStreamId(streamId);
                session.setDeviceId(deviceId);
                session.setChannelId(channelId);
                session.setMediaServerId(node.getServerId());
                session.setSsrc(ssrc);
                session.setRtpPort(rtpPort);
                session.setCallId(callId);
                session.setSessionType("PLAY");
                session.setStreamMode(streamMode.name());
                session.setCreateTimestamp(System.currentTimeMillis());
                saveSession(session);
            } catch (Exception e) {
                pendingWaiters.remove(streamId);
                future.completeExceptionally(e);
            }
            return future;
        }
    }

    /**
     * 发起设备历史录像回放
     */
    public CompletableFuture<PlayUrlResult> startPlayback(String deviceId,
                                                          String channelId,
                                                          long startEpochSec,
                                                          long endEpochSec) {
        GbDevice device = requireOnlineDevice(deviceId);
        int activeCount = listActiveStreams().size();
        licenseService.assertStreamQuota(activeCount);
        tenantQuotaService.assertStreamQuota(activeCount);
        String ssrc = ssrcPoolManager.allocatePlaybackSsrc(sipProperties.getDomain());
        String streamId = "pb_" + deviceId + "_" + channelId + "_" + ssrc;

        CompletableFuture<PlayUrlResult> future = new CompletableFuture<>();
        pendingWaiters.computeIfAbsent(streamId, k -> new CopyOnWriteArrayList<>()).add(future);

        try {
            GbMediaServer node = mediaNodeService.selectNode(device.getMediaServerId());
            StreamMode streamMode = "2011".equals(device.getGbVersion())
                    ? StreamMode.UDP
                    : StreamMode.fromString(device.getStreamMode());
            int rtpPort = zlmRestClient.openRtpServer(node, streamId, streamMode, ssrc);
            String callId = sipCommandSender.sendInvitePlayback(
                    device, channelId, node.getSdpIp(), rtpPort, ssrc, streamMode, startEpochSec, endEpochSec);

            GbStreamSession session = new GbStreamSession();
            session.setApp(mediaProperties.getRtpApp());
            session.setStreamId(streamId);
            session.setDeviceId(deviceId);
            session.setChannelId(channelId);
            session.setMediaServerId(node.getServerId());
            session.setSsrc(ssrc);
            session.setRtpPort(rtpPort);
            session.setCallId(callId);
            session.setSessionType("PLAYBACK");
            session.setStreamMode(streamMode.name());
            session.setCreateTimestamp(System.currentTimeMillis());
            saveSession(session);
        } catch (Exception e) {
            pendingWaiters.remove(streamId);
            ssrcPoolManager.release(sipProperties.getDomain(), ssrc);
            future.completeExceptionally(e);
        }
        return future;
    }

    /**
     * 发起设备历史录像倍速下载 (GB/T 28181 Download)，流就绪后可同步由 ZLM 录成 MP4 文件落库取证
     */
    public CompletableFuture<PlayUrlResult> startDownload(String deviceId,
                                                          String channelId,
                                                          long startEpochSec,
                                                          long endEpochSec,
                                                          int speed) {
        GbDevice device = requireOnlineDevice(deviceId);
        int activeCount = listActiveStreams().size();
        licenseService.assertStreamQuota(activeCount);
        tenantQuotaService.assertStreamQuota(activeCount);
        String ssrc = ssrcPoolManager.allocatePlaybackSsrc(sipProperties.getDomain());
        String streamId = "dl_" + deviceId + "_" + channelId + "_" + ssrc;

        CompletableFuture<PlayUrlResult> future = new CompletableFuture<>();
        pendingWaiters.computeIfAbsent(streamId, k -> new CopyOnWriteArrayList<>()).add(future);

        try {
            GbMediaServer node = mediaNodeService.selectNode(device.getMediaServerId());
            StreamMode streamMode = "2011".equals(device.getGbVersion())
                    ? StreamMode.UDP
                    : StreamMode.fromString(device.getStreamMode());
            int rtpPort = zlmRestClient.openRtpServer(node, streamId, streamMode, ssrc);
            String callId = sipCommandSender.sendInviteDownload(
                    device, channelId, node.getSdpIp(), rtpPort, ssrc, streamMode, startEpochSec, endEpochSec, speed);

            GbStreamSession session = new GbStreamSession();
            session.setApp(mediaProperties.getRtpApp());
            session.setStreamId(streamId);
            session.setDeviceId(deviceId);
            session.setChannelId(channelId);
            session.setMediaServerId(node.getServerId());
            session.setSsrc(ssrc);
            session.setRtpPort(rtpPort);
            session.setCallId(callId);
            session.setSessionType("DOWNLOAD");
            session.setStreamMode(streamMode.name());
            session.setCreateTimestamp(System.currentTimeMillis());
            saveSession(session);

            // 下载流就绪后自动在 ZLM 开启 MP4 录制落盘，形成可下载的云端取证文件
            future.thenAccept(res -> {
                try {
                    zlmRestClient.startRecord(node, res.getApp(), res.getStreamId(), 3600);
                } catch (Exception ex) {
                    log.warn("录像下载自动开启 ZLM MP4 落盘失败: streamId={}, err={}", res.getStreamId(), ex.getMessage());
                }
            });
        } catch (Exception e) {
            pendingWaiters.remove(streamId);
            ssrcPoolManager.release(sipProperties.getDomain(), ssrc);
            future.completeExceptionally(e);
        }
        return future;
    }

    /**
     * 查询当前所有活跃实时流与回放流会话
     */
    public List<GbStreamSession> listActiveStreams() {
        Set<String> keys = redisTemplate.keys(REDIS_SESSION_PREFIX + "*");
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        List<GbStreamSession> list = new ArrayList<>();
        for (String key : keys) {
            String json = redisTemplate.opsForValue().get(key);
            if (json != null && !json.isBlank()) {
                try {
                    list.add(objectMapper.readValue(json, GbStreamSession.class));
                } catch (Exception ignored) {
                    // ignore malformed entry
                }
            }
        }
        return list;
    }

    /**
     * 回放倍速/暂停/继续/拖拽控制 (SIP INFO MANSRTSP)
     */
    public void controlPlayback(String streamId, String action, Double scale, Long seekSeconds) {
        GbStreamSession session = loadSession(streamId);
        if (session == null) {
            throw new BizException(404, "未找到活跃回放流会话: " + streamId);
        }
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, session.getDeviceId()));
        String transport = device != null ? device.getSipTransport() : "UDP";
        sipCommandSender.sendPlaybackControl(session.getCallId(), transport, action, scale, seekSeconds);
    }

    /**
     * 停止推流并清理 SIP Dialog、ZLM RTP 端口、SSRC 与 Redis 会话
     */
    public void stopStream(String streamId) {
        GbStreamSession session = loadSession(streamId);
        if (session == null) {
            return;
        }
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, session.getDeviceId()));
        String transport = device != null ? device.getSipTransport() : "UDP";

        sipCommandSender.sendBye(session.getCallId(), transport);
        GbMediaServer node = mediaNodeService.findByServerId(session.getMediaServerId());
        zlmRestClient.closeRtpServer(node, streamId);
        ssrcPoolManager.release(sipProperties.getDomain(), session.getSsrc());
        redisTemplate.delete(REDIS_SESSION_PREFIX + streamId);
        streamLocks.remove(streamId);
        log.info("已完整停止并回收媒体流资源: streamId={}, ssrc={}", streamId, session.getSsrc());
    }

    /**
     * 监听 ZLM 流注册事件，唤醒所有挂起等待的点播请求
     */
    @EventListener
    public void onStreamChanged(StreamChangedEvent event) {
        if (!event.isRegist()) {
            return;
        }
        String streamId = event.getStreamId();
        List<CompletableFuture<PlayUrlResult>> waiters = pendingWaiters.remove(streamId);
        if (waiters == null || waiters.isEmpty()) {
            return;
        }
        GbStreamSession session = loadSession(streamId);
        GbMediaServer node = mediaNodeService.findByServerId(event.getMediaServerId());
        if (node == null && session != null) {
            node = mediaNodeService.findByServerId(session.getMediaServerId());
        }
        if (node == null) {
            waiters.forEach(f -> f.completeExceptionally(new BizException(500, "未找到对应流媒体节点配置")));
            return;
        }
        String ssrc = session != null ? session.getSsrc() : "";
        PlayUrlResult result = mediaNodeService.buildPlayUrls(node, event.getApp(), streamId, ssrc);
        waiters.forEach(f -> f.complete(result));
        log.info("流就绪唤醒前端点播请求: streamId={}, waiters={}", streamId, waiters.size());
    }

    /**
     * 监听 ZLM 无人观看事件，自动向设备发 BYE 释放带宽与端口
     */
    @EventListener
    public void onStreamNoneReader(StreamNoneReaderEvent event) {
        log.info("触发无人观看自动断流回收: streamId={}", event.getStreamId());
        stopStream(event.getStreamId());
    }

    private GbDevice requireOnlineDevice(String deviceId) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        if (device == null) {
            throw new BizException(404, "设备不存在: " + deviceId);
        }
        if (device.getOnlineStatus() == null || device.getOnlineStatus() != 1) {
            throw new BizException(409, "设备当前离线，无法发起点播: " + deviceId);
        }
        return device;
    }

    private String buildLiveStreamId(String deviceId, String channelId, Integer streamNumber) {
        if (streamNumber != null && streamNumber > 0) {
            return deviceId + "_" + channelId + "_s" + streamNumber;
        }
        return deviceId + "_" + channelId;
    }

    private void saveSession(GbStreamSession session) {
        try {
            String json = objectMapper.writeValueAsString(session);
            redisTemplate.opsForValue().set(
                    REDIS_SESSION_PREFIX + session.getStreamId(),
                    json,
                    Duration.ofHours(12));
        } catch (Exception e) {
            log.warn("序列化流会话至 Redis 失败: {}", e.getMessage());
        }
    }

    private GbStreamSession loadSession(String streamId) {
        String json = redisTemplate.opsForValue().get(REDIS_SESSION_PREFIX + streamId);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, GbStreamSession.class);
        } catch (Exception e) {
            return null;
        }
    }
}
