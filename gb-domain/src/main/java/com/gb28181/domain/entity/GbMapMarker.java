package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("gb_map_marker")
public class GbMapMarker {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long layerId;

    private String deviceId;
    private String channelId;
    private String markerName;
    private BigDecimal lng;
    private BigDecimal lat;
    private BigDecimal posX;
    private BigDecimal posY;
    private Integer azimuth;
    private Integer fov;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
