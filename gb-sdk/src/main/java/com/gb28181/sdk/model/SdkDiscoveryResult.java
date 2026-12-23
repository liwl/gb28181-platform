package com.gb28181.sdk.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * SDK 设备连通探测与通道发现结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SdkDiscoveryResult {

    private boolean online;
    private String manufacturer;
    private String model;
    private String serialNumber;
    private String firmware;
    private String message;
    @Builder.Default
    private List<SdkDiscoveredChannel> channels = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SdkDiscoveredChannel {
        private int channelNo;
        private String channelName;
        private boolean online;
        private boolean ptzSupported;
    }
}
