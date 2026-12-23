package com.gb28181.media.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * ZLM 通知流已注册就绪或已注销事件
 */
@Getter
public class StreamChangedEvent extends ApplicationEvent {

    private final String mediaServerId;
    private final String app;
    private final String streamId;
    private final boolean regist;

    public StreamChangedEvent(Object source, String mediaServerId, String app, String streamId, boolean regist) {
        super(source);
        this.mediaServerId = mediaServerId;
        this.app = app;
        this.streamId = streamId;
        this.regist = regist;
    }
}
