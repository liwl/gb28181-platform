package com.gb28181.sdk.spi;

import com.gb28181.domain.entity.GbSdkDevice;

/**
 * 可选的 Native JNA SDK 桥接扩展点。
 * <p>
 * 默认推荐 PROTOCOL_HTTP_RTSP（纯 Java ISAPI/CGI + RTSP 拉流，信创全架构免崩溃）；
 * 当客户需要海康 HCNetSDK (libhcnetsdk.so) 或大华 DHNetSDK (libdhnetsdk.so) 的私有主动注册、
 * 私有录像下载或智能告警回调时，只需提供对应厂商的 NativeSdkBridge 实现 Bean 并挂载厂商 .so/.dll 即可无缝接管。
 */
public interface NativeSdkBridge {

    String vendorCode();

    boolean isNativeLibraryLoaded();

    long login(GbSdkDevice device);

    void logout(long userHandle);

    void ptzControl(long userHandle, int channelNo, String action, int speed);
}
