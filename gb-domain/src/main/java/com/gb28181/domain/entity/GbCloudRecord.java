package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 云端录像 MP4 切片索引表（由 ZLM on_record_mp4 Hook 自动入库）
 */
@Data
@TableName("gb_cloud_record")
public class GbCloudRecord {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String app;
    private String streamId;
    private String deviceId;
    private String channelId;
    private String mediaServerId;
    private String fileName;
    private String filePath;
    private String playUrl;
    private Long fileSize;
    private Long durationMs;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    /**
     * PLAN / ALARM / MANUAL
     */
    private String recordSource;
    private String sm3Hash;
    private LocalDateTime createTime;
}
