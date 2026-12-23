package com.gb28181.sip.processor;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.enums.AuthAlgorithm;
import com.gb28181.common.enums.GbVersion;
import com.gb28181.common.enums.StreamMode;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.sip.config.SipProperties;
import com.gb28181.sip.service.SipCommandSender;
import com.gb28181.sip.util.SipMessageHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.sip.RequestEvent;
import javax.sip.header.AuthorizationHeader;
import javax.sip.message.Request;
import javax.sip.message.Response;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * SIP REGISTER 处理器：同时支持 GB/T 28181-2016 (Digest MD5) 与 GB/T 28181-2022 (Digest SM3)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RegisterRequestProcessor {

    private static final String REDIS_NONCE_PREFIX = "gb:sip:nonce:";

    private final SipMessageHelper sipMessageHelper;
    private final SipProperties sipProperties;
    private final GbDeviceMapper deviceMapper;
    private final StringRedisTemplate redisTemplate;
    private final SipCommandSender commandSender;

    public void handle(RequestEvent event) throws Exception {
        Request request = event.getRequest();
        String deviceId = sipMessageHelper.extractDeviceId(request);
        if (deviceId == null || deviceId.isBlank()) {
            sipMessageHelper.sendSimpleResponse(event, Response.BAD_REQUEST);
            return;
        }

        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));

        boolean useDevicePassword = device != null
                && device.getRegisterPassword() != null
                && !device.getRegisterPassword().isBlank();
        String password = useDevicePassword ? device.getRegisterPassword() : sipProperties.getPassword();
        boolean authRequired = sipProperties.isRegisterAuthEnabled() && password != null && !password.isBlank();

        AuthorizationHeader authHeader = (AuthorizationHeader) request.getHeader(AuthorizationHeader.NAME);
        AuthAlgorithm algorithm = (device != null && device.getAuthAlgorithm() != null)
                ? AuthAlgorithm.fromString(device.getAuthAlgorithm())
                : sipProperties.getDefaultAuthAlgorithm();

        if (authRequired) {
            if (authHeader == null) {
                // 第一步：下发 401 质询，依据设备已配置算法或平台默认算法决定下发 MD5 / SM3
                String nonce = DigestAuthHelper.generateNonce();
                redisTemplate.opsForValue().set(
                        REDIS_NONCE_PREFIX + deviceId,
                        nonce,
                        Duration.ofSeconds(sipProperties.getNonceExpireSeconds()));
                sipMessageHelper.send401Unauthorized(event, nonce, algorithm);
                log.debug("向设备 [{}] 下发 401 鉴权质询, realm={}, algorithm={}",
                        deviceId, sipProperties.getDomain(), algorithm);
                return;
            }

            // 第二步：校验客户端携带的 Digest 摘要（自动兼容 MD5 / SM3）
            String cachedNonce = redisTemplate.opsForValue().get(REDIS_NONCE_PREFIX + deviceId);
            String clientNonce = authHeader.getNonce();
            if (cachedNonce == null || !cachedNonce.equals(clientNonce)) {
                log.warn("设备 [{}] 注册 Nonce 已过期或不匹配，重新下发 401", deviceId);
                AuthAlgorithm challengeAlgo = authHeader.getAlgorithm() != null
                        ? AuthAlgorithm.fromString(authHeader.getAlgorithm())
                        : algorithm;
                String newNonce = DigestAuthHelper.generateNonce();
                redisTemplate.opsForValue().set(
                        REDIS_NONCE_PREFIX + deviceId,
                        newNonce,
                        Duration.ofSeconds(sipProperties.getNonceExpireSeconds()));
                sipMessageHelper.send401Unauthorized(event, newNonce, challengeAlgo);
                return;
            }

            algorithm = authHeader.getAlgorithm() != null
                    ? AuthAlgorithm.fromString(authHeader.getAlgorithm())
                    : algorithm;

            String authUser = authHeader.getUsername();
            String authRealm = authHeader.getRealm();
            // 优先取原始 uri 参数字符串，避免 JAIN-SIP 解析重写 URI 导致摘要不一致
            String rawUri = authHeader.getParameter("uri");
            String authUri = (rawUri != null && !rawUri.isBlank())
                    ? rawUri
                    : (authHeader.getURI() != null ? authHeader.getURI().toString() : request.getRequestURI().toString());
            String reqUri = request.getRequestURI().toString();
            String nc = authHeader.getParameter("nc");
            String cnonce = authHeader.getCNonce();
            String qop = authHeader.getQop();
            String clientResp = authHeader.getResponse();

            boolean passed = DigestAuthHelper.verify(
                    authUser, authRealm, password, Request.REGISTER,
                    authUri, clientNonce, nc, cnonce, qop, clientResp, algorithm);

            // 兼容部分厂商/模拟器使用 Request-URI 而非 Authorization.uri 计算 HA2 的情况
            if (!passed && !authUri.equals(reqUri)) {
                passed = DigestAuthHelper.verify(
                        authUser, authRealm, password, Request.REGISTER,
                        reqUri, clientNonce, nc, cnonce, qop, clientResp, algorithm);
            }

            // 兼容部分设备未按 qop 拼接 nc/cnonce 的非标实现
            if (!passed && qop != null && !qop.isBlank()) {
                passed = DigestAuthHelper.verify(
                        authUser, authRealm, password, Request.REGISTER,
                        authUri, clientNonce, null, null, null, clientResp, algorithm);
            }

            if (!passed) {
                String expectedResp = DigestAuthHelper.computeResponse(
                        authUser, authRealm, password, Request.REGISTER,
                        authUri, clientNonce, nc, cnonce, qop, algorithm);
                log.warn("设备 [{}] 注册鉴权失败: algorithm={}, authUser={}, realm={}, uri={}, qop={}, nc={}, pwdSource={}, clientResp={}, expectedResp={}",
                        deviceId, algorithm, authUser, authRealm, authUri, qop, nc,
                        useDevicePassword ? "设备独立密码" : "平台全局密码",
                        clientResp, expectedResp);
                sipMessageHelper.sendSimpleResponse(event, Response.FORBIDDEN);
                return;
            }

            redisTemplate.delete(REDIS_NONCE_PREFIX + deviceId);
        }

        int expires = sipMessageHelper.extractExpires(request);
        String remoteIp = sipMessageHelper.extractRemoteIp(request);
        int remotePort = sipMessageHelper.extractRemotePort(request);
        String transport = sipMessageHelper.extractTransport(request);

        sipMessageHelper.sendRegisterOk(event, expires);

        LocalDateTime now = LocalDateTime.now();
        if (expires == 0) {
            // 设备主动注销
            if (device != null) {
                device.setOnlineStatus(0);
                device.setUpdateTime(now);
                deviceMapper.updateById(device);
            }
            log.info("设备 [{}] 注销下线成功", deviceId);
            return;
        }

        // 设备上线入库/更新（根据 SM3 自动推断为 GB2022；按国标编码第11-13位自动区分下级平台/NVR/IPC）
        boolean isNew = (device == null);
        if (isNew) {
            device = new GbDevice();
            device.setDeviceId(deviceId);
            String inferredType = inferDeviceType(deviceId);
            device.setDeviceType(inferredType);
            String prefix = "SUB_PLATFORM".equals(inferredType) ? "下级平台-" : "国标设备-";
            device.setDeviceName(prefix + deviceId.substring(Math.max(0, deviceId.length() - 6)));
            GbVersion inferredVersion = (algorithm == AuthAlgorithm.SM3) ? GbVersion.GB2022 : GbVersion.GB2016;
            device.setGbVersion(inferredVersion.getCode());
            device.setAuthAlgorithm(algorithm.name());
            device.setCharset(inferredVersion.getDefaultCharset());
            device.setStreamMode(StreamMode.TCP_PASSIVE.name());
            // 下级平台默认开启目录订阅以实时同步增量变更
            device.setSubscribeCycle("SUB_PLATFORM".equals(inferredType) ? 3600 : 0);
            device.setCreateTime(now);
        } else if (device.getDeviceType() == null || device.getDeviceType().isBlank()) {
            device.setDeviceType(inferDeviceType(deviceId));
        }

        device.setRemoteIp(remoteIp);
        device.setRemotePort(remotePort);
        device.setSipTransport(transport);
        device.setExpires(expires);
        device.setOnlineStatus(1);
        device.setRegisterTime(now);
        device.setKeepaliveTime(now);
        device.setUpdateTime(now);

        if (isNew) {
            deviceMapper.insert(device);
        } else {
            deviceMapper.updateById(device);
        }

        log.info("设备/平台 [{}] 注册上线成功: type={}, gbVersion={}, auth={}, addr={}:{} ({})",
                deviceId, device.getDeviceType(), device.getGbVersion(),
                authRequired ? algorithm : "NO_AUTH", remoteIp, remotePort, transport);

        // 注册成功后自动查询设备信息与通道目录；若开启了目录订阅周期则自动发起 SUBSCRIBE
        commandSender.queryDeviceInfo(device);
        commandSender.queryCatalog(device);
        if (device.getSubscribeCycle() != null && device.getSubscribeCycle() > 0) {
            try {
                commandSender.subscribeCatalog(device, device.getSubscribeCycle());
            } catch (Exception e) {
                log.warn("自动发起目录订阅失败: deviceId={}, err={}", deviceId, e.getMessage());
            }
        }
    }

    /**
     * 按 GB/T 28181 20 位编码第 11-13 位行业类型码自动识别接入类型
     */
    private String inferDeviceType(String deviceId) {
        if (deviceId != null && deviceId.length() >= 13) {
            String typeCode = deviceId.substring(10, 13);
            if ("200".equals(typeCode)) {
                return "SUB_PLATFORM";
            }
            if ("111".equals(typeCode) || "112".equals(typeCode) || "118".equals(typeCode)) {
                return "NVR";
            }
        }
        return "IPC";
    }
}
