package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.SysAuditLog;
import com.gb28181.domain.mapper.SysAuditLogMapper;
import com.gb28181.server.security.AuditLogService;
import com.gb28181.server.security.AuthAndAuditInterceptor;
import com.gb28181.server.security.AuthService;
import com.gb28181.server.security.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 登录认证、密码修改、健康检查与安全审计日志接口
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AuthAndAuditController {

    private final AuthService authService;
    private final AuditLogService auditLogService;
    private final SysAuditLogMapper auditLogMapper;

    @GetMapping("/health")
    public ApiResult<Map<String, Object>> health() {
        return ApiResult.ok(Map.of("status", "UP", "service", "gb28181-platform"));
    }

    @PostMapping("/auth/login")
    public ApiResult<AuthService.LoginResult> login(@Valid @RequestBody LoginRequest req, HttpServletRequest httpReq) {
        AuthService.LoginResult result = authService.login(req.getUsername(), req.getPassword());
        auditLogService.record(req.getUsername(), "用户登录", "POST", "/api/v1/auth/login",
                httpReq.getRemoteAddr(), "登录成功", true);
        return ApiResult.ok(result);
    }

    @GetMapping("/auth/me")
    public ApiResult<AuthService.UserPrincipal> currentUser(HttpServletRequest request) {
        return ApiResult.ok((AuthService.UserPrincipal) request.getAttribute(AuthAndAuditInterceptor.ATTR_USER));
    }

    @PostMapping("/auth/logout")
    public ApiResult<Void> logout(HttpServletRequest request) {
        authService.logout(AuthAndAuditInterceptor.extractToken(request));
        return ApiResult.ok();
    }

    @PostMapping("/auth/password")
    public ApiResult<Void> changePassword(@Valid @RequestBody ChangePasswordRequest req, HttpServletRequest request) {
        AuthService.UserPrincipal user = (AuthService.UserPrincipal) request.getAttribute(AuthAndAuditInterceptor.ATTR_USER);
        authService.changePassword(user.getUsername(), req.getOldPassword(), req.getNewPassword());
        return ApiResult.ok();
    }

    @RequirePermission("audit:view")
    @GetMapping("/audit-logs")
    public ApiResult<Page<SysAuditLog>> pageAuditLogs(@RequestParam(defaultValue = "1") long pageNum,
                                                      @RequestParam(defaultValue = "20") long pageSize,
                                                      @RequestParam(required = false) String username) {
        LambdaQueryWrapper<SysAuditLog> wrapper = new LambdaQueryWrapper<>();
        if (username != null && !username.isBlank()) {
            wrapper.like(SysAuditLog::getUsername, username);
        }
        wrapper.orderByDesc(SysAuditLog::getCreateTime);
        return ApiResult.ok(auditLogMapper.selectPage(new Page<>(pageNum, pageSize), wrapper));
    }

    @Data
    public static class LoginRequest {
        @NotBlank(message = "用户名不能为空")
        private String username;
        @NotBlank(message = "密码不能为空")
        private String password;
    }

    @Data
    public static class ChangePasswordRequest {
        @NotBlank(message = "原密码不能为空")
        private String oldPassword;
        @NotBlank(message = "新密码不能为空")
        private String newPassword;
    }
}
