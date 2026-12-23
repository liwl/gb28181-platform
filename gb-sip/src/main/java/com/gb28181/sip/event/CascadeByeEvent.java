package com.gb28181.sip.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * 收到上级国标平台发来的 BYE 停止级联推流事件
 */
@Getter
public class CascadeByeEvent extends ApplicationEvent {

    private final String callId;

    public CascadeByeEvent(Object source, String callId) {
        super(source);
        this.callId = callId;
    }
}
