package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbSdkDevice;
import com.gb28181.domain.mapper.GbSdkDeviceMapper;
import com.gb28181.media.model.PlayUrlResult;
import com.gb28181.sdk.model.SdkDiscoveryResult;
import com.gb28181.sdk.model.VendorDriverDescriptor;
import com.gb28181.sdk.registry.VendorSdkDriverRegistry;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.LicenseService;
import com.gb28181.server.service.SdkDeviceService;
import com.gb28181.server.service.TenantQuotaService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 多厂商 SDK / 私有协议设备接入管理、预览与控制接口
 */
@RestController
@RequestMapping("/api/v1/sdk-devices")
@RequiredArgsConstructor
public class SdkDeviceController {

    private final GbSdkDeviceMapper sdkDeviceMapper;
    private final VendorSdkDriverRegistry driverRegistry;
    private final SdkDeviceService sdkDeviceService;
    private final LicenseService licenseService;
    private final TenantQuotaService tenantQuotaService;

    /**
     * 动态获取平台已注册的全部厂商接入驱动列表
     */
    @GetMapping("/drivers")
    public ApiResult<List<VendorDriverDescriptor>> listDrivers() {
        return ApiResult.ok(driverRegistry.listDescriptors());
    }

    @GetMapping
    public ApiResult<List<GbSdkDevice>> listDevices(@RequestParam(required = false) String vendorCode,
                                                    @RequestParam(required = false) String keyword) {
        LambdaQueryWrapper<GbSdkDevice> wrapper = new LambdaQueryWrapper<>();
        if (vendorCode != null && !vendorCode.isBlank()) {
            wrapper.eq(GbSdkDevice::getVendorCode, vendorCode.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(GbSdkDevice::getDeviceName, keyword)
                    .or().like(GbSdkDevice::getHostIp, keyword));
        }
        wrapper.orderByDesc(GbSdkDevice::getOnlineStatus, GbSdkDevice::getUpdateTime);
        List<GbSdkDevice> list = sdkDeviceMapper.selectList(wrapper);
        // 列表返回脱敏密码
        list.forEach(d -> d.setPassword(null));
        return ApiResult.ok(list);
    }

    @RequirePermission("device:manage")
    @PostMapping
    public ApiResult<GbSdkDevice> saveDevice(@RequestBody GbSdkDevice req) {
        licenseService.assertModuleEnabled("SDK");
        if (req.getId() == null) {
            licenseService.assertChannelQuota();
            tenantQuotaService.assertDeviceQuota();
        }
        GbSdkDevice saved = sdkDeviceService.saveOrUpdate(req);
        saved.setPassword(null);
        return ApiResult.ok(saved);
    }

    @RequirePermission("device:manage")
    @DeleteMapping("/{id}")
    public ApiResult<Void> deleteDevice(@PathVariable Long id) {
        sdkDeviceService.deleteDevice(id);
        return ApiResult.ok();
    }

    /**
     * 连通探测并自动同步通道到国标虚拟目录（打通 SDK 转国标编排与推送）
     */
    @RequirePermission("device:manage")
    @PostMapping("/{id}/probe")
    public ApiResult<SdkDiscoveryResult> probeDevice(@PathVariable Long id) {
        licenseService.assertModuleEnabled("SDK");
        return ApiResult.ok(sdkDeviceService.probeAndSyncChannels(id));
    }

    /**
     * 发起 SDK 设备通道实时预览（走 ZLM 拉流代理，返回统一 WebRTC/FLV/HLS 地址）
     */
    @RequirePermission("video:live")
    @PostMapping("/{id}/play")
    public ApiResult<PlayUrlResult> playChannel(@PathVariable Long id,
                                                @RequestParam(defaultValue = "1") int channelNo,
                                                @RequestParam(defaultValue = "0") int streamType) {
        licenseService.assertModuleEnabled("SDK");
        return ApiResult.ok(sdkDeviceService.startProxyPlay(id, channelNo, streamType));
    }

    @RequirePermission("video:live")
    @PostMapping("/stop/{streamId}")
    public ApiResult<Void> stopProxy(@PathVariable String streamId) {
        sdkDeviceService.stopProxyPlay(streamId);
        return ApiResult.ok();
    }

    @RequirePermission("video:ptz")
    @PostMapping("/{id}/ptz")
    public ApiResult<Void> ptzControl(@PathVariable Long id,
                                      @RequestParam(defaultValue = "1") int channelNo,
                                      @RequestParam String action,
                                      @RequestParam(defaultValue = "128") int speed) {
        sdkDeviceService.ptzControl(id, channelNo, action, speed);
        return ApiResult.ok();
    }

    @RequirePermission("video:ptz")
    @PostMapping("/{id}/preset")
    public ApiResult<Void> presetControl(@PathVariable Long id,
                                         @RequestParam(defaultValue = "1") int channelNo,
                                         @RequestParam String action,
                                         @RequestParam int presetIndex) {
        sdkDeviceService.presetControl(id, channelNo, action, presetIndex);
        return ApiResult.ok();
    }
}
