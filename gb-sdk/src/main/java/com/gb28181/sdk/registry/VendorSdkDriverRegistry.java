package com.gb28181.sdk.registry;

import com.gb28181.common.exception.BizException;
import com.gb28181.sdk.model.VendorDriverDescriptor;
import com.gb28181.sdk.spi.VendorSdkDriver;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 厂商 SDK 驱动自动注册与路由中心
 */
@Slf4j
@Component
public class VendorSdkDriverRegistry {

    private final Map<String, VendorSdkDriver> driverMap = new LinkedHashMap<>();

    public VendorSdkDriverRegistry(List<VendorSdkDriver> drivers) {
        for (VendorSdkDriver driver : drivers) {
            VendorDriverDescriptor desc = driver.descriptor();
            String code = desc.getVendorCode().toUpperCase();
            driverMap.put(code, driver);
            log.info("已注册厂商接入驱动: {} [{}] (默认管理端口={}, RTSP端口={})",
                    desc.getVendorName(), code, desc.getDefaultManagePort(), desc.getDefaultRtspPort());
        }
    }

    public VendorSdkDriver getDriver(String vendorCode) {
        if (vendorCode == null || vendorCode.isBlank()) {
            throw new BizException(400, "厂商驱动编码不能为空");
        }
        VendorSdkDriver driver = driverMap.get(vendorCode.trim().toUpperCase());
        if (driver == null) {
            throw new BizException(400, "未找到对应的厂商 SDK 驱动: " + vendorCode);
        }
        return driver;
    }

    public List<VendorDriverDescriptor> listDescriptors() {
        return driverMap.values().stream()
                .map(VendorSdkDriver::descriptor)
                .toList();
    }
}
