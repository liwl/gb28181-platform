package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 国标设备通道表
 */
@Data
@TableName("gb_device_channel")
public class GbDeviceChannel {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String deviceId;

    /**
     * 国标 20 位通道编码
     */
    private String channelId;

    private String channelName;

    private String manufacturer;

    private String model;

    private String civilCode;

    private String address;

    private String parentId;

    /**
     * 云台类型: 1-球机, 2-半球, 3-固定枪机, 4-遥控枪机
     */
    private Integer ptzType;

    /**
     * 在线状态: 0-离线, 1-在线
     */
    private Integer onlineStatus;

    private BigDecimal longitude;

    private BigDecimal latitude;

    /**
     * 是否含音频: 0-否, 1-是
     */
    private Integer hasAudio;

    /**
     * GB2022 多码流能力标识（如 0,1）
     */
    private String streamNumberList;

    /**
     * GB2022 扩展属性 JSON 文本
     */
    private String extAttrs;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
