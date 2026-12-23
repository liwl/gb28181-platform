package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 国标设备告警记录表
 */
@Data
@TableName("gb_alarm_record")
public class GbAlarmRecord {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String deviceId;

    private String channelId;

    /**
     * 告警级别: 1-一级警情, 2-二级警情, 3-三级警情, 4-四级警情
     */
    private Integer alarmPriority;

    /**
     * 告警方式: 1-电话, 2-设备, 3-短信, 4-GPS, 5-视频, 6-设备故障, 7-其他
     */
    private Integer alarmMethod;

    private String alarmDesc;

    private LocalDateTime alarmTime;

    private String snapUrl;

    /**
     * 处置状态: 0-待处理, 1-已确认, 2-误报, 3-已归档
     */
    private Integer handleStatus;

    private String handlerName;

    private LocalDateTime handleTime;

    private String handleRemark;

    private String linkedRecordUrl;

    private LocalDateTime createTime;
}
