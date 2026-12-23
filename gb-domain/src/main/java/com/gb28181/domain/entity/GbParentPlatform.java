package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 上级国标级联平台配置表（支持同时对接 GB2016 与 GB2022 上级平台）
 */
@Data
@TableName("gb_parent_platform")
public class GbParentPlatform {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    private String platformName;
    /**
     * 上级平台 20 位国标编码
     */
    private String serverGbId;
    /**
     * 上级平台 10 位国标域编码
     */
    private String serverGbDomain;
    private String serverIp;
    private Integer serverPort;
    /**
     * 本平台向上级注册使用的 20 位设备编码
     */
    private String deviceGbId;
    private String registerPassword;
    /**
     * 协议版本: 2016 / 2022
     */
    private String gbVersion;
    /**
     * 认证算法: MD5 / SM3
     */
    private String authAlgorithm;
    private String sipTransport;
    private String charset;
    private Integer expires;
    private Integer keepaliveInterval;
    /**
     * 是否启用: 0-停用, 1-启用
     */
    private Integer enabled;
    /**
     * 注册在线状态: 0-离线, 1-在线
     */
    private Integer onlineStatus;
    private LocalDateTime lastRegisterTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
