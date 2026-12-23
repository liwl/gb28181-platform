package com.gb28181.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.domain.entity.GbMediaServer;
import com.gb28181.domain.entity.GbParentPlatform;
import com.gb28181.domain.entity.GbPlatformChannelRel;
import com.gb28181.domain.mapper.GbParentPlatformMapper;
import com.gb28181.domain.mapper.GbPlatformChannelRelMapper;
import com.gb28181.media.client.ZlmRestClient;
import com.gb28181.media.model.PlayUrlResult;
import com.gb28181.media.service.MediaNodeService;
import com.gb28181.sip.config.SipProperties;
import com.gb28181.sip.core.SipServerBootstrap;
import com.gb28181.sip.event.CascadeByeEvent;
import com.gb28181.sip.event.CascadeInviteEvent;
import com.gb28181.sip.util.SipMessageHelper;
import lombok.AllArgsConstructor;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 向上级国标平台级联转发推流编排服务：
 * 收到上级 INVITE -> 确保本级流已拉取 -> ZLM startSendRtp 推送至上级 SDP 地址 -> 回复 200 OK SDP；
 * 收到上级 BYE -> ZLM stopSendRtp 停止转发。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CascadeStreamService {

    private final GbParentPlatformMapper parentPlatformMapper;
    private final GbPlatformChannelRelMapper relMapper;
    private final StreamPlayService streamPlayService;
    private final MediaNodeService mediaNodeService;
    private final ZlmRestClient zlmRestClient;
    private final SipServerBootstrap bootstrap;
    private final SipProperties sipProperties;
    private final SipMessageHelper sipMessageHelper;

    private final ConcurrentHashMap<String, CascadePushSession> activePushes = new ConcurrentHashMap<>();

    @EventListener
    public void onCascadeInvite(CascadeInviteEvent event) {
        RequestEvent reqEvent = event.getRequestEvent();
        try {
            GbParentPlatform platform = parentPlatformMapper.selectOne(new LambdaQueryWrapper<GbParentPlatform>()
                    .eq(GbParentPlatform::getServerGbId, event.getParentServerId()));
            if (platform == null) {
                log.warn("拒绝未知上级平台 [{}] 的级联取流请求", event.getParentServerId());
                sipMessageHelper.sendSimpleResponse(reqEvent, Response.FORBIDDEN);
                return;
            }

            GbPlatformChannelRel rel = relMapper.selectOne(new LambdaQueryWrapper<GbPlatformChannelRel>()
                    .eq(GbPlatformChannelRel::getPlatformId, platform.getId())
                    .eq(GbPlatformChannelRel::getChannelId, event.getChannelId()));
            if (rel == null) {
                log.warn("通道 [{}] 未授权给上级平台 [{}]，拒绝级联取流", event.getChannelId(), platform.getPlatformName());
                sipMessageHelper.sendSimpleResponse(reqEvent, Response.NOT_FOUND);
                return;
            }

            // 1. 拉取（或复用）本级视频流
            PlayUrlResult playResult = streamPlayService
                    .startLivePlay(rel.getDeviceId(), rel.getChannelId(), 0)
                    .get(12, TimeUnit.SECONDS);

            GbMediaServer node = mediaNodeService.findByServerId(playResult.getMediaServerId());
            if (node == null) {
                sipMessageHelper.sendSimpleResponse(reqEvent, Response.SERVER_INTERNAL_ERROR);
                return;
            }

            // 2. 调用 ZLM startSendRtp 向上级指定 IP:Port 推流
            int localPort = zlmRestClient.startSendRtp(
                    node, playResult.getApp(), playResult.getStreamId(),
                    event.getSsrc(), event.getDstIp(), event.getDstPort(), event.isUdp());

            activePushes.put(event.getCallId(), new CascadePushSession(
                    event.getCallId(), node.getServerId(), playResult.getApp(),
                    playResult.getStreamId(), event.getSsrc()));

            // 3. 构造并回复 200 OK (含本级 sendonly SDP)
            String proto = event.isUdp() ? "RTP/AVP" : "TCP/RTP/AVP";
            String sdp = "v=0\r\n"
                    + "o=" + event.getChannelId() + " 0 0 IN IP4 " + node.getSdpIp() + "\r\n"
                    + "s=Play\r\n"
                    + "c=IN IP4 " + node.getSdpIp() + "\r\n"
                    + "t=0 0\r\n"
                    + "m=video " + localPort + " " + proto + " 96\r\n"
                    + "a=sendonly\r\n"
                    + "a=rtpmap:96 PS/90000\r\n"
                    + (event.isUdp() ? "" : "a=setup:active\r\na=connection:new\r\n")
                    + "y=" + event.getSsrc() + "\r\n";

            Response ok = bootstrap.getMessageFactory().createResponse(Response.OK, reqEvent.getRequest());
            SipURI contactUri = bootstrap.getAddressFactory().createSipURI(
                    platform.getDeviceGbId(), sipProperties.getPublicIp() + ":" + sipProperties.getPort());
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
            log.info("级联转发推流建立成功: parent={}, channel={}, streamId={}, dst={}:{}",
                    platform.getPlatformName(), event.getChannelId(), playResult.getStreamId(),
                    event.getDstIp(), event.getDstPort());
        } catch (Exception e) {
            log.error("处理上级平台级联 INVITE 失败: channelId={}, err={}", event.getChannelId(), e.getMessage(), e);
            try {
                sipMessageHelper.sendSimpleResponse(reqEvent, Response.SERVER_INTERNAL_ERROR);
            } catch (Exception ignored) {
                // ignore
            }
        }
    }

    @EventListener
    public void onCascadeBye(CascadeByeEvent event) {
        CascadePushSession session = activePushes.remove(event.getCallId());
        if (session == null) {
            return;
        }
        GbMediaServer node = mediaNodeService.findByServerId(session.getMediaServerId());
        zlmRestClient.stopSendRtp(node, session.getApp(), session.getStreamId(), session.getSsrc());
        log.info("上级平台断开级联推流，已停止 ZLM 转发: callId={}, streamId={}",
                event.getCallId(), session.getStreamId());
    }

    @Data
    @AllArgsConstructor
    private static class CascadePushSession {
        private String callId;
        private String mediaServerId;
        private String app;
        private String streamId;
        private String ssrc;
    }
}
