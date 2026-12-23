package com.gb28181.server.controller;

import com.gb28181.common.model.ApiResult;
import com.gb28181.server.security.AuthAndAuditInterceptor;
import com.gb28181.server.security.AuthService;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.SystemConfigService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 五域持久化系统配置中心接口（遵循等保三员分立：SECURITY_AUTH 域仅限安全保密员 SEC_ADMIN / 超管 ADMIN 修改）
 */
@RestController
@RequestMapping("/api/v1/configs")
@RequiredArgsConstructor
public class SystemConfigController {

    private final SystemConfigService systemConfigService;

    @RequirePermission("system:config")
    @GetMapping
    public ApiResult<List<SystemConfigService.ConfigGroupView>> listAllGrouped() {
        return ApiResult.ok(systemConfigService.listAllGrouped());
    }

    @RequirePermission("system:config")
    @PutMapping("/{group}")
    public ApiResult<SystemConfigService.UpdateGroupResult> updateGroup(
            @PathVariable String group,
            @RequestBody Map<String, String> values,
            HttpServletRequest request) {
        AuthService.UserPrincipal user = (AuthService.UserPrincipal) request.getAttribute(AuthAndAuditInterceptor.ATTR_USER);
        SystemConfigService.DomainMeta meta = systemConfigService.findDomainMeta(group);
        if (meta == null) {
            return ApiResult.fail(400, "未知配置域: " + group);
        }
        // 等保三员分立校验：安全策略域由 SEC_ADMIN 独占，其他业务系统配置域由 SYS_ADMIN 独占（超管 ADMIN 豁免）
        if (user != null && !user.isSuperAdmin()) {
            String requiredRole = meta.getRequiredRole();
            if (requiredRole != null && !requiredRole.equalsIgnoreCase(user.getRoleCode())) {
                return ApiResult.fail(403, "三员分立限制：配置域 [" + meta.getGroupName() + "] 仅允许 "
                        + requiredRole + " 或超级管理员修改");
            }
        }
        String operator = user != null ? user.getUsername() : "admin";
        return ApiResult.ok(systemConfigService.batchUpdateGroup(meta.getGroupCode(), values, operator));
    }
}
