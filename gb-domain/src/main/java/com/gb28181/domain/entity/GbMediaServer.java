package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 流媒体节点配置表 (ZLMediaKit)
 */
@Data
@TableName("gb_media_server")
public class GbMediaServer {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    /**
     * 节点唯一标识（与 ZLM general.mediaServerId 一致）
     */
    private String serverId;

    /**
     * Java 后端访问 ZLM API 的内网 IP
     */
    private String apiIp;

    /**
     * 写入 SIP SDP 供摄像头推流的可达 IP
     */
    private String sdpIp;

    /**
     * 下发给前端播放器拉流的域名或公网 IP
     */
    private String streamIp;

    private Integer httpPort;

    private Integer httpsPort;

    private Integer rtmpPort;

    private Integer rtspPort;

    /**
     * 是否启用多端口模式: 0-固定单端口(SSRC分流), 1-动态端口池
     */
    private Integer rtpMultiPort;

    /**
     * 固定单端口模式端口（默认 10000）
     */
    private Integer rtpSinglePort;

    /**
     * 动态端口池范围（如 30000-30500）
     */
    private String rtpPortRange;

    /**
     * ZLM REST API 密钥
     */
    private String apiSecret;

    /**
     * 负载均衡权重
     */
    private Integer weight;

    /**
     * 在线状态: 0-离线, 1-在线
     */
    private Integer onlineStatus;

    private LocalDateTime lastKeepaliveTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
