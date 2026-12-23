package com.gb28181.sdk.driver;

import com.gb28181.common.exception.BizException;
import com.gb28181.domain.entity.GbSdkDevice;
import com.gb28181.sdk.model.SdkDiscoveryResult;
import com.gb28181.sdk.model.VendorDriverDescriptor;
import com.gb28181.sdk.spi.NativeSdkBridge;
import com.gb28181.sdk.spi.VendorSdkDriver;
import com.gb28181.sdk.util.DigestHttpClientHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 大华股份 (Dahua) 接入驱动：
 * <ul>
 *     <li>PROTOCOL_HTTP_RTSP 模式：基于大华标准 HTTP CGI (Digest) + RTSP (/cam/realmonitor?channel={ch}&subtype={0|1})</li>
 *     <li>NATIVE_JNA_SDK 模式：自动委托给可选注入的 DHNetSDK {@link NativeSdkBridge}</li>
 * </ul>
 */
@Slf4j
@Component
public class DahuaSdkDriver implements VendorSdkDriver {

    private final NativeSdkBridge nativeBridge;

    public DahuaSdkDriver(ObjectProvider<List<NativeSdkBridge>> bridgesProvider) {
        List<NativeSdkBridge> all = bridgesProvider.getIfAvailable(List::of);
        this.nativeBridge = all.stream()
                .filter(b -> "DAHUA".equalsIgnoreCase(b.vendorCode()))
                .findFirst()
                .orElse(null);
    }

    @Override
    public VendorDriverDescriptor descriptor() {
        return VendorDriverDescriptor.builder()
                .vendorCode("DAHUA")
                .vendorName("大华股份 (Dahua)")
                .defaultManagePort(80)
                .defaultRtspPort(554)
                .supportedAccessModes(List.of("PROTOCOL_HTTP_RTSP", "NATIVE_JNA_SDK"))
                .capabilities(List.of("LIVE", "PTZ", "PRESET", "SNAPSHOT", "DISCOVERY"))
                .description("支持大华 IPC/NVR 的 HTTP CGI + RTSP 轻量直连（信创推荐），并预留 DHNetSDK (37777端口) Native 桥接扩展点")
                .build();
    }

    @Override
    public SdkDiscoveryResult probeAndDiscover(GbSdkDevice device) {
        int port = device.getManagePort() != null ? device.getManagePort() : 80;
        String baseUrl = String.format("http://%s:%d", device.getHostIp(), port);

        try {
            HttpResponse<byte[]> infoResp = DigestHttpClientHelper.sendWithAuth(
                    "GET", baseUrl + "/cgi-bin/magicBox.cgi?action=getSystemInfo",
                    device.getUsername(), device.getPassword(), null, null);
            if (infoResp.statusCode() == 200) {
                Map<String, String> kv = parseKeyValues(new String(infoResp.body(), StandardCharsets.UTF_8));
                List<SdkDiscoveryResult.SdkDiscoveredChannel> channels = discoverChannels(device, baseUrl);
                return SdkDiscoveryResult.builder()
                        .online(true)
                        .manufacturer("Dahua")
                        .model(kv.getOrDefault("deviceType", "Dahua-Device"))
                        .serialNumber(kv.get("serialNumber"))
                        .firmware(kv.get("version"))
                        .channels(channels)
                        .message("大华 HTTP CGI 连通并探测成功")
                        .build();
            }
            if (infoResp.statusCode() == 401) {
                return SdkDiscoveryResult.builder()
                        .online(false)
                        .manufacturer("Dahua")
                        .message("大华设备鉴权失败 (401)，请检查用户名/密码")
                        .build();
            }
        } catch (Exception e) {
            log.debug("大华 CGI 探测失败，降级检测 RTSP 端口连通性: ip={}, err={}", device.getHostIp(), e.getMessage());
        }

        int rtspPort = device.getRtspPort() != null ? device.getRtspPort() : 554;
        boolean rtspReachable = DigestHttpClientHelper.isTcpPortReachable(device.getHostIp(), rtspPort, 3000);
        if (rtspReachable) {
            return SdkDiscoveryResult.builder()
                    .online(true)
                    .manufacturer("Dahua")
                    .channels(buildDefaultChannels(device))
                    .message("大华 RTSP 端口(" + rtspPort + ")连通成功（CGI 未开启，已按配置通道数初始化）")
                    .build();
        }
        return SdkDiscoveryResult.builder()
                .online(false)
                .manufacturer("Dahua")
                .message("无法连接大华设备 " + device.getHostIp() + ":" + port + " / RTSP:" + rtspPort)
                .build();
    }

    @Override
    public String buildRtspUrl(GbSdkDevice device, int channelNo, int streamType) {
        int ch = Math.max(1, channelNo);
        int subtype = (streamType == 1) ? 1 : 0; // 大华规则: subtype=0主码流, subtype=1子码流
        int rtspPort = device.getRtspPort() != null ? device.getRtspPort() : 554;
        String user = DigestHttpClientHelper.urlEncodeCredential(device.getUsername());
        String pass = DigestHttpClientHelper.urlEncodeCredential(device.getPassword());
        return String.format("rtsp://%s:%s@%s:%d/cam/realmonitor?channel=%d&subtype=%d",
                user, pass, device.getHostIp(), rtspPort, ch, subtype);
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
        int port = device.getManagePort() != null ? device.getManagePort() : 80;
        int ch = Math.max(1, channelNo);
        int dahuaSpeed = Math.max(1, Math.min(8, (int) Math.ceil(speed / 32.0)));
        String cgiAction = "STOP".equalsIgnoreCase(action) ? "stop" : "start";
        String code = switch (action.toUpperCase()) {
            case "UP" -> "Up";
            case "DOWN" -> "Down";
            case "LEFT" -> "Left";
            case "RIGHT" -> "Right";
            case "ZOOM_IN" -> "ZoomTele";
            case "ZOOM_OUT" -> "ZoomWide";
            case "STOP" -> "Up"; // 大华 stop 需携带任意方向码触发停止
            default -> throw new BizException(400, "大华驱动不支持的 PTZ 动作: " + action);
        };
        String url = String.format("http://%s:%d/cgi-bin/ptz.cgi?action=%s&channel=%d&code=%s&arg1=0&arg2=%d&arg3=0",
                device.getHostIp(), port, cgiAction, ch, code, dahuaSpeed);
        HttpResponse<byte[]> resp = DigestHttpClientHelper.sendWithAuth(
                "GET", url, device.getUsername(), device.getPassword(), null, null);
        if (resp.statusCode() >= 400) {
            throw new BizException(502, "大华 CGI 云台控制失败: HTTP " + resp.statusCode());
        }
    }

    @Override
    public void presetControl(GbSdkDevice device, int channelNo, String action, int presetIndex) {
        int port = device.getManagePort() != null ? device.getManagePort() : 80;
        int ch = Math.max(1, channelNo);
        int idx = Math.max(1, Math.min(255, presetIndex));
        String code = switch (action.toUpperCase()) {
            case "CALL" -> "GotoPreset";
            case "SET" -> "SetPreset";
            case "DEL" -> "ClearPreset";
            default -> throw new BizException(400, "大华驱动不支持的预置位操作: " + action);
        };
        String url = String.format("http://%s:%d/cgi-bin/ptz.cgi?action=start&channel=%d&code=%s&arg1=0&arg2=%d&arg3=0",
                device.getHostIp(), port, ch, code, idx);
        HttpResponse<byte[]> resp = DigestHttpClientHelper.sendWithAuth(
                "GET", url, device.getUsername(), device.getPassword(), null, null);
        if (resp.statusCode() >= 400) {
            throw new BizException(502, "大华 CGI 预置位操作失败: HTTP " + resp.statusCode());
        }
    }

    @Override
    public byte[] captureSnapshot(GbSdkDevice device, int channelNo) {
        int port = device.getManagePort() != null ? device.getManagePort() : 80;
        String url = String.format("http://%s:%d/cgi-bin/snapshot.cgi?channel=%d",
                device.getHostIp(), port, Math.max(1, channelNo));
        HttpResponse<byte[]> resp = DigestHttpClientHelper.sendWithAuth(
                "GET", url, device.getUsername(), device.getPassword(), null, null);
        return resp.statusCode() == 200 ? resp.body() : null;
    }

    private List<SdkDiscoveryResult.SdkDiscoveredChannel> discoverChannels(GbSdkDevice device, String baseUrl) {
        try {
            HttpResponse<byte[]> resp = DigestHttpClientHelper.sendWithAuth(
                    "GET", baseUrl + "/cgi-bin/configManager.cgi?action=getConfig&name=ChannelTitle",
                    device.getUsername(), device.getPassword(), null, null);
            if (resp.statusCode() == 200) {
                Map<String, String> kv = parseKeyValues(new String(resp.body(), StandardCharsets.UTF_8));
                List<SdkDiscoveryResult.SdkDiscoveredChannel> list = new ArrayList<>();
                kv.forEach((k, v) -> {
                    if (k.startsWith("table.ChannelTitle[") && k.endsWith("].Name")) {
                        String idxStr = k.substring("table.ChannelTitle[".length(), k.indexOf(']'));
                        try {
                            int chNo = Integer.parseInt(idxStr) + 1;
                            list.add(SdkDiscoveryResult.SdkDiscoveredChannel.builder()
                                    .channelNo(chNo)
                                    .channelName((v != null && !v.isBlank()) ? v : device.getDeviceName() + "-通道" + chNo)
                                    .online(true)
                                    .ptzSupported(true)
                                    .build());
                        } catch (NumberFormatException ignored) {
                            // skip
                        }
                    }
                });
                if (!list.isEmpty()) {
                    list.sort((a, b) -> Integer.compare(a.getChannelNo(), b.getChannelNo()));
                    return list;
                }
            }
        } catch (Exception ignored) {
            // fallback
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

    private Map<String, String> parseKeyValues(String text) {
        Map<String, String> map = new HashMap<>();
        for (String line : text.split("\\r?\\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) {
                map.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
            }
        }
        return map;
    }
}
