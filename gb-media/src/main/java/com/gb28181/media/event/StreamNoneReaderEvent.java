package com.gb28181.media.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * ZLM 通知流无人观看（或 RTP 收流超时）事件，触发自动 SIP BYE 断流回收资源
 */
@Getter
public class StreamNoneReaderEvent extends ApplicationEvent {

    private final String mediaServerId;
    private final String app;
    private final String streamId;

    public StreamNoneReaderEvent(Object source, String mediaServerId, String app, String streamId) {
        super(source);
        this.mediaServerId = mediaServerId;
        this.app = app;
        this.streamId = streamId;
    }
}
