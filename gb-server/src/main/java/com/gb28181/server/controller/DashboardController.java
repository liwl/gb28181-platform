package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.enums.AuthAlgorithm;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbAlarmRecord;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.entity.GbDeviceChannel;
import com.gb28181.domain.entity.GbMediaServer;
import com.gb28181.domain.entity.GbParentPlatform;
import com.gb28181.domain.mapper.*;
import com.gb28181.server.security.AuthAndAuditInterceptor;
import com.gb28181.server.security.AuthService;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.StreamPlayService;
import com.gb28181.server.service.SystemConfigService;
import com.gb28181.sip.config.SipProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 监控总览大盘统计与本地国标 SIP 服务配置接口
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final GbDeviceMapper deviceMapper;
    private final GbDeviceChannelMapper channelMapper;
    private final GbAlarmRecordMapper alarmRecordMapper;
    private final GbMediaServerMapper mediaServerMapper;
    private final GbParentPlatformMapper parentPlatformMapper;
    private final StreamPlayService streamPlayService;
    private final SipProperties sipProperties;
    private final SystemConfigService systemConfigService;

    @GetMapping("/stats")
    public ApiResult<Map<String, Object>> getStats() {
        long totalDevices = deviceMapper.selectCount(null);
        long onlineDevices = deviceMapper.selectCount(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getOnlineStatus, 1));
        long gb2011Count = deviceMapper.selectCount(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getGbVersion, "2011"));
        long gb2016Count = deviceMapper.selectCount(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getGbVersion, "2016"));
        long gb2022Count = deviceMapper.selectCount(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getGbVersion, "2022"));

        long totalChannels = channelMapper.selectCount(null);
        long onlineChannels = channelMapper.selectCount(new LambdaQueryWrapper<GbDeviceChannel>()
                .eq(GbDeviceChannel::getOnlineStatus, 1));

        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        long todayAlarms = alarmRecordMapper.selectCount(new LambdaQueryWrapper<GbAlarmRecord>()
                .ge(GbAlarmRecord::getAlarmTime, todayStart));

        long totalMediaNodes = mediaServerMapper.selectCount(null);
        long onlineMediaNodes = mediaServerMapper.selectCount(new LambdaQueryWrapper<GbMediaServer>()
                .eq(GbMediaServer::getOnlineStatus, 1));

        long cascadeOnline = parentPlatformMapper.selectCount(new LambdaQueryWrapper<GbParentPlatform>()
                .eq(GbParentPlatform::getOnlineStatus, 1));

        int activeStreams = streamPlayService.listActiveStreams().size();

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalDevices", totalDevices);
        stats.put("onlineDevices", onlineDevices);
        stats.put("gb2011Count", gb2011Count);
        stats.put("gb2016Count", gb2016Count);
        stats.put("gb2022Count", gb2022Count);
        stats.put("totalChannels", totalChannels);
        stats.put("onlineChannels", onlineChannels);
        stats.put("activeStreams", activeStreams);
        stats.put("todayAlarms", todayAlarms);
        stats.put("totalMediaNodes", totalMediaNodes);
        stats.put("onlineMediaNodes", onlineMediaNodes);
        stats.put("cascadeOnline", cascadeOnline);
        return ApiResult.ok(stats);
    }

    /**
     * 获取当前平台本地配置的国标 SIP 服务端接入信息
     */
    @GetMapping("/sip-config")
    public ApiResult<Map<String, Object>> getSipConfig() {
        return ApiResult.ok(buildSipConfigMap());
    }

    /**
     * 运行时在线更新部分国标接入参数（注册密码、对外可达 IP、默认鉴权算法、心跳超时），持久化落库并即时热生效
     */
    @RequirePermission("system:config")
    @PutMapping("/sip-config")
    public ApiResult<Map<String, Object>> updateSipConfig(@RequestBody SipRuntimeUpdateRequest req,
                                                          HttpServletRequest request) {
        Map<String, String> updates = new LinkedHashMap<>();
        if (req.getPublicIp() != null && !req.getPublicIp().isBlank()) {
            sipProperties.setPublicIp(req.getPublicIp().trim());
            updates.put("publicIp", req.getPublicIp().trim());
        }
        if (req.getRegisterAuthEnabled() != null) {
            sipProperties.setRegisterAuthEnabled(req.getRegisterAuthEnabled());
            updates.put("registerAuthEnabled", String.valueOf(req.getRegisterAuthEnabled()));
        }
        if (req.getPassword() != null) {
            // 允许设为空字符串表示免密接入调试
            sipProperties.setPassword(req.getPassword().trim());
            updates.put("password", req.getPassword().trim());
        }
        if (req.getDefaultAuthAlgorithm() != null && !req.getDefaultAuthAlgorithm().isBlank()) {
            AuthAlgorithm algo = AuthAlgorithm.fromString(req.getDefaultAuthAlgorithm());
            sipProperties.setDefaultAuthAlgorithm(algo);
            updates.put("defaultAuthAlgorithm", algo.name());
        }
        if (req.getKeepaliveTimeoutSeconds() != null && req.getKeepaliveTimeoutSeconds() >= 30) {
            sipProperties.setKeepaliveTimeoutSeconds(req.getKeepaliveTimeoutSeconds());
            updates.put("keepaliveTimeoutSeconds", String.valueOf(req.getKeepaliveTimeoutSeconds()));
        }
        if (!updates.isEmpty()) {
            AuthService.UserPrincipal user = (AuthService.UserPrincipal) request.getAttribute(AuthAndAuditInterceptor.ATTR_USER);
            String operator = user != null ? user.getUsername() : "admin";
            try {
                systemConfigService.batchUpdateGroup(SystemConfigService.GROUP_SIP_SIGNALING, updates, operator);
            } catch (Exception ignored) {
                // 若尚未执行 v3.0 升级表 sys_config，已保证内存热生效不阻断
            }
        }
        return ApiResult.ok(buildSipConfigMap());
    }

    private Map<String, Object> buildSipConfigMap() {
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("serverId", sipProperties.getServerId());
        cfg.put("domain", sipProperties.getDomain());
        cfg.put("listenIp", sipProperties.getListenIp());
        cfg.put("publicIp", sipProperties.getPublicIp());
        cfg.put("port", sipProperties.getPort());
        cfg.put("registerAuthEnabled", sipProperties.isRegisterAuthEnabled());
        cfg.put("password", sipProperties.getPassword());
        cfg.put("defaultAuthAlgorithm", sipProperties.getDefaultAuthAlgorithm().name());
        cfg.put("keepaliveTimeoutSeconds", sipProperties.getKeepaliveTimeoutSeconds());
        cfg.put("nonceExpireSeconds", sipProperties.getNonceExpireSeconds());
        return cfg;
    }

    @Data
    public static class SipRuntimeUpdateRequest {
        private String publicIp;
        private Boolean registerAuthEnabled;
        private String password;
        private String defaultAuthAlgorithm;
        private Integer keepaliveTimeoutSeconds;
    }
}
