package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("gb_tv_wall")
public class GbTvWall {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String wallName;
    private String wallCode;
    /** WEB_WALL / HARDWARE_DECODER */
    private String wallType;
    private Integer rowsCount;
    private Integer colsCount;
    private String screenToken;
    private String layoutJson;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long activeSceneId;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
