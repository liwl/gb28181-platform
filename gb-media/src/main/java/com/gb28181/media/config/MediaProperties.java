package com.gb28181.media.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 流媒体调度相关配置
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "gb.media")
public class MediaProperties {

    /**
     * 国标推流默认 ZLM app 名
     */
    private String rtpApp = "rtp";

    /**
     * 播放地址防盗链 SM3 签名密钥
     */
    private String playTokenSecret = "gb28181-play-secret-change-me";

    /**
     * 播放地址签名有效期（秒）
     */
    private long playTokenExpireSeconds = 3600;

    /**
     * 是否开启 ZLM on_play 防盗链强校验
     */
    private boolean enablePlayAuth = false;

    /**
     * 等待摄像头推流就绪的超时时间（毫秒）
     */
    private long streamWaitTimeoutMs = 15000;
}
