package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 角色与三员分立权限表（含细粒度视频操控权限与数据隔离范围）
 */
@Data
@TableName("sys_role")
public class SysRole {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    /**
     * SYS_ADMIN(系统管理员) / SEC_ADMIN(安全保密员) / AUDITOR(安全审计员) / OPERATOR(值班员) / 自定义
     */
    private String roleCode;
    private String roleName;
    /**
     * 数据范围: ALL(全部目录) / CUSTOM_GROUPS(仅授权编排目录)
     */
    private String dataScope;
    private Integer canLive;
    private Integer canPlayback;
    private Integer canPtz;
    private Integer canDownload;
    private Integer canManageDevice;
    private Integer canViewAudit;
    private String remark;

    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
