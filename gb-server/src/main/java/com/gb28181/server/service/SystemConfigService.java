package com.gb28181.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.enums.AuthAlgorithm;
import com.gb28181.domain.entity.SysConfig;
import com.gb28181.domain.mapper.SysConfigMapper;
import com.gb28181.media.config.MediaProperties;
import com.gb28181.server.security.AuthProperties;
import com.gb28181.sip.config.SipProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 五域持久化系统配置中心服务（启动种子初始化 + DB 持久化 + 内存缓存 + 运行时热生效）
 */
@Slf4j
@Service
@Order(10)
@RequiredArgsConstructor
public class SystemConfigService implements CommandLineRunner {

    public static final String GROUP_SIP_SIGNALING = "SIP_SIGNALING";
    public static final String GROUP_MEDIA_STREAM = "MEDIA_STREAM";
    public static final String GROUP_STORAGE_RECORD = "STORAGE_RECORD";
    public static final String GROUP_SECURITY_AUTH = "SECURITY_AUTH";
    public static final String GROUP_ALERT_NOTIFY = "ALERT_NOTIFY";
    public static final String SECRET_MASK = "******";

    private static final List<DomainMeta> DOMAIN_METAS = List.of(
            new DomainMeta(GROUP_SIP_SIGNALING, "国标 SIP 信令", "平台国标编码、对外可达 IP、设备注册鉴权与心跳超时策略", "SYS_ADMIN"),
            new DomainMeta(GROUP_MEDIA_STREAM, "流媒体与分发", "RTP 推流应用名、SM3 防盗链播放鉴权与收流超时参数", "SYS_ADMIN"),
            new DomainMeta(GROUP_STORAGE_RECORD, "存储与录像策略", "云端录像默认保留天数、切片时长、告警联动录像与磁盘预警", "SYS_ADMIN"),
            new DomainMeta(GROUP_SECURITY_AUTH, "安全与等保策略", "API 登录鉴权开关、令牌有效期、登录锁定与三员审计日志保留策略", "SEC_ADMIN"),
            new DomainMeta(GROUP_ALERT_NOTIFY, "运维与告警通知", "视频质量诊断(VQD)自动巡检与告警 Webhook 推送配置", "SYS_ADMIN")
    );

    private final SysConfigMapper configMapper;
    private final SipProperties sipProperties;
    private final MediaProperties mediaProperties;
    private final AuthProperties authProperties;

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    @Override
    public void run(String... args) {
        TenantContextHolder.setIgnore(true);
        try {
            seedMissingConfigs();
            reloadAllIntoRuntime();
            log.info("系统分组配置中心初始化完成（5 大配置域共加载 {} 项持久化参数）", cache.size());
        } catch (Exception e) {
            log.warn("系统配置中心 sys_config 初始化跳过（如尚未执行 sql/upgrade_v3.0_mysql.sql 请先执行升级脚本）: {}",
                    e.getMessage());
        } finally {
            TenantContextHolder.clear();
        }
    }

    /**
     * 查询全部 5 大配置域及配置项（SECRET 字段自动脱敏为 ******）
     */
    public List<ConfigGroupView> listAllGrouped() {
        List<SysConfig> allRows = configMapper.selectList(
                new LambdaQueryWrapper<SysConfig>()
                        .orderByAsc(SysConfig::getConfigGroup)
                        .orderByAsc(SysConfig::getSortOrder));
        Map<String, List<SysConfig>> byGroup = new LinkedHashMap<>();
        for (SysConfig row : allRows) {
            SysConfig copy = copyAndMask(row);
            byGroup.computeIfAbsent(row.getConfigGroup(), k -> new ArrayList<>()).add(copy);
        }

        List<ConfigGroupView> result = new ArrayList<>();
        for (DomainMeta meta : DOMAIN_METAS) {
            result.add(new ConfigGroupView(
                    meta.getGroupCode(),
                    meta.getGroupName(),
                    meta.getDescription(),
                    meta.getRequiredRole(),
                    byGroup.getOrDefault(meta.getGroupCode(), List.of())
            ));
        }
        return result;
    }

    /**
     * 批量更新指定配置域并立即热生效
     */
    public UpdateGroupResult batchUpdateGroup(String group, Map<String, String> values, String operator) {
        DomainMeta meta = findDomainMeta(group);
        if (meta == null) {
            throw new IllegalArgumentException("未知配置域: " + group);
        }
        if (values == null || values.isEmpty()) {
            return new UpdateGroupResult(group, 0, false, listGroupItems(group));
        }

        List<SysConfig> existingList = configMapper.selectList(
                new LambdaQueryWrapper<SysConfig>()
                        .eq(SysConfig::getConfigGroup, group)
                        .orderByAsc(SysConfig::getSortOrder));
        Map<String, SysConfig> existingMap = new LinkedHashMap<>();
        for (SysConfig cfg : existingList) {
            existingMap.put(cfg.getConfigKey(), cfg);
        }

        int updated = 0;
        boolean restartRequired = false;
        LocalDateTime now = LocalDateTime.now();

        for (Map.Entry<String, String> entry : values.entrySet()) {
            String key = entry.getKey();
            String rawVal = entry.getValue();
            SysConfig cfg = existingMap.get(key);
            if (cfg == null || rawVal == null) {
                continue;
            }
            String trimmed = rawVal.trim();
            if ("SECRET".equalsIgnoreCase(cfg.getValueType()) && SECRET_MASK.equals(trimmed)) {
                // 未修改脱敏占位符，保留原密钥不覆盖
                continue;
            }
            validateConfigValue(cfg, trimmed);
            if (!Objects.equals(cfg.getConfigValue(), trimmed)) {
                cfg.setConfigValue(trimmed);
                cfg.setUpdatedBy(operator != null ? operator : "system");
                cfg.setUpdateTime(now);
                configMapper.updateById(cfg);
                cache.put(cacheKey(group, key), trimmed);
                applySingleConfig(group, key, trimmed);
                updated++;
                if (Integer.valueOf(1).equals(cfg.getRestartReq())) {
                    restartRequired = true;
                }
            }
        }
        log.info("配置域 [{}] 由 [{}] 更新完成: 共变更 {} 项, restartRequired={}", group, operator, updated, restartRequired);
        return new UpdateGroupResult(group, updated, restartRequired, listGroupItems(group));
    }

    public DomainMeta findDomainMeta(String group) {
        if (group == null) {
            return null;
        }
        return DOMAIN_METAS.stream()
                .filter(m -> m.getGroupCode().equalsIgnoreCase(group.trim()))
                .findFirst()
                .orElse(null);
    }

    public String getString(String group, String key, String defaultVal) {
        return cache.getOrDefault(cacheKey(group, key), defaultVal);
    }

    public int getInt(String group, String key, int defaultVal) {
        String val = cache.get(cacheKey(group, key));
        if (val == null || val.isBlank()) {
            return defaultVal;
        }
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    public boolean getBoolean(String group, String key, boolean defaultVal) {
        String val = cache.get(cacheKey(group, key));
        if (val == null || val.isBlank()) {
            return defaultVal;
        }
        return Boolean.parseBoolean(val.trim());
    }

    private List<SysConfig> listGroupItems(String group) {
        return configMapper.selectList(
                new LambdaQueryWrapper<SysConfig>()
                        .eq(SysConfig::getConfigGroup, group)
                        .orderByAsc(SysConfig::getSortOrder))
                .stream()
                .map(this::copyAndMask)
                .toList();
    }

    private void seedMissingConfigs() {
        List<SysConfig> defaults = buildDefaultConfigs();
        List<SysConfig> existing = configMapper.selectList(null);
        Set<String> existingKeys = new HashSet<>();
        for (SysConfig c : existing) {
            existingKeys.add(cacheKey(c.getConfigGroup(), c.getConfigKey()));
        }
        for (SysConfig def : defaults) {
            if (!existingKeys.contains(cacheKey(def.getConfigGroup(), def.getConfigKey()))) {
                configMapper.insert(def);
            }
        }
    }

    private void reloadAllIntoRuntime() {
        List<SysConfig> all = configMapper.selectList(null);
        for (SysConfig cfg : all) {
            String val = cfg.getConfigValue() != null ? cfg.getConfigValue() : "";
            cache.put(cacheKey(cfg.getConfigGroup(), cfg.getConfigKey()), val);
            applySingleConfig(cfg.getConfigGroup(), cfg.getConfigKey(), val);
        }
    }

    private void applySingleConfig(String group, String key, String value) {
        try {
            switch (group) {
                case GROUP_SIP_SIGNALING -> applySipConfig(key, value);
                case GROUP_MEDIA_STREAM -> applyMediaConfig(key, value);
                case GROUP_SECURITY_AUTH -> applySecurityConfig(key, value);
                default -> {
                    // STORAGE_RECORD / ALERT_NOTIFY 通过 SystemConfigService 缓存动态读取
                }
            }
        } catch (Exception e) {
            log.warn("热应用配置 [{}.{}] 失败: {}", group, key, e.getMessage());
        }
    }

    private void applySipConfig(String key, String value) {
        switch (key) {
            case "serverId" -> {
                if (!value.isBlank()) sipProperties.setServerId(value);
            }
            case "domain" -> {
                if (!value.isBlank()) sipProperties.setDomain(value);
            }
            case "port" -> {
                int p = Integer.parseInt(value);
                if (p > 0 && p <= 65535) sipProperties.setPort(p);
            }
            case "publicIp" -> {
                if (!value.isBlank()) sipProperties.setPublicIp(value);
            }
            case "registerAuthEnabled" -> sipProperties.setRegisterAuthEnabled(Boolean.parseBoolean(value));
            case "password" -> sipProperties.setPassword(value);
            case "defaultAuthAlgorithm" -> sipProperties.setDefaultAuthAlgorithm(AuthAlgorithm.fromString(value));
            case "keepaliveTimeoutSeconds" -> {
                int sec = Integer.parseInt(value);
                if (sec >= 30) sipProperties.setKeepaliveTimeoutSeconds(sec);
            }
            case "nonceExpireSeconds" -> {
                int sec = Integer.parseInt(value);
                if (sec >= 15) sipProperties.setNonceExpireSeconds(sec);
            }
            default -> {
            }
        }
    }

    private void applyMediaConfig(String key, String value) {
        switch (key) {
            case "rtpApp" -> {
                if (!value.isBlank()) mediaProperties.setRtpApp(value);
            }
            case "enablePlayAuth" -> mediaProperties.setEnablePlayAuth(Boolean.parseBoolean(value));
            case "playTokenSecret" -> {
                if (!value.isBlank()) mediaProperties.setPlayTokenSecret(value);
            }
            case "playTokenExpireSeconds" -> {
                long sec = Long.parseLong(value);
                if (sec >= 60) mediaProperties.setPlayTokenExpireSeconds(sec);
            }
            case "streamWaitTimeoutMs" -> {
                long ms = Long.parseLong(value);
                if (ms >= 3000) mediaProperties.setStreamWaitTimeoutMs(ms);
            }
            default -> {
            }
        }
    }

    private void applySecurityConfig(String key, String value) {
        switch (key) {
            case "authEnabled" -> authProperties.setEnabled(Boolean.parseBoolean(value));
            case "tokenExpireHours" -> {
                long hrs = Long.parseLong(value);
                if (hrs >= 1 && hrs <= 720) authProperties.setTokenExpireHours(hrs);
            }
            default -> {
            }
        }
    }

    private void validateConfigValue(SysConfig cfg, String value) {
        String type = cfg.getValueType();
        if ("INT".equalsIgnoreCase(type)) {
            try {
                Long.parseLong(value);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("配置项 [" + cfg.getLabel() + "] 必须为整数");
            }
        } else if ("BOOLEAN".equalsIgnoreCase(type)) {
            if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                throw new IllegalArgumentException("配置项 [" + cfg.getLabel() + "] 必须为 true 或 false");
            }
        }
    }

    private List<SysConfig> buildDefaultConfigs() {
        LocalDateTime now = LocalDateTime.now();
        List<SysConfig> list = new ArrayList<>();
        // 1. SIP_SIGNALING
        list.add(item(GROUP_SIP_SIGNALING, "serverId", sipProperties.getServerId(), "STRING",
                "平台国标 SIP 编码", "20 位国标服务端编码（设备端配置的 SIP 服务器 ID）", 1, 10, now));
        list.add(item(GROUP_SIP_SIGNALING, "domain", sipProperties.getDomain(), "STRING",
                "平台国标域编码", "10 位国标 SIP 域编码（用于鉴权 Realm 与 URI 域）", 1, 20, now));
        list.add(item(GROUP_SIP_SIGNALING, "port", String.valueOf(sipProperties.getPort()), "INT",
                "SIP 信令监听端口", "同时监听 UDP/TCP 的 SIP 信令端口（默认 5060）", 1, 30, now));
        list.add(item(GROUP_SIP_SIGNALING, "publicIp", sipProperties.getPublicIp(), "STRING",
                "对外可达信令 IP", "写入 Via/Contact 头及 SDP 回流地址（公网或局域网访问 IP）", 0, 40, now));
        list.add(item(GROUP_SIP_SIGNALING, "registerAuthEnabled", String.valueOf(sipProperties.isRegisterAuthEnabled()), "BOOLEAN",
                "开启设备注册鉴权", "开启后执行 RFC 2617 / GB2022 摘要鉴权，关闭则免密直连", 0, 50, now));
        list.add(item(GROUP_SIP_SIGNALING, "password", sipProperties.getPassword(), "SECRET",
                "全局默认注册密码", "未配置单设备独立密码时使用的平台全局注册密码", 0, 60, now));
        list.add(item(GROUP_SIP_SIGNALING, "defaultAuthAlgorithm", sipProperties.getDefaultAuthAlgorithm().name(), "STRING",
                "默认摘要算法", "未知设备首次注册下发算法: MD5 (GB2011/2016) 或 SM3 (GB2022)", 0, 70, now));
        list.add(item(GROUP_SIP_SIGNALING, "keepaliveTimeoutSeconds", String.valueOf(sipProperties.getKeepaliveTimeoutSeconds()), "INT",
                "心跳超时离线阈值(秒)", "超过该秒数未收到 Keepalive 即判定设备离线（建议 180 秒）", 0, 80, now));
        list.add(item(GROUP_SIP_SIGNALING, "nonceExpireSeconds", String.valueOf(sipProperties.getNonceExpireSeconds()), "INT",
                "鉴权 Nonce 有效期(秒)", "防重放挑战随机数有效时长（默认 60 秒）", 0, 90, now));

        // 2. MEDIA_STREAM
        list.add(item(GROUP_MEDIA_STREAM, "rtpApp", mediaProperties.getRtpApp(), "STRING",
                "国标 RTP 推流应用名", "ZLMediaKit 接收 GB28181 RTP 流的 app 名称（默认 rtp）", 0, 10, now));
        list.add(item(GROUP_MEDIA_STREAM, "enablePlayAuth", String.valueOf(mediaProperties.isEnablePlayAuth()), "BOOLEAN",
                "开启播放防盗链校验", "开启后 ZLM on_play Hook 强校验 SM3 播放令牌签名与有效期", 0, 20, now));
        list.add(item(GROUP_MEDIA_STREAM, "playTokenSecret", mediaProperties.getPlayTokenSecret(), "SECRET",
                "播放防盗链 SM3 密钥", "用于签发与校验拉流地址防盗链 token 的国密密钥", 0, 30, now));
        list.add(item(GROUP_MEDIA_STREAM, "playTokenExpireSeconds", String.valueOf(mediaProperties.getPlayTokenExpireSeconds()), "INT",
                "播放令牌有效期(秒)", "单个防盗链播放地址的有效期（默认 3600 秒）", 0, 40, now));
        list.add(item(GROUP_MEDIA_STREAM, "streamWaitTimeoutMs", String.valueOf(mediaProperties.getStreamWaitTimeoutMs()), "INT",
                "点播收流等待超时(毫秒)", "下发 INVITE 后等待摄像头推流就绪的最大等待时长", 0, 50, now));

        // 3. STORAGE_RECORD
        list.add(item(GROUP_STORAGE_RECORD, "defaultRetentionDays", "30", "INT",
                "默认云端录像保留天数", "新建录像计划默认保留天数，到期后自动循环清理", 0, 10, now));
        list.add(item(GROUP_STORAGE_RECORD, "defaultSliceSeconds", "300", "INT",
                "录像 MP4 切片时长(秒)", "ZLMediaKit 云端录制单个 MP4 文件切片时长（默认 300 秒）", 0, 20, now));
        list.add(item(GROUP_STORAGE_RECORD, "autoRecordOnAlarm", "true", "BOOLEAN",
                "告警联动自动录制", "收到移动侦测/视频丢失等高优先级国标告警时自动触发录制", 0, 30, now));
        list.add(item(GROUP_STORAGE_RECORD, "diskWarningThresholdPercent", "85", "INT",
                "存储磁盘预警水位(%)", "录像存储分区使用率超过该百分比时触发运维预警", 0, 40, now));

        // 4. SECURITY_AUTH
        list.add(item(GROUP_SECURITY_AUTH, "authEnabled", String.valueOf(authProperties.isEnabled()), "BOOLEAN",
                "开启平台 API 登录鉴权", "生产交付必须开启，开启后所有管理接口均需携带有效 Token 且校验权限", 0, 10, now));
        list.add(item(GROUP_SECURITY_AUTH, "tokenExpireHours", String.valueOf(authProperties.getTokenExpireHours()), "INT",
                "登录会话有效期(小时)", "Web 管理端会话令牌有效时长（默认 24 小时，建议等保场景设为 8 小时）", 0, 20, now));
        list.add(item(GROUP_SECURITY_AUTH, "loginMaxRetry", "5", "INT",
                "连续登录失败锁定次数", "密码连续错误达到阈值后自动临时锁定账号（等保 2.0 鉴别失败处理）", 0, 30, now));
        list.add(item(GROUP_SECURITY_AUTH, "auditRetentionDays", "180", "INT",
                "审计日志保留天数", "等保三级要求安全审计日志至少留存 180 天（6 个月）", 0, 40, now));

        // 5. ALERT_NOTIFY
        list.add(item(GROUP_ALERT_NOTIFY, "vqdAutoEnabled", "true", "BOOLEAN",
                "开启视频质量自动巡检", "周期性对在线通道执行黑屏/雪花/偏色/清晰度诊断", 0, 10, now));
        list.add(item(GROUP_ALERT_NOTIFY, "vqdIntervalMinutes", "60", "INT",
                "视频质量巡检周期(分钟)", "全量在线通道自动 VQD 轮询间隔时长", 0, 20, now));
        list.add(item(GROUP_ALERT_NOTIFY, "webhookEnabled", "false", "BOOLEAN",
                "开启告警 Webhook 推送", "设备离线或国标告警产生时实时向第三方运维系统推送 JSON 事件", 0, 30, now));
        list.add(item(GROUP_ALERT_NOTIFY, "webhookUrl", "", "STRING",
                "告警 Webhook 回调地址", "支持钉钉、企业微信或自研告警总线的 HTTP/HTTPS 接收地址", 0, 40, now));
        return list;
    }

    private SysConfig item(String group, String key, String value, String valueType,
                           String label, String desc, int restartReq, int sortOrder, LocalDateTime now) {
        SysConfig cfg = new SysConfig();
        cfg.setConfigGroup(group);
        cfg.setConfigKey(key);
        cfg.setConfigValue(value != null ? value : "");
        cfg.setValueType(valueType);
        cfg.setLabel(label);
        cfg.setDescription(desc);
        cfg.setRestartReq(restartReq);
        cfg.setSortOrder(sortOrder);
        cfg.setUpdatedBy("system");
        cfg.setUpdateTime(now);
        return cfg;
    }

    private SysConfig copyAndMask(SysConfig src) {
        SysConfig copy = new SysConfig();
        copy.setId(src.getId());
        copy.setConfigGroup(src.getConfigGroup());
        copy.setConfigKey(src.getConfigKey());
        copy.setValueType(src.getValueType());
        if ("SECRET".equalsIgnoreCase(src.getValueType())
                && src.getConfigValue() != null && !src.getConfigValue().isBlank()) {
            copy.setConfigValue(SECRET_MASK);
        } else {
            copy.setConfigValue(src.getConfigValue());
        }
        copy.setLabel(src.getLabel());
        copy.setDescription(src.getDescription());
        copy.setRestartReq(src.getRestartReq());
        copy.setSortOrder(src.getSortOrder());
        copy.setUpdatedBy(src.getUpdatedBy());
        copy.setUpdateTime(src.getUpdateTime());
        return copy;
    }

    private String cacheKey(String group, String key) {
        return group + ":" + key;
    }

    @Data
    @AllArgsConstructor
    public static class DomainMeta {
        private String groupCode;
        private String groupName;
        private String description;
        private String requiredRole;
    }

    @Data
    @AllArgsConstructor
    public static class ConfigGroupView {
        private String groupCode;
        private String groupName;
        private String description;
        private String requiredRole;
        private List<SysConfig> items;
    }

    @Data
    @AllArgsConstructor
    public static class UpdateGroupResult {
        private String groupCode;
        private int updatedCount;
        private boolean restartRequired;
        private List<SysConfig> items;
    }
}
