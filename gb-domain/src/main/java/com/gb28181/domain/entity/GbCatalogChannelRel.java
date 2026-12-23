package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 编排目录与物理设备/下级平台通道的挂载关系表
 */
@Data
@TableName("gb_catalog_channel_rel")
public class GbCatalogChannelRel {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long groupId;

    private String deviceId;
    private String channelId;

    /**
     * 编排别名（展示及推送上级时优先使用）
     */
    private String customName;

    /**
     * 可选：自定义国标映射编码（为空则沿用原 channelId）
     */
    private String customGbCode;

    private Integer sortOrder;
    private LocalDateTime createTime;
}
