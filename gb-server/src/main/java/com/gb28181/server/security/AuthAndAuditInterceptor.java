package com.gb28181.server.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.model.ApiResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/**
 * 统一认证、多租户上下文绑定、声明式 @RequirePermission 强鉴权与 SM3 安全审计拦截器
 */
@Component
@RequiredArgsConstructor
public class AuthAndAuditInterceptor implements HandlerInterceptor {

    public static final String ATTR_USER = "GB_CURRENT_USER";

    private final AuthProperties authProperties;
    private final AuthService authService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        AuthService.UserPrincipal user;
        if (!authProperties.isEnabled()) {
            user = new AuthService.UserPrincipal(
                    0L, 1L, "admin", "超级管理员", "ADMIN", "ALL", Set.of("*"), Set.of());
        } else {
            String token = extractToken(request);
            user = authService.verifyToken(token);
            if (user == null) {
                writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED, 401, "未登录或令牌已过期");
                return false;
            }
        }
        request.setAttribute(ATTR_USER, user);

        // 1. 强制绑定 SQL 级多租户上下文（非超管严禁通过 X-Tenant-Id 伪造跨租户越权）
        bindTenantContext(request, user);

        // 2. 强制执行 Controller 类/方法上的 @RequirePermission 声明式权限校验
        if (handler instanceof HandlerMethod hm) {
            RequirePermission perm = hm.getMethodAnnotation(RequirePermission.class);
            if (perm == null) {
                perm = hm.getBeanType().getAnnotation(RequirePermission.class);
            }
            if (perm != null && !checkPermission(user, perm)) {
                String need = !perm.value().isBlank() ? perm.value() : String.join(",", perm.roles());
                auditLogService.record(user.getUsername(), "越权访问拦截", request.getMethod(),
                        request.getRequestURI(), request.getRemoteAddr(), "缺少权限: " + need, false);
                writeJsonError(response, HttpServletResponse.SC_FORBIDDEN, 403,
                        "权限不足（当前角色 " + user.getRoleCode() + " 缺少权限: " + need + "）");
                TenantContextHolder.clear();
                return false;
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        try {
            String method = request.getMethod();
            if ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method) || "DELETE".equalsIgnoreCase(method)) {
                AuthService.UserPrincipal user = (AuthService.UserPrincipal) request.getAttribute(ATTR_USER);
                String username = user != null ? user.getUsername() : "anonymous";
                boolean ok = ex == null && response.getStatus() < 400;
                auditLogService.record(
                        username,
                        method + " " + request.getRequestURI(),
                        method,
                        request.getRequestURI(),
                        request.getRemoteAddr(),
                        request.getQueryString(),
                        ok);
            }
        } finally {
            TenantContextHolder.clear();
        }
    }

    private void bindTenantContext(HttpServletRequest request, AuthService.UserPrincipal user) {
        if (user.isSuperAdmin()) {
            String switchHeader = request.getHeader("X-Tenant-Id");
            if (switchHeader != null && !switchHeader.isBlank() && !"ALL".equalsIgnoreCase(switchHeader.trim())) {
                try {
                    TenantContextHolder.setTenantId(Long.parseLong(switchHeader.trim()));
                    return;
                } catch (NumberFormatException ignored) {
                    // ignore invalid header
                }
            }
            // 超管未指定租户视角时，开启全局视角查看全部租户数据
            TenantContextHolder.setIgnore(true);
        } else {
            // 普通租户用户 / 三员角色严格锁定本租户 SQL 隔离
            Long tid = user.getTenantId() != null ? user.getTenantId() : 1L;
            TenantContextHolder.setTenantId(tid);
        }
    }

    private boolean checkPermission(AuthService.UserPrincipal user, RequirePermission perm) {
        if (user.isSuperAdmin()) {
            return true;
        }
        if (perm.roles().length > 0) {
            boolean roleMatched = Arrays.stream(perm.roles())
                    .anyMatch(r -> r.equalsIgnoreCase(user.getRoleCode()));
            if (!roleMatched) {
                return false;
            }
        }
        return user.hasPermission(perm.value());
    }

    private void writeJsonError(HttpServletResponse response, int httpStatus, int code, String message) throws Exception {
        response.setStatus(httpStatus);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(ApiResult.fail(code, message)));
    }

    public static String extractToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        String queryToken = request.getParameter("token");
        return (queryToken != null && !queryToken.isBlank()) ? queryToken.trim() : null;
    }
}
