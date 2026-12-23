package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gb28181.common.enums.AuthAlgorithm;
import com.gb28181.common.enums.GbVersion;
import com.gb28181.common.enums.StreamMode;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.entity.GbDeviceChannel;
import com.gb28181.domain.entity.GbSdkDevice;
import com.gb28181.domain.mapper.GbDeviceChannelMapper;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.domain.mapper.GbSdkDeviceMapper;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.TenantQuotaService;
import com.gb28181.sip.service.SipCommandSender;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 设备与通道管理接口
 */
@RestController
@RequestMapping("/api/v1/devices")
@RequiredArgsConstructor
public class DeviceManagementController {

    private final GbDeviceMapper deviceMapper;
    private final GbDeviceChannelMapper channelMapper;
    private final GbSdkDeviceMapper sdkDeviceMapper;
    private final TenantQuotaService tenantQuotaService;
    private final SipCommandSender sipCommandSender;

    @GetMapping
    public ApiResult<Page<GbDevice>> pageDevices(@RequestParam(defaultValue = "1") long pageNum,
                                                 @RequestParam(defaultValue = "20") long pageSize,
                                                 @RequestParam(required = false) Integer onlineStatus,
                                                 @RequestParam(required = false) String deviceType,
                                                 @RequestParam(required = false) String keyword) {
        LambdaQueryWrapper<GbDevice> wrapper = new LambdaQueryWrapper<>();
        if (onlineStatus != null) {
            wrapper.eq(GbDevice::getOnlineStatus, onlineStatus);
        }
        if (deviceType != null && !deviceType.isBlank()) {
            wrapper.eq(GbDevice::getDeviceType, deviceType.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(GbDevice::getDeviceId, keyword)
                    .or().like(GbDevice::getDeviceName, keyword));
        }
        wrapper.orderByDesc(GbDevice::getOnlineStatus, GbDevice::getUpdateTime);
        return ApiResult.ok(deviceMapper.selectPage(new Page<>(pageNum, pageSize), wrapper));
    }

    /**
     * 查询所有设备与下级平台的扁平通道清单（供目录编排与上级授权选择器使用）
     */
    @GetMapping("/all-channels")
    public ApiResult<List<Map<String, Object>>> listAllChannels(@RequestParam(required = false) String keyword) {
        Map<String, GbDevice> devMap = deviceMapper.selectList(null).stream()
                .collect(Collectors.toMap(GbDevice::getDeviceId, d -> d, (a, b) -> a));
        Map<String, GbSdkDevice> sdkDevMap = sdkDeviceMapper.selectList(null).stream()
                .filter(s -> s.getGbVirtualDeviceId() != null)
                .collect(Collectors.toMap(GbSdkDevice::getGbVirtualDeviceId, s -> s, (a, b) -> a));
        LambdaQueryWrapper<GbDeviceChannel> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(GbDeviceChannel::getChannelId, keyword)
                    .or().like(GbDeviceChannel::getChannelName, keyword)
                    .or().like(GbDeviceChannel::getDeviceId, keyword));
        }
        wrapper.orderByDesc(GbDeviceChannel::getOnlineStatus).orderByAsc(GbDeviceChannel::getDeviceId, GbDeviceChannel::getChannelId);
        List<Map<String, Object>> result = channelMapper.selectList(wrapper).stream().map(ch -> {
            GbDevice dev = devMap.get(ch.getDeviceId());
            GbSdkDevice sdkDev = sdkDevMap.get(ch.getDeviceId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("deviceId", ch.getDeviceId());
            row.put("deviceName", dev != null ? dev.getDeviceName()
                    : (sdkDev != null ? "[SDK-" + sdkDev.getVendorCode() + "] " + sdkDev.getDeviceName() : ch.getDeviceId()));
            row.put("deviceType", dev != null ? dev.getDeviceType() : (sdkDev != null ? "SDK" : "IPC"));
            row.put("channelId", ch.getChannelId());
            row.put("channelName", ch.getChannelName());
            row.put("onlineStatus", ch.getOnlineStatus());
            row.put("ptzType", ch.getPtzType());
            return row;
        }).toList();
        return ApiResult.ok(result);
    }

    /**
     * 预配置或修改设备的国标版本 (2016/2022)、认证算法 (MD5/SM3)、推流模式及字符集
     */
    @RequirePermission("device:manage")
    @PutMapping("/{deviceId}/config")
    public ApiResult<GbDevice> updateDeviceConfig(@PathVariable String deviceId,
                                                  @RequestBody DeviceConfigRequest req) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        LocalDateTime now = LocalDateTime.now();
        boolean isNew = (device == null);
        if (isNew) {
            tenantQuotaService.assertDeviceQuota();
            device = new GbDevice();
            device.setDeviceId(deviceId);
            device.setOnlineStatus(0);
            device.setCreateTime(now);
        }
        if (req.getDeviceName() != null) {
            device.setDeviceName(req.getDeviceName());
        }
        if (req.getDeviceType() != null && !req.getDeviceType().isBlank()) {
            device.setDeviceType(req.getDeviceType().trim().toUpperCase());
        } else if (device.getDeviceType() == null || device.getDeviceType().isBlank()) {
            device.setDeviceType("IPC");
        }
        if (req.getSubscribeCycle() != null) {
            device.setSubscribeCycle(req.getSubscribeCycle());
        }
        if (req.getGbVersion() != null) {
            GbVersion v = GbVersion.fromCode(req.getGbVersion());
            device.setGbVersion(v.getCode());
            if (req.getCharset() == null) {
                device.setCharset(v.getDefaultCharset());
            }
        }
        if (req.getAuthAlgorithm() != null) {
            device.setAuthAlgorithm(AuthAlgorithm.fromString(req.getAuthAlgorithm()).name());
        }
        if (req.getStreamMode() != null) {
            device.setStreamMode(StreamMode.fromString(req.getStreamMode()).name());
        }
        if (req.getCharset() != null) {
            device.setCharset(req.getCharset());
        }
        if (req.getRegisterPassword() != null) {
            device.setRegisterPassword(req.getRegisterPassword());
        }
        if (req.getMediaServerId() != null) {
            device.setMediaServerId(req.getMediaServerId());
        }
        device.setUpdateTime(now);
        if (isNew) {
            deviceMapper.insert(device);
        } else {
            deviceMapper.updateById(device);
        }
        return ApiResult.ok(device);
    }

    /**
     * 获取设备-通道树形目录（供实时预览与回放左侧监控树一次加载）
     */
    @GetMapping("/tree")
    public ApiResult<List<Map<String, Object>>> getDeviceChannelTree() {
        List<GbDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<GbDevice>()
                .orderByDesc(GbDevice::getOnlineStatus)
                .orderByAsc(GbDevice::getDeviceId));
        List<GbDeviceChannel> allChannels = channelMapper.selectList(new LambdaQueryWrapper<GbDeviceChannel>()
                .orderByAsc(GbDeviceChannel::getChannelId));
        Map<String, List<GbDeviceChannel>> grouped = allChannels.stream()
                .collect(Collectors.groupingBy(GbDeviceChannel::getDeviceId));

        List<Map<String, Object>> tree = devices.stream().map(dev -> {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("deviceId", dev.getDeviceId());
            node.put("deviceName", dev.getDeviceName());
            node.put("gbVersion", dev.getGbVersion());
            node.put("onlineStatus", dev.getOnlineStatus());
            node.put("streamMode", dev.getStreamMode());
            node.put("channels", grouped.getOrDefault(dev.getDeviceId(), List.of()));
            return node;
        }).toList();
        return ApiResult.ok(tree);
    }

    /**
     * 设备远程重启 (TeleBoot)
     */
    @RequirePermission("device:manage")
    @PostMapping("/{deviceId}/reboot")
    public ApiResult<Void> rebootDevice(@PathVariable String deviceId) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        if (device == null || device.getOnlineStatus() == null || device.getOnlineStatus() != 1) {
            throw new BizException(409, "设备不存在或当前不在线");
        }
        sipCommandSender.sendTeleBoot(device);
        return ApiResult.ok();
    }

    /**
     * 下发 Catalog 目录订阅 (SIP SUBSCRIBE)，支持下级平台通道变更实时 NOTIFY 增量同步
     */
    @RequirePermission("device:manage")
    @PostMapping("/{deviceId}/subscribe-catalog")
    public ApiResult<Void> subscribeCatalog(@PathVariable String deviceId,
                                            @RequestParam(defaultValue = "3600") int expires) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        if (device == null || device.getOnlineStatus() == null || device.getOnlineStatus() != 1) {
            throw new BizException(409, "设备或下级平台当前不在线");
        }
        device.setSubscribeCycle(expires);
        device.setUpdateTime(LocalDateTime.now());
        deviceMapper.updateById(device);
        sipCommandSender.subscribeCatalog(device, expires);
        return ApiResult.ok();
    }

    /**
     * 手动触发设备通道目录 (Catalog) 同步
     */
    @RequirePermission("device:manage")
    @PostMapping("/{deviceId}/sync-catalog")
    public ApiResult<Void> syncCatalog(@PathVariable String deviceId) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        if (device == null || device.getOnlineStatus() == null || device.getOnlineStatus() != 1) {
            throw new BizException(409, "设备不存在或当前不在线");
        }
        sipCommandSender.queryCatalog(device);
        return ApiResult.ok();
    }

    /**
     * 查询设备下所有通道列表
     */
    @GetMapping("/{deviceId}/channels")
    public ApiResult<List<GbDeviceChannel>> listChannels(@PathVariable String deviceId) {
        List<GbDeviceChannel> channels = channelMapper.selectList(new LambdaQueryWrapper<GbDeviceChannel>()
                .eq(GbDeviceChannel::getDeviceId, deviceId)
                .orderByAsc(GbDeviceChannel::getChannelId));
        return ApiResult.ok(channels);
    }

    @RequirePermission("device:manage")
    @DeleteMapping("/{deviceId}")
    public ApiResult<Void> deleteDevice(@PathVariable String deviceId) {
        channelMapper.delete(new LambdaQueryWrapper<GbDeviceChannel>().eq(GbDeviceChannel::getDeviceId, deviceId));
        deviceMapper.delete(new LambdaQueryWrapper<GbDevice>().eq(GbDevice::getDeviceId, deviceId));
        return ApiResult.ok();
    }

    @Data
    public static class DeviceConfigRequest {
        private String deviceName;
        private String deviceType;
        private Integer subscribeCycle;
        private String gbVersion;
        private String authAlgorithm;
        private String streamMode;
        private String charset;
        private String registerPassword;
        private String mediaServerId;
    }
}
