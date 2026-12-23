package com.gb28181.sip.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

import javax.sip.RequestEvent;

/**
 * 国标设备响应 Broadcast 通知后发来的反向语音对讲 INVITE 事件 (m=audio)
 */
@Getter
public class BroadcastInviteEvent extends ApplicationEvent {

    private final RequestEvent requestEvent;
    private final String callId;
    private final String deviceId;
    private final String channelId;
    private final String dstIp;
    private final int dstPort;
    private final String ssrc;
    private final boolean udp;
    private final int audioPayloadType;

    public BroadcastInviteEvent(Object source,
                                RequestEvent requestEvent,
                                String callId,
                                String deviceId,
                                String channelId,
                                String dstIp,
                                int dstPort,
                                String ssrc,
                                boolean udp,
                                int audioPayloadType) {
        super(source);
        this.requestEvent = requestEvent;
        this.callId = callId;
        this.deviceId = deviceId;
        this.channelId = channelId;
        this.dstIp = dstIp;
        this.dstPort = dstPort;
        this.ssrc = ssrc;
        this.udp = udp;
        this.audioPayloadType = audioPayloadType;
    }
}
