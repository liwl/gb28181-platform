package com.gb28181.sdk.driver;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.domain.entity.GbSdkDevice;
import com.gb28181.sdk.model.SdkDiscoveryResult;
import com.gb28181.sdk.model.VendorDriverDescriptor;
import com.gb28181.sdk.spi.VendorSdkDriver;
import com.gb28181.sdk.util.DigestHttpClientHelper;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 通用 RTSP / 第三方摄像头兼容驱动：
 * 适用于宇视、天地伟业、华为、ONVIF 或任意标准 RTSP 推流源的快速接入与转国标级联。
 */
@Component
public class GenericRtspDriver implements VendorSdkDriver {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public VendorDriverDescriptor descriptor() {
        return VendorDriverDescriptor.builder()
                .vendorCode("RTSP_GENERIC")
                .vendorName("通用 RTSP / 第三方兼容")
                .defaultManagePort(80)
                .defaultRtspPort(554)
                .supportedAccessModes(List.of("PROTOCOL_HTTP_RTSP"))
                .capabilities(List.of("LIVE"))
                .description("支持在扩展配置中指定自定义 RTSP 地址（如 {\"rtspUrl\":\"rtsp://...\"}），快速接入任意第三方摄像头")
                .build();
    }

    @Override
    public SdkDiscoveryResult probeAndDiscover(GbSdkDevice device) {
        int port = device.getRtspPort() != null ? device.getRtspPort() : 554;
        boolean ok = DigestHttpClientHelper.isTcpPortReachable(device.getHostIp(), port, 3000);
        return SdkDiscoveryResult.builder()
                .online(ok)
                .manufacturer("Generic-RTSP")
                .channels(List.of(SdkDiscoveryResult.SdkDiscoveredChannel.builder()
                        .channelNo(1)
                        .channelName(device.getDeviceName() + "-主通道")
                        .online(ok)
                        .ptzSupported(false)
                        .build()))
                .message(ok ? "RTSP 端口连通正常" : "RTSP 端口不可达: " + device.getHostIp() + ":" + port)
                .build();
    }

    @Override
    public String buildRtspUrl(GbSdkDevice device, int channelNo, int streamType) {
        if (device.getExtConfig() != null && !device.getExtConfig().isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(device.getExtConfig());
                String customUrl = node.path("rtspUrl").asText();
                if (customUrl != null && !customUrl.isBlank()) {
                    return customUrl;
                }
            } catch (Exception ignored) {
                // fallback
            }
        }
        int port = device.getRtspPort() != null ? device.getRtspPort() : 554;
        String auth = (device.getUsername() != null && !device.getUsername().isBlank())
                ? DigestHttpClientHelper.urlEncodeCredential(device.getUsername()) + ":"
                + DigestHttpClientHelper.urlEncodeCredential(device.getPassword()) + "@"
                : "";
        return String.format("rtsp://%s%s:%d/live/ch%d", auth, device.getHostIp(), port, Math.max(1, channelNo));
    }

    @Override
    public void ptzControl(GbSdkDevice device, int channelNo, String action, int speed) {
        throw new BizException(400, "通用 RTSP 驱动不支持云台控制，请使用对应厂商 SDK 驱动");
    }

    @Override
    public void presetControl(GbSdkDevice device, int channelNo, String action, int presetIndex) {
        throw new BizException(400, "通用 RTSP 驱动不支持预置位控制");
    }

    @Override
    public byte[] captureSnapshot(GbSdkDevice device, int channelNo) {
        return null;
    }
}
