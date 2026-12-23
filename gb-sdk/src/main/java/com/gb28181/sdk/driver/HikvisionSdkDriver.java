package com.gb28181.sdk.driver;

import com.gb28181.common.exception.BizException;
import com.gb28181.common.util.GbXmlUtils;
import com.gb28181.domain.entity.GbSdkDevice;
import com.gb28181.sdk.model.SdkDiscoveryResult;
import com.gb28181.sdk.model.VendorDriverDescriptor;
import com.gb28181.sdk.spi.NativeSdkBridge;
import com.gb28181.sdk.spi.VendorSdkDriver;
import com.gb28181.sdk.util.DigestHttpClientHelper;
import lombok.extern.slf4j.Slf4j;
import org.dom4j.Document;
import org.dom4j.Element;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 海康威视 (Hikvision) 接入驱动：
 * <ul>
 *     <li>PROTOCOL_HTTP_RTSP 模式：基于标准海康 ISAPI (HTTP Digest) + RTSP (/Streaming/Channels/{ch}01|02)，全信创架构零原生库依赖</li>
 *     <li>NATIVE_JNA_SDK 模式：自动委托给可选注入的 HCNetSDK {@link NativeSdkBridge}</li>
 * </ul>
 */
@Slf4j
@Component
public class HikvisionSdkDriver implements VendorSdkDriver {

    private final NativeSdkBridge nativeBridge;

    public HikvisionSdkDriver(ObjectProvider<List<NativeSdkBridge>> bridgesProvider) {
        List<NativeSdkBridge> all = bridgesProvider.getIfAvailable(List::of);
        this.nativeBridge = all.stream()
                .filter(b -> "HIKVISION".equalsIgnoreCase(b.vendorCode()))
                .findFirst()
                .orElse(null);
    }

    @Override
    public VendorDriverDescriptor descriptor() {
        return VendorDriverDescriptor.builder()
                .vendorCode("HIKVISION")
                .vendorName("海康威视 (Hikvision)")
                .defaultManagePort(80)
                .defaultRtspPort(554)
                .supportedAccessModes(List.of("PROTOCOL_HTTP_RTSP", "NATIVE_JNA_SDK"))
                .capabilities(List.of("LIVE", "PTZ", "PRESET", "SNAPSHOT", "DISCOVERY"))
                .description("支持海康 IPC/NVR 的 ISAPI + RTSP 轻量直连（信创推荐），并预留 HCNetSDK (8000端口) Native 桥接扩展点")
                .build();
    }

    @Override
    public SdkDiscoveryResult probeAndDiscover(GbSdkDevice device) {
        int port = device.getManagePort() != null ? device.getManagePort() : 80;
        String baseUrl = String.format("http://%s:%d", device.getHostIp(), port);

        try {
            HttpResponse<byte[]> infoResp = DigestHttpClientHelper.sendWithAuth(
                    "GET", baseUrl + "/ISAPI/System/deviceInfo",
                    device.getUsername(), device.getPassword(), null, null);
            if (infoResp.statusCode() == 200) {
                Document doc = GbXmlUtils.parse(infoResp.body(), "UTF-8");
                Element root = doc.getRootElement();
                String model = GbXmlUtils.getText(root, "model");
                String serial = GbXmlUtils.getText(root, "serialNumber");
                String firmware = GbXmlUtils.getText(root, "firmwareVersion");
                List<SdkDiscoveryResult.SdkDiscoveredChannel> channels = discoverChannels(device, baseUrl);
                return SdkDiscoveryResult.builder()
                        .online(true)
                        .manufacturer("Hikvision")
                        .model(model)
                        .serialNumber(serial)
                        .firmware(firmware)
                        .channels(channels)
                        .message("海康 ISAPI 连通并探测成功")
                        .build();
            }
            if (infoResp.statusCode() == 401) {
                return SdkDiscoveryResult.builder()
                        .online(false)
                        .manufacturer("Hikvision")
                        .message("海康设备鉴权失败 (401)，请检查用户名/密码或是否开启 ISAPI")
                        .build();
            }
        } catch (Exception e) {
            log.debug("海康 ISAPI 探测失败，降级检测 RTSP 端口连通性: ip={}, err={}", device.getHostIp(), e.getMessage());
        }

        // 兜底：若设备未开启 HTTP ISAPI（如仅开放 554/8000），检测 RTSP 端口连通性并按配置通道数生成
        int rtspPort = device.getRtspPort() != null ? device.getRtspPort() : 554;
        boolean rtspReachable = DigestHttpClientHelper.isTcpPortReachable(device.getHostIp(), rtspPort, 3000);
        if (rtspReachable) {
            return SdkDiscoveryResult.builder()
                    .online(true)
                    .manufacturer("Hikvision")
                    .channels(buildDefaultChannels(device))
                    .message("海康 RTSP 端口(" + rtspPort + ")连通成功（ISAPI 未开启，已按配置通道数初始化）")
                    .build();
        }
        return SdkDiscoveryResult.builder()
                .online(false)
                .manufacturer("Hikvision")
                .message("无法连接海康设备 " + device.getHostIp() + ":" + port + " / RTSP:" + rtspPort)
                .build();
    }

    @Override
    public String buildRtspUrl(GbSdkDevice device, int channelNo, int streamType) {
        int ch = Math.max(1, channelNo);
        int subCode = (streamType == 1) ? 2 : 1; // 海康规则: 101=通道1主码流, 102=通道1子码流
        int rtspPort = device.getRtspPort() != null ? device.getRtspPort() : 554;
        String user = DigestHttpClientHelper.urlEncodeCredential(device.getUsername());
        String pass = DigestHttpClientHelper.urlEncodeCredential(device.getPassword());
        return String.format("rtsp://%s:%s@%s:%d/Streaming/Channels/%d0%d",
                user, pass, device.getHostIp(), rtspPort, ch, subCode);
    }

    @Override
    public void ptzControl(GbSdkDevice device, int channelNo, String action, int speed) {
        if ("NATIVE_JNA_SDK".equalsIgnoreCase(device.getAccessMode()) && nativeBridge != null && nativeBridge.isNativeLibraryLoaded()) {
            long handle = nativeBridge.login(device);
            try {
                nativeBridge.ptzControl(handle, channelNo, action, speed);
                return;
            } finally {
                nativeBridge.logout(handle);
            }
        }
        int normalized = Math.max(10, Math.min(100, speed * 100 / 255));
        int pan = 0;
        int tilt = 0;
        int zoom = 0;
        switch (action.toUpperCase()) {
            case "UP" -> tilt = normalized;
            case "DOWN" -> tilt = -normalized;
            case "LEFT" -> pan = -normalized;
            case "RIGHT" -> pan = normalized;
            case "ZOOM_IN" -> zoom = normalized;
            case "ZOOM_OUT" -> zoom = -normalized;
            case "STOP" -> { /* 0, 0, 0 */ }
            default -> throw new BizException(400, "海康驱动不支持的 PTZ 动作: " + action);
        }
        String xml = String.format("""
                <?xml version="1.0" encoding="UTF-8"?>
                <PTZData>
                  <pan>%d</pan>
                  <tilt>%d</tilt>
                  <zoom>%d</zoom>
                </PTZData>
                """, pan, tilt, zoom);
        int port = device.getManagePort() != null ? device.getManagePort() : 80;
        String url = String.format("http://%s:%d/ISAPI/PTZCtrl/channels/%d/continuous",
                device.getHostIp(), port, Math.max(1, channelNo));
        HttpResponse<byte[]> resp = DigestHttpClientHelper.sendWithAuth(
                "PUT", url, device.getUsername(), device.getPassword(),
                "application/xml", xml.getBytes(StandardCharsets.UTF_8));
        if (resp.statusCode() >= 400) {
            throw new BizException(502, "海康 ISAPI 云台控制失败: HTTP " + resp.statusCode());
        }
    }

    @Override
    public void presetControl(GbSdkDevice device, int channelNo, String action, int presetIndex) {
        int port = device.getManagePort() != null ? device.getManagePort() : 80;
        int ch = Math.max(1, channelNo);
        int idx = Math.max(1, Math.min(255, presetIndex));
        String base = String.format("http://%s:%d/ISAPI/PTZCtrl/channels/%d/presets/%d",
                device.getHostIp(), port, ch, idx);

        HttpResponse<byte[]> resp = switch (action.toUpperCase()) {
            case "CALL" -> DigestHttpClientHelper.sendWithAuth(
                    "PUT", base + "/goto", device.getUsername(), device.getPassword(), null, null);
            case "SET" -> {
                String xml = String.format("<PTZPreset><id>%d</id><presetName>Preset_%d</presetName></PTZPreset>", idx, idx);
                yield DigestHttpClientHelper.sendWithAuth(
                        "PUT", base, device.getUsername(), device.getPassword(),
                        "application/xml", xml.getBytes(StandardCharsets.UTF_8));
            }
            case "DEL" -> DigestHttpClientHelper.sendWithAuth(
                    "DELETE", base, device.getUsername(), device.getPassword(), null, null);
            default -> throw new BizException(400, "海康驱动不支持的预置位操作: " + action);
        };
        if (resp.statusCode() >= 400) {
            throw new BizException(502, "海康 ISAPI 预置位操作失败: HTTP " + resp.statusCode());
        }
    }

    @Override
    public byte[] captureSnapshot(GbSdkDevice device, int channelNo) {
        int port = device.getManagePort() != null ? device.getManagePort() : 80;
        String url = String.format("http://%s:%d/ISAPI/Streaming/channels/%d01/picture",
                device.getHostIp(), port, Math.max(1, channelNo));
        HttpResponse<byte[]> resp = DigestHttpClientHelper.sendWithAuth(
                "GET", url, device.getUsername(), device.getPassword(), null, null);
        return resp.statusCode() == 200 ? resp.body() : null;
    }

    private List<SdkDiscoveryResult.SdkDiscoveredChannel> discoverChannels(GbSdkDevice device, String baseUrl) {
        try {
            HttpResponse<byte[]> resp = DigestHttpClientHelper.sendWithAuth(
                    "GET", baseUrl + "/ISAPI/ContentMgmt/InputProxy/channels",
                    device.getUsername(), device.getPassword(), null, null);
            if (resp.statusCode() == 200) {
                Document doc = GbXmlUtils.parse(resp.body(), "UTF-8");
                List<Element> elems = doc.getRootElement().elements("InputProxyChannel");
                if (!elems.isEmpty()) {
                    List<SdkDiscoveryResult.SdkDiscoveredChannel> list = new ArrayList<>();
                    for (Element el : elems) {
                        int chNo = GbXmlUtils.getInt(el, "id", list.size() + 1);
                        String name = GbXmlUtils.getText(el, "name");
                        list.add(SdkDiscoveryResult.SdkDiscoveredChannel.builder()
                                .channelNo(chNo)
                                .channelName((name != null && !name.isBlank()) ? name : device.getDeviceName() + "-通道" + chNo)
                                .online(true)
                                .ptzSupported(true)
                                .build());
                    }
                    return list;
                }
            }
        } catch (Exception ignored) {
            // IPC 设备无 InputProxy 接口时回退默认通道数
        }
        return buildDefaultChannels(device);
    }

    private List<SdkDiscoveryResult.SdkDiscoveredChannel> buildDefaultChannels(GbSdkDevice device) {
        int count = (device.getChannelCount() != null && device.getChannelCount() > 0) ? device.getChannelCount() : 1;
        List<SdkDiscoveryResult.SdkDiscoveredChannel> list = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            list.add(SdkDiscoveryResult.SdkDiscoveredChannel.builder()
                    .channelNo(i)
                    .channelName(device.getDeviceName() + "-通道" + i)
                    .online(true)
                    .ptzSupported(true)
                    .build());
        }
        return list;
    }
}
