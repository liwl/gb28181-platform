package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 云端录像计划表（支持全天 7x24 / 工作日 / 告警触发及保留天数循环清理）
 */
@Data
@TableName("gb_record_plan")
public class GbRecordPlan {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String planName;
    private String deviceId;
    private String channelId;
    /**
     * ALL_DAY / WORKDAY / ALARM
     */
    private String planType;
    /**
     * 录像保留天数（超期由定时任务自动清理）
     */
    private Integer retentionDays;
    /**
     * MP4 切片时长（秒），默认 300s (5分钟)
     */
    private Integer sliceSeconds;
    private Integer enabled;

    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
