package com.gb28181.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.domain.entity.GbDeviceChannel;
import com.gb28181.domain.entity.GbMediaServer;
import com.gb28181.domain.entity.GbSdkDevice;
import com.gb28181.domain.mapper.GbDeviceChannelMapper;
import com.gb28181.domain.mapper.GbSdkDeviceMapper;
import com.gb28181.media.client.ZlmRestClient;
import com.gb28181.media.model.PlayUrlResult;
import com.gb28181.media.service.MediaNodeService;
import com.gb28181.sdk.model.SdkDiscoveryResult;
import com.gb28181.sdk.registry.VendorSdkDriverRegistry;
import com.gb28181.sdk.spi.VendorSdkDriver;
import com.gb28181.sip.config.SipProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 多厂商 SDK 设备管理与拉流代理编排服务：
 * 支持连通探测、自动同步虚拟国标通道（实现 SDK 转国标编排与级联推送）、ZLM 拉流预览与 PTZ 云台控制。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SdkDeviceService {

    private static final String PROXY_APP = "proxy";

    private final GbSdkDeviceMapper sdkDeviceMapper;
    private final GbDeviceChannelMapper channelMapper;
    private final VendorSdkDriverRegistry driverRegistry;
    private final MediaNodeService mediaNodeService;
    private final ZlmRestClient zlmRestClient;
    private final SipProperties sipProperties;

    private final ConcurrentHashMap<String, String> activeProxyKeyMap = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> activeProxyServerMap = new ConcurrentHashMap<>();

    public GbSdkDevice saveOrUpdate(GbSdkDevice req) {
        driverRegistry.getDriver(req.getVendorCode());
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getAccessMode() == null || req.getAccessMode().isBlank()) {
            req.setAccessMode("PROTOCOL_HTTP_RTSP");
        }
        if (req.getChannelCount() == null || req.getChannelCount() < 1) {
            req.setChannelCount(1);
        }
        if (req.getId() == null) {
            if (req.getGbVirtualDeviceId() == null || req.getGbVirtualDeviceId().isBlank()) {
                req.setGbVirtualDeviceId(generateVirtualGbId("132"));
            }
            req.setOnlineStatus(0);
            req.setCreateTime(now);
            sdkDeviceMapper.insert(req);
        } else {
            GbSdkDevice existing = sdkDeviceMapper.selectById(req.getId());
            if (existing == null) {
                throw new BizException(404, "SDK 设备不存在");
            }
            if (req.getGbVirtualDeviceId() == null || req.getGbVirtualDeviceId().isBlank()) {
                req.setGbVirtualDeviceId(existing.getGbVirtualDeviceId() != null
                        ? existing.getGbVirtualDeviceId()
                        : generateVirtualGbId("132"));
            }
            if (req.getPassword() == null || req.getPassword().isBlank()) {
                req.setPassword(existing.getPassword());
            }
            req.setCreateTime(existing.getCreateTime());
            sdkDeviceMapper.updateById(req);
        }
        return req;
    }

    public void deleteDevice(Long id) {
        GbSdkDevice device = sdkDeviceMapper.selectById(id);
        if (device != null && device.getGbVirtualDeviceId() != null) {
            channelMapper.delete(new LambdaQueryWrapper<GbDeviceChannel>()
                    .eq(GbDeviceChannel::getDeviceId, device.getGbVirtualDeviceId()));
        }
        sdkDeviceMapper.deleteById(id);
    }

    /**
     * 探测设备连通性并将发现的通道同步到 gb_device_channel（供目录编排与上级级联共享）
     */
    public SdkDiscoveryResult probeAndSyncChannels(Long id) {
        GbSdkDevice device = requireDevice(id);
        VendorSdkDriver driver = driverRegistry.getDriver(device.getVendorCode());
        SdkDiscoveryResult result = driver.probeAndDiscover(device);

        LocalDateTime now = LocalDateTime.now();
        device.setOnlineStatus(result.isOnline() ? 1 : 0);
        device.setLastError(result.isOnline() ? null : result.getMessage());
        device.setLastCheckTime(now);
        if (result.getChannels() != null && !result.getChannels().isEmpty()) {
            device.setChannelCount(result.getChannels().size());
        }
        if (device.getGbVirtualDeviceId() == null || device.getGbVirtualDeviceId().isBlank()) {
            device.setGbVirtualDeviceId(generateVirtualGbId("132"));
        }
        device.setUpdateTime(now);
        sdkDeviceMapper.updateById(device);

        // 同步生成虚拟国标通道，打通目录编排、统一预览与国标级联推送
        if (result.isOnline() && result.getChannels() != null) {
            String virtualDevId = device.getGbVirtualDeviceId();
            String prefix14 = virtualDevId.length() >= 14 ? virtualDevId.substring(0, 14) : "34020000001310";
            for (SdkDiscoveryResult.SdkDiscoveredChannel ch : result.getChannels()) {
                String virtualChannelId = prefix14 + String.format("%06d", ch.getChannelNo());
                GbDeviceChannel entity = channelMapper.selectOne(new LambdaQueryWrapper<GbDeviceChannel>()
                        .eq(GbDeviceChannel::getDeviceId, virtualDevId)
                        .eq(GbDeviceChannel::getChannelId, virtualChannelId));
                boolean isNew = (entity == null);
                if (isNew) {
                    entity = new GbDeviceChannel();
                    entity.setDeviceId(virtualDevId);
                    entity.setChannelId(virtualChannelId);
                    entity.setCreateTime(now);
                }
                entity.setChannelName(ch.getChannelName());
                entity.setManufacturer(result.getManufacturer());
                entity.setModel(result.getModel());
                entity.setPtzType(ch.isPtzSupported() ? 1 : 3);
                entity.setOnlineStatus(ch.isOnline() ? 1 : 0);
                entity.setHasAudio(1);
                entity.setExtAttrs("{\"source\":\"SDK\",\"sdkDeviceId\":\"" + device.getId()
                        + "\",\"channelNo\":" + ch.getChannelNo() + "}");
                entity.setUpdateTime(now);
                if (isNew) {
                    channelMapper.insert(entity);
                } else {
                    channelMapper.updateById(entity);
                }
            }
        }
        return result;
    }

    /**
     * 通过 ZLM 拉流代理播放 SDK 设备指定通道（统一返回 WebRTC/FLV/HLS/RTSP 签名播放地址）
     */
    public PlayUrlResult startProxyPlay(Long sdkDeviceId, int channelNo, int streamType) {
        GbSdkDevice device = requireDevice(sdkDeviceId);
        VendorSdkDriver driver = driverRegistry.getDriver(device.getVendorCode());
        String rtspUrl = driver.buildRtspUrl(device, channelNo, streamType);
        GbMediaServer node = mediaNodeService.selectNode(device.getMediaServerId());
        String streamId = "sdk_" + device.getId() + "_ch" + Math.max(1, channelNo) + "_s" + streamType;

        if (!zlmRestClient.isStreamOnline(node, PROXY_APP, streamId)) {
            String key = zlmRestClient.addStreamProxy(node, PROXY_APP, streamId, rtspUrl);
            activeProxyKeyMap.put(streamId, key);
            activeProxyServerMap.put(streamId, node.getServerId());
        }
        return mediaNodeService.buildPlayUrls(node, PROXY_APP, streamId, "");
    }

    /**
     * 通过虚拟国标设备 ID 与通道编码拉流（支持在目录编排预览或上级国标级联点播时无缝代理 SDK 流）
     */
    public PlayUrlResult tryStartPlayByVirtualGbId(String virtualDeviceId, String virtualChannelId, Integer streamType) {
        GbSdkDevice sdkDevice = sdkDeviceMapper.selectOne(new LambdaQueryWrapper<GbSdkDevice>()
                .eq(GbSdkDevice::getGbVirtualDeviceId, virtualDeviceId));
        if (sdkDevice == null) {
            return null;
        }
        int channelNo = 1;
        if (virtualChannelId != null && virtualChannelId.length() >= 6) {
            try {
                channelNo = Math.max(1, Integer.parseInt(virtualChannelId.substring(virtualChannelId.length() - 6)));
            } catch (NumberFormatException ignored) {
                channelNo = 1;
            }
        }
        return startProxyPlay(sdkDevice.getId(), channelNo, streamType != null ? streamType : 0);
    }

    public void stopProxyPlay(String streamId) {
        String key = activeProxyKeyMap.remove(streamId);
        String serverId = activeProxyServerMap.remove(streamId);
        if (key != null && serverId != null) {
            GbMediaServer node = mediaNodeService.findByServerId(serverId);
            zlmRestClient.delStreamProxy(node, key);
        }
    }

    public void ptzControl(Long sdkDeviceId, int channelNo, String action, int speed) {
        GbSdkDevice device = requireDevice(sdkDeviceId);
        VendorSdkDriver driver = driverRegistry.getDriver(device.getVendorCode());
        driver.ptzControl(device, channelNo, action, speed);
    }

    public void presetControl(Long sdkDeviceId, int channelNo, String action, int presetIndex) {
        GbSdkDevice device = requireDevice(sdkDeviceId);
        VendorSdkDriver driver = driverRegistry.getDriver(device.getVendorCode());
        driver.presetControl(device, channelNo, action, presetIndex);
    }

    private GbSdkDevice requireDevice(Long id) {
        GbSdkDevice device = sdkDeviceMapper.selectById(id);
        if (device == null) {
            throw new BizException(404, "SDK 设备不存在: " + id);
        }
        return device;
    }

    private String generateVirtualGbId(String typeCode) {
        String domain = sipProperties.getDomain();
        String prefix10 = (domain != null && domain.length() >= 10)
                ? domain.substring(0, 10)
                : "3402000000";
        int seq = ThreadLocalRandom.current().nextInt(100000, 999999);
        return prefix10 + typeCode + "9" + seq;
    }
}
