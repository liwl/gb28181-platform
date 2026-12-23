package com.gb28181.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.exception.BizException;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.entity.GbSdkDevice;
import com.gb28181.domain.entity.SysTenant;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.domain.mapper.GbSdkDeviceMapper;
import com.gb28181.domain.mapper.SysTenantMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 租户状态与配额强制校验服务（设备数配额、并发流配额、租户启停与到期校验）
 */
@Service
@RequiredArgsConstructor
public class TenantQuotaService {

    private final SysTenantMapper tenantMapper;
    private final GbDeviceMapper deviceMapper;
    private final GbSdkDeviceMapper sdkDeviceMapper;

    public void assertTenantActive(Long tenantId) {
        if (tenantId == null) {
            return;
        }
        SysTenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null) {
            throw new BizException(403, "所属租户不存在: " + tenantId);
        }
        if (tenant.getEnabled() == null || tenant.getEnabled() != 1) {
            throw new BizException(403, "租户 [" + tenant.getTenantName() + "] 已被停用，禁止操作");
        }
        if (tenant.getExpireTime() != null && tenant.getExpireTime().isBefore(LocalDateTime.now())) {
            throw new BizException(403, "租户 [" + tenant.getTenantName() + "] 授权已到期");
        }
    }

    public void assertDeviceQuota() {
        Long tid = TenantContextHolder.getTenantId();
        if (tid == null) {
            return;
        }
        assertTenantActive(tid);
        SysTenant tenant = tenantMapper.selectById(tid);
        if (tenant == null || tenant.getMaxDevices() == null) {
            return;
        }
        long gbCount = deviceMapper.selectCount(new LambdaQueryWrapper<GbDevice>().eq(GbDevice::getTenantId, tid));
        long sdkCount = sdkDeviceMapper.selectCount(new LambdaQueryWrapper<GbSdkDevice>().eq(GbSdkDevice::getTenantId, tid));
        if (gbCount + sdkCount >= tenant.getMaxDevices()) {
            throw new BizException(403, "租户 [" + tenant.getTenantName() + "] 已达最大设备接入配额 ("
                    + tenant.getMaxDevices() + " 台)");
        }
    }

    public void assertStreamQuota(int tenantActiveStreams) {
        Long tid = TenantContextHolder.getTenantId();
        if (tid == null) {
            return;
        }
        assertTenantActive(tid);
        SysTenant tenant = tenantMapper.selectById(tid);
        if (tenant != null && tenant.getMaxStreams() != null && tenantActiveStreams >= tenant.getMaxStreams()) {
            throw new BizException(403, "租户 [" + tenant.getTenantName() + "] 已达最大并发流配额 ("
                    + tenant.getMaxStreams() + " 路)");
        }
    }
}
