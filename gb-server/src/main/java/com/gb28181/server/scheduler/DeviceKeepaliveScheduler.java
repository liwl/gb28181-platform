package com.gb28181.server.scheduler;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.sip.config.SipProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 设备心跳超时离线巡检定时任务
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceKeepaliveScheduler {

    private final GbDeviceMapper deviceMapper;
    private final SipProperties sipProperties;

    @Scheduled(fixedDelay = 30_000)
    public void detectOfflineDevices() {
        LocalDateTime threshold = LocalDateTime.now().minusSeconds(sipProperties.getKeepaliveTimeoutSeconds());
        int affected = deviceMapper.update(null, new LambdaUpdateWrapper<GbDevice>()
                .eq(GbDevice::getOnlineStatus, 1)
                .lt(GbDevice::getKeepaliveTime, threshold)
                .set(GbDevice::getOnlineStatus, 0)
                .set(GbDevice::getUpdateTime, LocalDateTime.now()));
        if (affected > 0) {
            log.warn("心跳超时离线巡检: 标记 {} 台设备为离线状态 (阈值={})", affected, threshold);
        }
    }
}
