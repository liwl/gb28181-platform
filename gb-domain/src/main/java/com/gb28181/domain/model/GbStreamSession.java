package com.gb28181.domain.model;

import lombok.Data;

import java.io.Serializable;

/**
 * 活跃点播/回放会话模型（存储于 Redis）
 */
@Data
public class GbStreamSession implements Serializable {

    private String app;
    private String streamId;
    private String deviceId;
    private String channelId;
    private String mediaServerId;
    private String ssrc;
    private Integer rtpPort;
    private String callId;
    private String fromTag;
    private String toTag;
    /**
     * PLAY / PLAYBACK / DOWNLOAD
     */
    private String sessionType;
    private String streamMode;
    private long createTimestamp;
}
