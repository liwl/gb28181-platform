package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 安全审计日志表（含 SM3 完整性校验摘要，满足等保/密评防篡改要求）
 */
@Data
@TableName("sys_audit_log")
public class SysAuditLog {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String username;
    private String actionName;
    private String requestMethod;
    private String requestUri;
    private String clientIp;
    private String detail;
    /**
     * 0-失败, 1-成功
     */
    private Integer resultStatus;
    /**
     * SM3 完整性校验摘要
     */
    private String integrityHash;
    private LocalDateTime createTime;
}
