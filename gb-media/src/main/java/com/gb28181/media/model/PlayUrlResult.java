package com.gb28181.media.model;

import lombok.Builder;
import lombok.Data;

/**
 * 下发给前端播放器的多协议流地址
 */
@Data
@Builder
public class PlayUrlResult {

    private String app;
    private String streamId;
    private String mediaServerId;
    private String ssrc;
    private String webrtcUrl;
    private String wsFlvUrl;
    private String httpFlvUrl;
    private String hlsUrl;
    private String rtspUrl;
}
