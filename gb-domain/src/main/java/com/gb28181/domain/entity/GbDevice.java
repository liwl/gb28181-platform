package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 国标接入设备主表 (兼容 GB/T 28181-2016 与 2022)
 */
@Data
@TableName("gb_device")
public class GbDevice {

    /**
     * 主键使用应用层雪花 ID，屏蔽 MySQL/DM8/KingbaseES 自增语法差异
     */
    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    /**
     * 国标 20 位设备编码
     */
    private String deviceId;

    /**
     * 设备名称
     */
    private String deviceName;

    /**
     * 接入类型: IPC(摄像机) / NVR(录像机) / SUB_PLATFORM(下级国标平台)
     */
    private String deviceType;

    /**
     * 目录订阅周期（秒），>0 时注册上线自动发起 SUBSCRIBE Catalog
     */
    private Integer subscribeCycle;

    /**
     * 厂商（海康/大华/宇视等）
     */
    private String manufacturer;

    /**
     * 设备型号
     */
    private String model;

    /**
     * 固件版本
     */
    private String firmware;

    /**
     * 国标协议版本: 2016 / 2022
     */
    private String gbVersion;

    /**
     * 认证算法: MD5 (2016) / SM3 (2022)
     */
    private String authAlgorithm;

    /**
     * 独立注册密码（为空时使用平台全局密码）
     */
    private String registerPassword;

    /**
     * 信令传输协议: UDP / TCP
     */
    private String sipTransport;

    /**
     * 媒体推流模式: UDP / TCP_PASSIVE / TCP_ACTIVE
     */
    private String streamMode;

    /**
     * XML 字符集: GB2312 / UTF-8
     */
    private String charset;

    /**
     * 注册真实源 IP（经 NAT 修正）
     */
    private String remoteIp;

    /**
     * 注册真实源端口
     */
    private Integer remotePort;

    /**
     * 注册有效期（秒）
     */
    private Integer expires;

    /**
     * 在线状态: 0-离线, 1-在线
     */
    private Integer onlineStatus;

    /**
     * 绑定流媒体节点 ID（为空时动态负载均衡选择）
     */
    private String mediaServerId;

    /**
     * 最近注册时间
     */
    private LocalDateTime registerTime;

    /**
     * 最近心跳时间
     */
    private LocalDateTime keepaliveTime;

    private Integer deleted;
    private Integer version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
