package com.gb28181.sdk.spi;

import com.gb28181.domain.entity.GbSdkDevice;
import com.gb28181.sdk.model.SdkDiscoveryResult;
import com.gb28181.sdk.model.VendorDriverDescriptor;

/**
 * 多厂商设备接入核心扩展接口 (SPI)。
 * <p>
 * 扩展新厂商（如宇视 UNIVIEW、天地伟业 TIANDY、华为 HUAWEI、ONVIF）时，
 * 只需新增一个实现本接口的 Spring {@code @Component} 类，{@link com.gb28181.sdk.registry.VendorSdkDriverRegistry}
 * 会自动扫描注册并暴露给后端调度与前端管理界面，无需修改任何核心代码。
 */
public interface VendorSdkDriver {

    /**
     * 厂商驱动描述信息（唯一 vendorCode、默认端口、支持能力等）
     */
    VendorDriverDescriptor descriptor();

    /**
     * 设备连通性探测与通道自动发现
     */
    SdkDiscoveryResult probeAndDiscover(GbSdkDevice device);

    /**
     * 构造该厂商设备的 RTSP 实时取流源地址（供 ZLMediaKit addStreamProxy 拉流分发）
     *
     * @param channelNo  通道序号（从 1 开始）
     * @param streamType 0=主码流, 1=子码流
     */
    String buildRtspUrl(GbSdkDevice device, int channelNo, int streamType);

    /**
     * 云台 PTZ 控制: UP / DOWN / LEFT / RIGHT / ZOOM_IN / ZOOM_OUT / STOP
     */
    void ptzControl(GbSdkDevice device, int channelNo, String action, int speed);

    /**
     * 预置位控制: SET / CALL / DEL
     */
    void presetControl(GbSdkDevice device, int channelNo, String action, int presetIndex);

    /**
     * 设备抓拍（返回 JPEG 字节数组；若厂商不支持则返回 null 由上层降级 ZLM 抽帧）
     */
    byte[] captureSnapshot(GbSdkDevice device, int channelNo);
}
