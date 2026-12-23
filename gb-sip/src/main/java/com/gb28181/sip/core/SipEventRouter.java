package com.gb28181.sip.core;

import com.gb28181.sip.event.BroadcastInviteEvent;
import com.gb28181.sip.event.CascadeByeEvent;
import com.gb28181.sip.event.CascadeInviteEvent;
import com.gb28181.sip.processor.InviteResponseProcessor;
import com.gb28181.sip.processor.MessageRequestProcessor;
import com.gb28181.sip.processor.RegisterRequestProcessor;
import com.gb28181.sip.service.CascadeSipClient;
import com.gb28181.sip.util.SipMessageHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import javax.sip.*;
import javax.sip.address.SipURI;
import javax.sip.header.CSeqHeader;
import javax.sip.header.CallIdHeader;
import javax.sip.header.ToHeader;
import javax.sip.message.Request;
import javax.sip.message.Response;
import java.nio.charset.StandardCharsets;

/**
 * JAIN-SIP 全局事件路由器，将入站 Request/Response 分发给对应处理器
 */
@Slf4j
@Component
public class SipEventRouter implements SipListener {

    private final RegisterRequestProcessor registerProcessor;
    private final MessageRequestProcessor messageProcessor;
    private final InviteResponseProcessor inviteResponseProcessor;
    private final CascadeSipClient cascadeSipClient;
    private final SipMessageHelper sipMessageHelper;
    private final ApplicationEventPublisher eventPublisher;

    public SipEventRouter(@Lazy RegisterRequestProcessor registerProcessor,
                          @Lazy MessageRequestProcessor messageProcessor,
                          @Lazy InviteResponseProcessor inviteResponseProcessor,
                          @Lazy CascadeSipClient cascadeSipClient,
                          @Lazy SipMessageHelper sipMessageHelper,
                          ApplicationEventPublisher eventPublisher) {
        this.registerProcessor = registerProcessor;
        this.messageProcessor = messageProcessor;
        this.inviteResponseProcessor = inviteResponseProcessor;
        this.cascadeSipClient = cascadeSipClient;
        this.sipMessageHelper = sipMessageHelper;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public void processRequest(RequestEvent requestEvent) {
        Request request = requestEvent.getRequest();
        String method = request.getMethod();
        try {
            switch (method) {
                case Request.REGISTER -> registerProcessor.handle(requestEvent);
                case Request.MESSAGE -> messageProcessor.handle(requestEvent);
                case Request.NOTIFY -> messageProcessor.handleNotify(requestEvent);
                case Request.INVITE -> handleInboundInvite(requestEvent);
                case Request.BYE -> handleInboundBye(requestEvent);
                default -> log.debug("忽略未实现的 SIP 请求方法: {}", method);
            }
        } catch (Exception e) {
            log.error("处理 SIP {} 请求异常: {}", method, e.getMessage(), e);
        }
    }

    /**
     * 处理上级国标平台发来的级联点播 INVITE 请求，解析 SDP 后发布事件交由媒体层拉流并 startSendRtp 转发
     */
    private void handleInboundInvite(RequestEvent event) throws Exception {
        Request request = event.getRequest();
        CallIdHeader callIdHeader = (CallIdHeader) request.getHeader(CallIdHeader.NAME);
        String callId = callIdHeader != null ? callIdHeader.getCallId() : "";
        String parentServerId = sipMessageHelper.extractDeviceId(request);
        String channelId = null;
        ToHeader toHeader = (ToHeader) request.getHeader(ToHeader.NAME);
        if (toHeader != null && toHeader.getAddress().getURI() instanceof SipURI toUri) {
            channelId = toUri.getUser();
        }
        if ((channelId == null || channelId.isBlank()) && request.getRequestURI() instanceof SipURI reqUri) {
            channelId = reqUri.getUser();
        }

        byte[] raw = request.getRawContent();
        if (raw == null || raw.length == 0 || channelId == null) {
            sipMessageHelper.sendSimpleResponse(event, Response.BAD_REQUEST);
            return;
        }
        String sdp = new String(raw, StandardCharsets.UTF_8);
        String dstIp = null;
        int videoPort = 0;
        int audioPort = 0;
        int audioPt = 8;
        String ssrc = "0000000001";
        boolean isUdp = true;
        for (String line : sdp.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("c=IN IP4 ")) {
                dstIp = trimmed.substring("c=IN IP4 ".length()).trim();
            } else if (trimmed.startsWith("m=video ")) {
                String[] parts = trimmed.split("\\s+");
                if (parts.length >= 3) {
                    videoPort = Integer.parseInt(parts[1]);
                    isUdp = !parts[2].toUpperCase().contains("TCP");
                }
            } else if (trimmed.startsWith("m=audio ")) {
                String[] parts = trimmed.split("\\s+");
                if (parts.length >= 3) {
                    audioPort = Integer.parseInt(parts[1]);
                    isUdp = !parts[2].toUpperCase().contains("TCP");
                    if (parts.length >= 4) {
                        try {
                            audioPt = Integer.parseInt(parts[3]);
                        } catch (NumberFormatException ignored) {
                            audioPt = 8;
                        }
                    }
                }
            } else if (trimmed.startsWith("y=")) {
                ssrc = trimmed.substring(2).trim();
            }
        }
        // 纯音频反向 INVITE：判定为 GB/T 28181 语音广播 / 双向对讲媒体协商
        if (audioPort > 0 && videoPort <= 0 && dstIp != null) {
            log.info("收到设备 [{}] 语音广播反向 INVITE: channelId={}, dst={}:{}, pt={}, ssrc={}, udp={}",
                    parentServerId, channelId, dstIp, audioPort, audioPt, ssrc, isUdp);
            eventPublisher.publishEvent(new BroadcastInviteEvent(
                    this, event, callId, parentServerId, channelId, dstIp, audioPort, ssrc, isUdp, audioPt));
            return;
        }
        if (dstIp == null || videoPort <= 0) {
            sipMessageHelper.sendSimpleResponse(event, Response.BAD_REQUEST);
            return;
        }
        log.info("收到上级平台 [{}] 级联取流 INVITE: channelId={}, dst={}:{}, ssrc={}, udp={}",
                parentServerId, channelId, dstIp, videoPort, ssrc, isUdp);
        eventPublisher.publishEvent(new CascadeInviteEvent(
                this, event, callId, parentServerId, channelId, dstIp, videoPort, ssrc, isUdp));
    }

    private void handleInboundBye(RequestEvent event) throws Exception {
        Request request = event.getRequest();
        CallIdHeader callIdHeader = (CallIdHeader) request.getHeader(CallIdHeader.NAME);
        String callId = callIdHeader != null ? callIdHeader.getCallId() : "";
        sipMessageHelper.sendSimpleResponse(event, Response.OK);
        log.info("收到入站 BYE 请求并已回复 200 OK: callId={}", callId);
        eventPublisher.publishEvent(new CascadeByeEvent(this, callId));
    }

    @Override
    public void processResponse(ResponseEvent responseEvent) {
        Response response = responseEvent.getResponse();
        CSeqHeader cseq = (CSeqHeader) response.getHeader(CSeqHeader.NAME);
        if (cseq == null) {
            return;
        }
        try {
            if (Request.INVITE.equals(cseq.getMethod())) {
                inviteResponseProcessor.handle(responseEvent);
            } else if (Request.REGISTER.equals(cseq.getMethod())) {
                cascadeSipClient.handleRegisterResponse(responseEvent);
            } else if (response.getStatusCode() >= 400) {
                log.warn("收到 SIP 错误响应: method={}, status={}, reason={}",
                        cseq.getMethod(), response.getStatusCode(), response.getReasonPhrase());
            }
        } catch (Exception e) {
            log.error("处理 SIP 响应异常: method={}, err={}", cseq.getMethod(), e.getMessage(), e);
        }
    }

    @Override
    public void processTimeout(TimeoutEvent timeoutEvent) {
        log.warn("SIP 事务超时: isServerTransaction={}", timeoutEvent.isServerTransaction());
    }

    @Override
    public void processIOException(IOExceptionEvent exceptionEvent) {
        log.warn("SIP 传输层 IO 异常: host={}, port={}, transport={}",
                exceptionEvent.getHost(), exceptionEvent.getPort(), exceptionEvent.getTransport());
    }

    @Override
    public void processTransactionTerminated(TransactionTerminatedEvent event) {
        // 事务自然结束
    }

    @Override
    public void processDialogTerminated(DialogTerminatedEvent event) {
        if (event.getDialog() != null && event.getDialog().getCallId() != null) {
            log.debug("SIP Dialog 结束: callId={}", event.getDialog().getCallId().getCallId());
        }
    }
}
