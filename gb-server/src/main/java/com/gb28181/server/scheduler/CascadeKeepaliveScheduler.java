package com.gb28181.server.scheduler;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.domain.entity.GbParentPlatform;
import com.gb28181.domain.mapper.GbParentPlatformMapper;
import com.gb28181.sip.service.CascadeSipClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 国标级联上级平台定时心跳保活与断线自动重注册任务
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CascadeKeepaliveScheduler {

    private final GbParentPlatformMapper platformMapper;
    private final CascadeSipClient cascadeSipClient;

    @Scheduled(fixedDelay = 60_000)
    public void keepaliveAndReconnect() {
        List<GbParentPlatform> enabledPlatforms = platformMapper.selectList(
                new LambdaQueryWrapper<GbParentPlatform>().eq(GbParentPlatform::getEnabled, 1));
        for (GbParentPlatform platform : enabledPlatforms) {
            if (platform.getOnlineStatus() != null && platform.getOnlineStatus() == 1) {
                cascadeSipClient.sendKeepalive(platform);
            } else {
                cascadeSipClient.sendRegister(platform, platform.getExpires());
            }
        }
    }
}
