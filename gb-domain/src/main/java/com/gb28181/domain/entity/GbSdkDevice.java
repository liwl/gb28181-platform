package com.gb28181.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 多厂商 SDK / 私有协议设备接入表（海康 / 大华 / 通用RTSP / 后续可扩展宇视、天地伟业、ONVIF等）
 */
@Data
@TableName("gb_sdk_device")
public class GbSdkDevice {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long tenantId;

    /**
     * 设备显示名称
     */
    private String deviceName;

    /**
     * 厂商驱动编码: HIKVISION / DAHUA / RTSP_GENERIC / (可扩展 UNIVIEW / TIANDY / ONVIF)
     */
    private String vendorCode;

    /**
     * 接入模式: PROTOCOL_HTTP_RTSP(轻量协议直连，信创零崩溃) / NATIVE_JNA_SDK(本地.so/.dll深度SDK)
     */
    private String accessMode;

    /**
     * 设备 IP 地址
     */
    private String hostIp;

    /**
     * HTTP / SDK 管理端口（海康 ISAPI 默认 80 / HCNetSDK 默认 8000；大华 CGI 默认 80 / DHNetSDK 默认 37777）
     */
    private Integer managePort;

    /**
     * RTSP 取流端口（默认 554）
     */
    private Integer rtspPort;

    /**
     * 登录用户名
     */
    private String username;

    /**
     * 登录密码
     */
    private String password;

    /**
     * 通道数量（IPC 为 1，NVR 可为 4/8/16/32/64）
     */
    private Integer channelCount;

    /**
     * 关联映射到本平台的虚拟国标设备编码（便于接入目录编排并向上级国标平台推送，实现 SDK 转国标网关）
     */
    private String gbVirtualDeviceId;

    /**
     * 绑定流媒体节点 ID（为空时动态负载均衡）
     */
    private String mediaServerId;

    /**
     * 厂商私有扩展配置 JSON（如自定义 RTSP 模板、Native SDK 库路径、HTTPS 开关等）
     */
    private String extConfig;

    /**
     * 在线状态: 0-离线, 1-在线
     */
    private Integer onlineStatus;

    private String lastError;
    private LocalDateTime lastCheckTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
