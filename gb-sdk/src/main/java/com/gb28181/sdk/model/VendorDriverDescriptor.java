package com.gb28181.sdk.model;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 厂商 SDK 驱动元信息（动态暴露给前端，新增厂商驱动后前端零改动自动识别）
 */
@Data
@Builder
public class VendorDriverDescriptor {

    private String vendorCode;
    private String vendorName;
    private int defaultManagePort;
    private int defaultRtspPort;
    private List<String> supportedAccessModes;
    private List<String> capabilities;
    private String description;
}
