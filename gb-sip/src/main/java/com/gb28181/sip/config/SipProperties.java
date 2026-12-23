package com.gb28181.sip.config;

import com.gb28181.common.enums.AuthAlgorithm;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * GB/T 28181 SIP 服务端配置
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "gb.sip")
public class SipProperties {

    /**
     * 平台 20 位国标 SIP 服务器编码
     */
    private String serverId = "34020000002000000001";

    /**
     * 平台 10 位国标 SIP 域编码
     */
    private String domain = "3402000000";

    /**
     * 本机网卡绑定监听 IP（0.0.0.0 表示全网卡监听）
     */
    private String listenIp = "0.0.0.0";

    /**
     * 对外可达 IP（写入 Via/Contact 头，公网/NAT 部署时填公网 IP）
     */
    private String publicIp = "127.0.0.1";

    /**
     * SIP 监听端口（默认 5060，同时开启 UDP + TCP）
     */
    private int port = 5060;

    /**
     * 是否开启设备 SIP 注册鉴权（关闭时直接回复 200 OK 放行，支持免鉴权接入）
     */
    private boolean registerAuthEnabled = true;

    /**
     * 平台全局默认设备注册密码
     */
    private String password = "admin123";

    /**
     * 未知新设备默认下发的摘要算法: MD5 (GB2016) / SM3 (GB2022)
     */
    private AuthAlgorithm defaultAuthAlgorithm = AuthAlgorithm.MD5;

    /**
     * 设备心跳超时判定离线时间（秒）
     */
    private int keepaliveTimeoutSeconds = 180;

    /**
     * Nonce 防重放有效期（秒）
     */
    private int nonceExpireSeconds = 60;
}
