package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("gb_preview_preset")
public class GbPreviewPreset {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    /** VIEW_LAYOUT / PATROL_PLAN / PTZ_PRESET */
    private String presetType;
    private String presetName;
    private String deviceId;
    private String channelId;
    private Integer presetIndex;
    private String ownerUser;
    /** 0个人私有 / 1租户公共共享 */
    private Integer isShared;
    private String payloadJson;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
