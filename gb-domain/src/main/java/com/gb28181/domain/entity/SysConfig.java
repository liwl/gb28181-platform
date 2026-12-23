package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 持久化系统分组配置中心表（按 5 大配置域拆分管理，重启不丢失且支持热生效）
 */
@Data
@TableName("sys_config")
public class SysConfig {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    /**
     * 配置域: SIP_SIGNALING / MEDIA_STREAM / STORAGE_RECORD / SECURITY_AUTH / ALERT_NOTIFY
     */
    private String configGroup;
    private String configKey;
    private String configValue;
    /**
     * STRING / INT / BOOLEAN / SECRET
     */
    private String valueType;
    private String label;
    private String description;
    /**
     * 0-修改后立即热生效, 1-修改后需重启生效
     */
    private Integer restartReq;
    private Integer sortOrder;
    private String updatedBy;
    private LocalDateTime updateTime;
}
