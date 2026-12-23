package com.gb28181.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.entity.GbMediaServer;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.media.client.ZlmRestClient;
import com.gb28181.media.service.MediaNodeService;
import com.gb28181.sip.config.SipProperties;
import com.gb28181.sip.core.SipDialogManager;
import com.gb28181.sip.core.SipServerBootstrap;
import com.gb28181.sip.event.BroadcastInviteEvent;
import com.gb28181.sip.event.CascadeByeEvent;
import com.gb28181.sip.service.SipCommandSender;
import com.gb28181.sip.util.SipMessageHelper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import javax.sip.RequestEvent;
import javax.sip.ServerTransaction;
import javax.sip.SipProvider;
import javax.sip.address.Address;
import javax.sip.address.SipURI;
import javax.sip.header.ContentTypeHeader;
import javax.sip.message.Response;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GB/T 28181 语音广播与双向对讲完整闭环服务：
 * 1. 前端请求 startTalk -> 分配 ZLM WebRTC Push 推流地址并下发 SIP Broadcast 通知；
 * 2. 设备回呼反向 INVITE (m=audio) -> 调用 ZLM startSendAudioRtp 推回音频并回复 200 OK SDP；
 * 3. 挂断或设备发 BYE -> 自动调用 ZLM stopSendRtp + 发送 SIP BYE 清理会话。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VoiceBroadcastService {

    private final GbDeviceMapper deviceMapper;
    private final MediaNodeService mediaNodeService;
    private final ZlmRestClient zlmRestClient;
    private final SipCommandSender sipCommandSender;
    private final SipServerBootstrap bootstrap;
    private final SipProperties sipProperties;
    private final SipDialogManager dialogManager;
    private final SipMessageHelper sipMessageHelper;

    /** key = deviceId + ":" + channelId */
    private final ConcurrentHashMap<String, TalkSession> sessionsByTarget = new ConcurrentHashMap<>();
    /** key = callId */
    private final ConcurrentHashMap<String, TalkSession> sessionsByCallId = new ConcurrentHashMap<>();

    public Map<String, String> startTalk(String deviceId, String channelId) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        if (device == null || device.getOnlineStatus() == null || device.getOnlineStatus() != 1) {
            throw new BizException(409, "设备不存在或已离线: " + deviceId);
        }
        GbMediaServer node = mediaNodeService.selectNode(device.getMediaServerId());
        String app = "talk";
        String streamId = "talk_" + deviceId + "_" + channelId;
        String webrtcPushUrl = mediaNodeService.buildWebRtcPushUrl(node, app, streamId);

        String targetKey = deviceId + ":" + channelId;
        TalkSession old = sessionsByTarget.remove(targetKey);
        if (old != null) {
            cleanupSession(old, true);
        }

        TalkSession session = new TalkSession();
        session.setDeviceId(deviceId);
        session.setChannelId(channelId);
        session.setApp(app);
        session.setStreamId(streamId);
        session.setMediaServerId(node.getServerId());
        session.setSipTransport(device.getSipTransport() != null ? device.getSipTransport() : "UDP");
        sessionsByTarget.put(targetKey, session);

        sipCommandSender.sendBroadcast(device, channelId);

        Map<String, String> res = new LinkedHashMap<>();
        res.put("app", app);
        res.put("streamId", streamId);
        res.put("mediaServerId", node.getServerId());
        res.put("webrtcPushUrl", webrtcPushUrl);
        return res;
    }

    public void stopTalk(String deviceId, String channelId) {
        String targetKey = deviceId + ":" + channelId;
        TalkSession session = sessionsByTarget.remove(targetKey);
        if (session != null) {
            cleanupSession(session, true);
        }
    }

    /**
     * 监听设备响应 Broadcast 后发起的反向语音 INVITE，触发 ZLM 推音频流并回复 200 OK SDP
     */
    @EventListener
    public void onBroadcastInvite(BroadcastInviteEvent event) {
        RequestEvent reqEvent = event.getRequestEvent();
        try {
            TalkSession session = findMatchingSession(event.getDeviceId(), event.getChannelId());
            if (session == null) {
                log.warn("未找到匹配的活跃语音广播会话，拒绝反向 INVITE: deviceId={}, channelId={}",
                        event.getDeviceId(), event.getChannelId());
                sipMessageHelper.sendSimpleResponse(reqEvent, Response.NOT_FOUND);
                return;
            }
            GbMediaServer node = mediaNodeService.findByServerId(session.getMediaServerId());
            if (node == null) {
                sipMessageHelper.sendSimpleResponse(reqEvent, Response.SERVER_INTERNAL_ERROR);
                return;
            }

            int pt = event.getAudioPayloadType() > 0 ? event.getAudioPayloadType() : 8;
            int localPort = zlmRestClient.startSendAudioRtp(
                    node, session.getApp(), session.getStreamId(),
                    event.getSsrc(), event.getDstIp(), event.getDstPort(), event.isUdp(), pt);

            session.setCallId(event.getCallId());
            session.setSsrc(event.getSsrc());
            sessionsByCallId.put(event.getCallId(), session);

            String proto = event.isUdp() ? "RTP/AVP" : "TCP/RTP/AVP";
            String codecMap = (pt == 96) ? "a=rtpmap:96 PS/90000\r\n" : "a=rtpmap:" + pt + " PCMA/8000\r\n";
            String sdp = "v=0\r\n"
                    + "o=" + sipProperties.getServerId() + " 0 0 IN IP4 " + node.getSdpIp() + "\r\n"
                    + "s=Play\r\n"
                    + "c=IN IP4 " + node.getSdpIp() + "\r\n"
                    + "t=0 0\r\n"
                    + "m=audio " + localPort + " " + proto + " " + pt + "\r\n"
                    + "a=sendonly\r\n"
                    + codecMap
                    + (event.isUdp() ? "" : "a=setup:active\r\na=connection:new\r\n")
                    + "y=" + event.getSsrc() + "\r\n";

            Response ok = bootstrap.getMessageFactory().createResponse(Response.OK, reqEvent.getRequest());
            SipURI contactUri = bootstrap.getAddressFactory().createSipURI(
                    sipProperties.getServerId(), sipProperties.getPublicIp() + ":" + sipProperties.getPort());
            Address contactAddr = bootstrap.getAddressFactory().createAddress(contactUri);
            ok.addHeader(bootstrap.getHeaderFactory().createContactHeader(contactAddr));
            ContentTypeHeader ctHeader = bootstrap.getHeaderFactory().createContentTypeHeader("Application", "SDP");
            ok.setContent(sdp.getBytes(StandardCharsets.UTF_8), ctHeader);

            ServerTransaction st = reqEvent.getServerTransaction();
            if (st == null) {
                SipProvider provider = (SipProvider) reqEvent.getSource();
                st = provider.getNewServerTransaction(reqEvent.getRequest());
            }
            st.sendResponse(ok);
            if (st.getDialog() != null) {
                dialogManager.put(event.getCallId(), st.getDialog());
            }
            log.info("语音广播反向 INVITE 协商完成，已向设备推送音频流: deviceId={}, channelId={}, dst={}:{}, pt={}",
                    session.getDeviceId(), session.getChannelId(), event.getDstIp(), event.getDstPort(), pt);
        } catch (Exception e) {
            log.error("处理语音广播反向 INVITE 失败: err={}", e.getMessage(), e);
            try {
                sipMessageHelper.sendSimpleResponse(reqEvent, Response.SERVER_INTERNAL_ERROR);
            } catch (Exception ignored) {
                // ignore
            }
        }
    }

    @EventListener
    public void onInboundBye(CascadeByeEvent event) {
        TalkSession session = sessionsByCallId.remove(event.getCallId());
        if (session == null) {
            return;
        }
        sessionsByTarget.remove(session.getDeviceId() + ":" + session.getChannelId());
        cleanupSession(session, false);
        log.info("设备主动挂断语音广播: callId={}, streamId={}", event.getCallId(), session.getStreamId());
    }

    private TalkSession findMatchingSession(String deviceId, String channelId) {
        TalkSession exact = sessionsByTarget.get(deviceId + ":" + channelId);
        if (exact != null) {
            return exact;
        }
        // 部分设备反向 INVITE 的 To/RequestURI 携带的是平台 serverId 或设备本身 ID，按 deviceId 兜底匹配
        for (TalkSession s : sessionsByTarget.values()) {
            if (s.getDeviceId().equals(deviceId) || s.getChannelId().equals(channelId)) {
                return s;
            }
        }
        return null;
    }

    private void cleanupSession(TalkSession session, boolean sendBye) {
        if (session.getCallId() != null) {
            sessionsByCallId.remove(session.getCallId());
            if (sendBye) {
                sipCommandSender.sendBye(session.getCallId(), session.getSipTransport());
            }
        }
        GbMediaServer node = mediaNodeService.findByServerId(session.getMediaServerId());
        zlmRestClient.stopSendRtp(node, session.getApp(), session.getStreamId(), session.getSsrc());
    }

    @Data
    private static class TalkSession {
        private String deviceId;
        private String channelId;
        private String app;
        private String streamId;
        private String mediaServerId;
        private String sipTransport;
        private String callId;
        private String ssrc;
    }
}
