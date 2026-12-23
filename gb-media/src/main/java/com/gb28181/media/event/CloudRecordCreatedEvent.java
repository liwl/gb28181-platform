package com.gb28181.media.event;

import lombok.Builder;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * ZLMediaKit 完成 MP4 云端录像切片后的回调事件 (on_record_mp4)
 */
@Getter
public class CloudRecordCreatedEvent extends ApplicationEvent {

    private final String mediaServerId;
    private final String app;
    private final String streamId;
    private final String fileName;
    private final String filePath;
    private final String urlPath;
    private final long fileSize;
    private final long startEpochSec;
    private final double durationSec;

    @Builder
    public CloudRecordCreatedEvent(Object source,
                                   String mediaServerId,
                                   String app,
                                   String streamId,
                                   String fileName,
                                   String filePath,
                                   String urlPath,
                                   long fileSize,
                                   long startEpochSec,
                                   double durationSec) {
        super(source);
        this.mediaServerId = mediaServerId;
        this.app = app;
        this.streamId = streamId;
        this.fileName = fileName;
        this.filePath = filePath;
        this.urlPath = urlPath;
        this.fileSize = fileSize;
        this.startEpochSec = startEpochSec;
        this.durationSec = durationSec;
    }
}
