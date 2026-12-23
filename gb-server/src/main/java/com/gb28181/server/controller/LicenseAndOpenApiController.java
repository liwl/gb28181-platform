package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.domain.entity.GbDeviceChannel;
import com.gb28181.domain.entity.SysOpenApp;
import com.gb28181.domain.mapper.GbDeviceChannelMapper;
import com.gb28181.domain.mapper.SysOpenAppMapper;
import com.gb28181.media.model.PlayUrlResult;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.LicenseService;
import com.gb28181.server.service.StreamPlayService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 商业 SM2 License（Web端仅支持导入厂商独立工具签发的 .lic 文件）+ 第三方开放平台 OpenAPI 接口
 */
@RestController
@RequiredArgsConstructor
public class LicenseAndOpenApiController {

    private final LicenseService licenseService;
    private final SysOpenAppMapper openAppMapper;
    private final GbDeviceChannelMapper channelMapper;
    private final StreamPlayService streamPlayService;

    // ==================== 1. 国密 SM2 商业 License（仅查询指纹状态 + 导入离线 .lic） ====================

    @GetMapping("/api/v1/license/status")
    public ApiResult<Map<String, Object>> getLicenseStatus() {
        return ApiResult.ok(licenseService.getCurrentLicenseStatus());
    }

    /**
     * 通过粘贴 .lic 文本导入离线授权（严格使用服务端内置固化 SM2 公钥验签）
     */
    @RequirePermission("license:manage")
    @PostMapping("/api/v1/license/import-text")
    public ApiResult<Map<String, Object>> importLicenseText(@RequestBody LicenseImportRequest req) {
        return ApiResult.ok(licenseService.importLicenseContent(req.getLicenseContent()));
    }

    /**
     * 通过上传 .lic 文件导入离线授权
     */
    @RequirePermission("license:manage")
    @PostMapping("/api/v1/license/import-file")
    public ApiResult<Map<String, Object>> importLicenseFile(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "请选择有效的 .lic 授权文件");
        }
        try {
            String content = new String(file.getBytes(), StandardCharsets.UTF_8);
            return ApiResult.ok(licenseService.importLicenseContent(content));
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(400, "读取 .lic 文件失败: " + e.getMessage(), e);
        }
    }

    // ==================== 2. 开放平台第三方应用管理 ====================

    @RequirePermission("openapi:manage")
    @GetMapping("/api/v1/open-apps")
    public ApiResult<List<SysOpenApp>> listOpenApps() {
        return ApiResult.ok(openAppMapper.selectList(new LambdaQueryWrapper<SysOpenApp>()
                .orderByDesc(SysOpenApp::getCreateTime)));
    }

    @RequirePermission("openapi:manage")
    @PostMapping("/api/v1/open-apps")
    public ApiResult<SysOpenApp> saveOpenApp(@RequestBody SysOpenApp req) {
        licenseService.assertModuleEnabled("OPENAPI");
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getId() == null) {
            req.setAppKey("gbapp_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
            req.setAppSecret(DigestAuthHelper.generateNonce());
            req.setEnabled(1);
            req.setDeleted(0);
            req.setCreateTime(now);
            openAppMapper.insert(req);
        } else {
            openAppMapper.updateById(req);
        }
        return ApiResult.ok(req);
    }

    @RequirePermission("openapi:manage")
    @DeleteMapping("/api/v1/open-apps/{id}")
    public ApiResult<Void> deleteOpenApp(@PathVariable Long id) {
        openAppMapper.deleteById(id);
        return ApiResult.ok();
    }

    @RequirePermission("openapi:manage")
    @PostMapping("/api/v1/open-apps/embed-url")
    public ApiResult<Map<String, String>> generateEmbedUrl(@RequestParam String appKey,
                                                           @RequestParam String deviceId,
                                                           @RequestParam String channelId) {
        licenseService.assertModuleEnabled("OPENAPI");
        SysOpenApp app = requireValidOpenApp(appKey);
        long ts = Instant.now().getEpochSecond();
        String sign = DigestAuthHelper.sm3Hex(app.getAppKey() + ":" + ts + ":" + app.getAppSecret());
        String relativePath = String.format("/embed/player?deviceId=%s&channelId=%s&appKey=%s&ts=%d&sign=%s",
                deviceId, channelId, app.getAppKey(), ts, sign);
        return ApiResult.ok(Map.of(
                "embedPath", relativePath,
                "iframeHtml", "<iframe src=\"" + relativePath + "\" width=\"640\" height=\"360\" frameborder=\"0\" allowfullscreen></iframe>"
        ));
    }

    // ==================== 3. 对外第三方 OpenAPI（SM3 签名校验） ====================

    @GetMapping("/openapi/v1/channels")
    public ApiResult<List<GbDeviceChannel>> openListChannels(@RequestHeader("X-App-Key") String appKey,
                                                             @RequestHeader("X-Timestamp") long ts,
                                                             @RequestHeader("X-Sign") String sign) {
        licenseService.assertModuleEnabled("OPENAPI");
        SysOpenApp app = verifyOpenApiSignature(appKey, ts, sign);
        TenantContextHolder.setTenantId(app.getTenantId() != null ? app.getTenantId() : 1L);
        try {
            return ApiResult.ok(channelMapper.selectList(new LambdaQueryWrapper<GbDeviceChannel>()
                    .orderByDesc(GbDeviceChannel::getOnlineStatus)));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @PostMapping("/openapi/v1/play/{deviceId}/{channelId}")
    public DeferredResult<ApiResult<PlayUrlResult>> openPlay(@RequestParam String appKey,
                                                             @RequestParam long ts,
                                                             @RequestParam String sign,
                                                             @PathVariable String deviceId,
                                                             @PathVariable String channelId) {
        licenseService.assertModuleEnabled("OPENAPI");
        SysOpenApp app = verifyOpenApiSignature(appKey, ts, sign);
        DeferredResult<ApiResult<PlayUrlResult>> deferred = new DeferredResult<>(
                15_000L, ApiResult.fail(504, "等待设备推流超时"));
        TenantContextHolder.setTenantId(app.getTenantId() != null ? app.getTenantId() : 1L);
        try {
            streamPlayService.startLivePlay(deviceId, channelId, 0).whenComplete((res, ex) -> {
                if (ex != null) {
                    deferred.setResult(ApiResult.fail(500, ex.getMessage()));
                } else {
                    deferred.setResult(ApiResult.ok(res));
                }
            });
        } finally {
            TenantContextHolder.clear();
        }
        return deferred;
    }

    private SysOpenApp requireValidOpenApp(String appKey) {
        SysOpenApp app = openAppMapper.selectOne(new LambdaQueryWrapper<SysOpenApp>()
                .eq(SysOpenApp::getAppKey, appKey)
                .eq(SysOpenApp::getEnabled, 1));
        if (app == null) {
            throw new BizException(401, "无效或已禁用的 OpenAPI AppKey");
        }
        if (app.getExpireTime() != null && app.getExpireTime().isBefore(LocalDateTime.now())) {
            throw new BizException(401, "OpenAPI AppKey 已过期");
        }
        return app;
    }

    private SysOpenApp verifyOpenApiSignature(String appKey, long ts, String sign) {
        if (Math.abs(Instant.now().getEpochSecond() - ts) > 3600) {
            throw new BizException(401, "OpenAPI 签名时间戳已过期");
        }
        SysOpenApp app = requireValidOpenApp(appKey);
        String expected = DigestAuthHelper.sm3Hex(app.getAppKey() + ":" + ts + ":" + app.getAppSecret());
        if (!expected.equalsIgnoreCase(sign)) {
            throw new BizException(401, "OpenAPI SM3 签名校验不通过");
        }
        return app;
    }

    @Data
    public static class LicenseImportRequest {
        private String licenseContent;
    }
}
