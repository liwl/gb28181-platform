package com.gb28181.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.security.LicenseEnvelope;
import com.gb28181.common.security.Sm2LicenseHelper;
import com.gb28181.domain.entity.SysLicense;
import com.gb28181.domain.mapper.GbDeviceChannelMapper;
import com.gb28181.domain.mapper.SysLicenseMapper;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 商业国密 SM2 硬件指纹 License 验签与业务配额强制拦截服务。
 * <p>
 * 安全设计：
 * 1. 服务端仅接受已签发的 .lic 文件导入，绝不提供 Web 签发接口，也绝不信任客户端上传的公钥；
 * 2. 验签强制使用服务端构建/部署期固化的厂商 SM2 公钥 (gb.license.public-key)；
 * 3. 提供 assertChannelQuota / assertStreamQuota / assertModuleEnabled 强拦截方法嵌入业务主链路。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LicenseService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final int TRIAL_MAX_CHANNELS = 50;
    private static final int TRIAL_MAX_STREAMS = 20;

    private final SysLicenseMapper licenseMapper;
    private final GbDeviceChannelMapper channelMapper;
    private final ObjectMapper objectMapper;

    /**
     * 厂商固化 SM2 验签公钥（通过 gb-license-tool keygen 生成后烧录进部署环境，严禁由前端传入）
     */
    @Value("${gb.license.public-key:}")
    private String vendorPublicKey;

    @Value("${gb.license.enforce:true}")
    private boolean enforceEnabled;

    public LicenseEvaluation evaluate() {
        String localFp = Sm2LicenseHelper.collectMachineFingerprint();
        Long currentChannels = countGlobalChannels();
        long usedChannels = currentChannels != null ? currentChannels : 0L;

        SysLicense lic = licenseMapper.selectOne(new LambdaQueryWrapper<SysLicense>()
                .orderByDesc(SysLicense::getUpdateTime)
                .last("LIMIT 1"));

        if (lic == null) {
            return new LicenseEvaluation(
                    "TRIAL",
                    "企业评估试用模式（请向厂商提供下方硬件指纹获取正式 .lic 离线授权文件导入）",
                    true,
                    "评估试用用户",
                    localFp,
                    localFp,
                    TRIAL_MAX_CHANNELS,
                    TRIAL_MAX_STREAMS,
                    usedChannels,
                    Set.of("GB2011", "GB2016", "GB2022", "SDK", "CASCADE", "CLOUD_RECORD", "VQD", "OPENAPI"),
                    null,
                    null
            );
        }

        if (vendorPublicKey == null || vendorPublicKey.isBlank()) {
            return new LicenseEvaluation(
                    "NO_VENDOR_KEY",
                    "服务端未烧录厂商 SM2 公钥 (gb.license.public-key)，无法完成正式授权验签",
                    false,
                    lic.getCustomerName(),
                    localFp,
                    lic.getMachineFingerprint(),
                    0, 0, usedChannels, Set.of(), lic.getIssueTime(), lic.getExpireTime());
        }

        boolean sigValid = Sm2LicenseHelper.verify(lic.getRawPayload(), lic.getSm2Signature(), vendorPublicKey);
        boolean fpMatch = "*".equals(lic.getMachineFingerprint())
                || localFp.equalsIgnoreCase(lic.getMachineFingerprint());
        boolean notExpired = lic.getExpireTime() != null && lic.getExpireTime().isAfter(LocalDateTime.now());

        Set<String> modules = parseModules(lic.getEnabledModules());
        if (!sigValid) {
            return new LicenseEvaluation("INVALID_SIGNATURE", "SM2 签名校验失败：授权文件被篡改或与厂商公钥不匹配",
                    false, lic.getCustomerName(), localFp, lic.getMachineFingerprint(),
                    0, 0, usedChannels, Set.of(), lic.getIssueTime(), lic.getExpireTime());
        }
        if (!fpMatch) {
            return new LicenseEvaluation("FINGERPRINT_MISMATCH", "硬件指纹不匹配（绑定=" + lic.getMachineFingerprint() + "）",
                    false, lic.getCustomerName(), localFp, lic.getMachineFingerprint(),
                    0, 0, usedChannels, Set.of(), lic.getIssueTime(), lic.getExpireTime());
        }
        if (!notExpired) {
            return new LicenseEvaluation("EXPIRED", "正式商业授权已到期，请联系厂商续期并重新导入 .lic 文件",
                    false, lic.getCustomerName(), localFp, lic.getMachineFingerprint(),
                    lic.getMaxChannels(), lic.getMaxStreams(), usedChannels, Set.of(), lic.getIssueTime(), lic.getExpireTime());
        }
        return new LicenseEvaluation("VALID", "正式商业授权有效（厂商内置 SM2 公钥验签通过）",
                true, lic.getCustomerName(), localFp, lic.getMachineFingerprint(),
                lic.getMaxChannels(), lic.getMaxStreams(), usedChannels, modules, lic.getIssueTime(), lic.getExpireTime());
    }

    public Map<String, Object> getCurrentLicenseStatus() {
        LicenseEvaluation eval = evaluate();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", eval.getStatus());
        result.put("statusText", eval.getStatusText());
        result.put("valid", eval.isValid());
        result.put("vendorKeyConfigured", vendorPublicKey != null && !vendorPublicKey.isBlank());
        result.put("enforceEnabled", enforceEnabled);
        result.put("localMachineFingerprint", eval.getLocalMachineFingerprint());
        result.put("boundFingerprint", eval.getBoundFingerprint());
        result.put("customerName", eval.getCustomerName());
        result.put("currentChannels", eval.getCurrentChannels());
        result.put("maxChannels", eval.getMaxChannels());
        result.put("maxStreams", eval.getMaxStreams());
        result.put("enabledModules", String.join(",", eval.getEnabledModules()));
        result.put("issueTime", eval.getIssueTime());
        result.put("expireTime", eval.getExpireTime());
        return result;
    }

    /**
     * Web 端唯一授权入口：导入厂商通过 gb-license-tool 离线签发的 .lic 文本/文件
     */
    public Map<String, Object> importLicenseContent(String licenseText) {
        if (vendorPublicKey == null || vendorPublicKey.isBlank()) {
            throw new BizException(500, "服务端尚未配置固化厂商 SM2 公钥 (gb.license.public-key)，请先使用 gb-license-tool keygen 生成并配置公钥");
        }
        LicenseEnvelope env;
        try {
            String json = LicenseEnvelope.unwrapArmor(licenseText);
            env = objectMapper.readValue(json, LicenseEnvelope.class);
        } catch (Exception e) {
            throw new BizException(400, "无法解析 .lic 授权文件格式: " + e.getMessage(), e);
        }

        String canonicalPayload = env.canonicalPayload();
        if (!Sm2LicenseHelper.verify(canonicalPayload, env.getSignature(), vendorPublicKey)) {
            throw new BizException(403, "国密 SM2 签名校验失败，拒绝导入非本厂商签发或被篡改的授权文件");
        }

        String localFp = Sm2LicenseHelper.collectMachineFingerprint();
        if (!"*".equals(env.getMachineFingerprint()) && !localFp.equalsIgnoreCase(env.getMachineFingerprint())) {
            throw new BizException(403, "硬件指纹不匹配！授权绑定指纹=" + env.getMachineFingerprint() + "，本机指纹=" + localFp);
        }

        LocalDateTime issueTime = LocalDateTime.parse(env.getIssueTime(), FMT);
        LocalDateTime expireTime = LocalDateTime.parse(env.getExpireTime(), FMT);
        if (expireTime.isBefore(LocalDateTime.now())) {
            throw new BizException(403, "导入的授权文件已过有效期: " + env.getExpireTime());
        }

        LocalDateTime now = LocalDateTime.now();
        SysLicense entity = new SysLicense();
        entity.setCustomerName(env.getCustomerName());
        entity.setMachineFingerprint(env.getMachineFingerprint());
        entity.setMaxChannels(env.getMaxChannels());
        entity.setMaxStreams(env.getMaxStreams());
        entity.setEnabledModules(env.getEnabledModules());
        entity.setIssueTime(issueTime);
        entity.setExpireTime(expireTime);
        entity.setSm2PublicKey("BUILTIN_VENDOR_KEY");
        entity.setSm2Signature(env.getSignature());
        entity.setRawPayload(canonicalPayload);
        entity.setCreateTime(now);
        entity.setUpdateTime(now);

        licenseMapper.delete(null);
        licenseMapper.insert(entity);
        log.info("正式 SM2 商业授权导入成功: customer={}, maxChannels={}, maxStreams={}, expire={}",
                entity.getCustomerName(), entity.getMaxChannels(), entity.getMaxStreams(), entity.getExpireTime());
        return getCurrentLicenseStatus();
    }

    /**
     * 业务链路强校验：并发流上限与授权有效性
     */
    public void assertStreamQuota(int currentActiveStreams) {
        if (!enforceEnabled) {
            return;
        }
        LicenseEvaluation eval = evaluate();
        if (!eval.isValid()) {
            throw new BizException(403, "商业授权无效，禁止拉流: " + eval.getStatusText());
        }
        if (currentActiveStreams >= eval.getMaxStreams()) {
            throw new BizException(403, "已达到商业授权最大并发流上限 (" + eval.getMaxStreams() + " 路)，请联系厂商扩容");
        }
    }

    /**
     * 业务链路强校验：接入通道数上限
     */
    public void assertChannelQuota() {
        if (!enforceEnabled) {
            return;
        }
        LicenseEvaluation eval = evaluate();
        if (!eval.isValid()) {
            throw new BizException(403, "商业授权无效，禁止新增接入资源: " + eval.getStatusText());
        }
        if (eval.getCurrentChannels() >= eval.getMaxChannels()) {
            throw new BizException(403, "已达到商业授权最大通道路数上限 (" + eval.getMaxChannels() + " 路)，请联系厂商扩容");
        }
    }

    /**
     * 业务链路强校验：高级模块授权开关
     */
    public void assertModuleEnabled(String moduleCode) {
        if (!enforceEnabled) {
            return;
        }
        LicenseEvaluation eval = evaluate();
        if (!eval.isValid()) {
            throw new BizException(403, "商业授权无效: " + eval.getStatusText());
        }
        if (!eval.getEnabledModules().contains(moduleCode.toUpperCase())) {
            throw new BizException(403, "当前商业授权未开通 [" + moduleCode + "] 高级功能模块");
        }
    }

    private Long countGlobalChannels() {
        boolean prevIgnore = TenantContextHolder.isIgnored();
        Long prevTid = TenantContextHolder.getTenantId();
        try {
            TenantContextHolder.setIgnore(true);
            return channelMapper.selectCount(null);
        } finally {
            TenantContextHolder.setIgnore(prevIgnore);
            TenantContextHolder.setTenantId(prevTid);
        }
    }

    private Set<String> parseModules(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(","))
                .map(s -> s.trim().toUpperCase())
                .filter(s -> !s.isBlank())
                .collect(Collectors.toSet());
    }

    @Getter
    public static class LicenseEvaluation {
        private final String status;
        private final String statusText;
        private final boolean valid;
        private final String customerName;
        private final String localMachineFingerprint;
        private final String boundFingerprint;
        private final int maxChannels;
        private final int maxStreams;
        private final long currentChannels;
        private final Set<String> enabledModules;
        private final LocalDateTime issueTime;
        private final LocalDateTime expireTime;

        public LicenseEvaluation(String status, String statusText, boolean valid, String customerName,
                                 String localMachineFingerprint, String boundFingerprint,
                                 int maxChannels, int maxStreams, long currentChannels,
                                 Set<String> enabledModules, LocalDateTime issueTime, LocalDateTime expireTime) {
            this.status = status;
            this.statusText = statusText;
            this.valid = valid;
            this.customerName = customerName;
            this.localMachineFingerprint = localMachineFingerprint;
            this.boundFingerprint = boundFingerprint;
            this.maxChannels = maxChannels;
            this.maxStreams = maxStreams;
            this.currentChannels = currentChannels;
            this.enabledModules = enabledModules;
            this.issueTime = issueTime;
            this.expireTime = expireTime;
        }
    }
}
