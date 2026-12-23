package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("gb_alarm_rule")
public class GbAlarmRule {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String ruleName;
    private String deviceId;
    private String channelId;
    private Integer minPriority;
    private Integer alarmMethod;
    private Integer autoCloudRecord;
    private Integer autoSnapshot;
    private Integer autoPtzPreset;
    private String autoTvwallCode;
    private String webhookUrl;
    private Integer enabled;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
