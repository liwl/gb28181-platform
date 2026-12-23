package com.gb28181.server.security;

import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.domain.entity.SysAuditLog;
import com.gb28181.domain.mapper.SysAuditLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 安全审计日志服务：自动计算 SM3 防篡改完整性校验摘要
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final SysAuditLogMapper auditLogMapper;
    private final AuthProperties authProperties;

    public void record(String username,
                       String actionName,
                       String method,
                       String uri,
                       String clientIp,
                       String detail,
                       boolean success) {
        try {
            LocalDateTime now = LocalDateTime.now();
            SysAuditLog entry = new SysAuditLog();
            Long tid = TenantContextHolder.getTenantId();
            entry.setTenantId(tid != null ? tid : 1L);
            entry.setUsername(username != null ? username : "anonymous");
            entry.setActionName(actionName);
            entry.setRequestMethod(method);
            entry.setRequestUri(uri);
            entry.setClientIp(clientIp);
            entry.setDetail(detail != null && detail.length() > 500 ? detail.substring(0, 500) : detail);
            entry.setResultStatus(success ? 1 : 0);
            entry.setCreateTime(now);
            String raw = entry.getUsername() + "|" + entry.getActionName() + "|" + entry.getRequestMethod()
                    + "|" + entry.getRequestUri() + "|" + entry.getResultStatus() + "|" + now
                    + "|" + authProperties.getSecret();
            entry.setIntegrityHash(DigestAuthHelper.sm3Hex(raw));
            auditLogMapper.insert(entry);
        } catch (Exception e) {
            log.warn("写入审计日志异常: {}", e.getMessage());
        }
    }
}
