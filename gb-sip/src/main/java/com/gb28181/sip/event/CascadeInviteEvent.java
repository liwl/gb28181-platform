package com.gb28181.sip.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

import javax.sip.RequestEvent;

/**
 * 收到上级国标平台发来的级联取流 INVITE 请求事件
 */
@Getter
public class CascadeInviteEvent extends ApplicationEvent {

    private final RequestEvent requestEvent;
    private final String callId;
    private final String parentServerId;
    private final String channelId;
    private final String dstIp;
    private final int dstPort;
    private final String ssrc;
    private final boolean udp;

    public CascadeInviteEvent(Object source,
                              RequestEvent requestEvent,
                              String callId,
                              String parentServerId,
                              String channelId,
                              String dstIp,
                              int dstPort,
                              String ssrc,
                              boolean udp) {
        super(source);
        this.requestEvent = requestEvent;
        this.callId = callId;
        this.parentServerId = parentServerId;
        this.channelId = channelId;
        this.dstIp = dstIp;
        this.dstPort = dstPort;
        this.ssrc = ssrc;
        this.udp = udp;
    }
}
