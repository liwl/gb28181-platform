package com.gb28181.media.service;

import com.gb28181.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

/**
 * GB/T 28181 10 位 SSRC 全局唯一分配池。
 * 规范: 第1位 0=实时预览 / 1=历史回放，第2-6位为 SIP 域编码第4-8位，第7-10位为 0001~9999 序号。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SsrcPoolManager {

    private static final String REDIS_SSRC_SET_PREFIX = "gb:ssrc:used:";
    private final StringRedisTemplate redisTemplate;

    public String allocateLiveSsrc(String sipDomain) {
        return allocate("0", sipDomain);
    }

    public String allocatePlaybackSsrc(String sipDomain) {
        return allocate("1", sipDomain);
    }

    private String allocate(String prefix, String sipDomain) {
        String domainPart = extractDomainFiveDigits(sipDomain);
        String key = REDIS_SSRC_SET_PREFIX + domainPart;
        for (int attempt = 0; attempt < 200; attempt++) {
            int seq = ThreadLocalRandom.current().nextInt(1, 10000);
            String ssrc = prefix + domainPart + String.format("%04d", seq);
            Long added = redisTemplate.opsForSet().add(key, ssrc);
            if (added != null && added > 0) {
                return ssrc;
            }
        }
        throw new BizException(503, "SSRC 池已耗尽，请检查是否存在未释放的僵死流");
    }

    public void release(String sipDomain, String ssrc) {
        if (ssrc == null || ssrc.isBlank()) {
            return;
        }
        String domainPart = extractDomainFiveDigits(sipDomain);
        redisTemplate.opsForSet().remove(REDIS_SSRC_SET_PREFIX + domainPart, ssrc);
        log.debug("释放 SSRC: {}", ssrc);
    }

    private String extractDomainFiveDigits(String sipDomain) {
        if (sipDomain != null && sipDomain.length() >= 8) {
            return sipDomain.substring(3, 8);
        }
        return "00000";
    }
}
