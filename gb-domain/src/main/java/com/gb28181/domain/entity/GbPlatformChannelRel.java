package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 级联平台共享通道关联表
 */
@Data
@TableName("gb_platform_channel_rel")
public class GbPlatformChannelRel {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long platformId;

    /**
     * 推送到上级平台时归属的编排目录节点 ID（为空时直接挂载到平台根节点）
     */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long groupId;

    private String deviceId;
    private String channelId;
    /**
     * 推送上级时使用的展示别名（为空时使用原通道名）
     */
    private String customName;
    private LocalDateTime createTime;
}
