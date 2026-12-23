package com.gb28181.server.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.domain.entity.SysRole;
import com.gb28181.domain.entity.SysRoleCatalogRel;
import com.gb28181.domain.entity.SysUser;
import com.gb28181.domain.mapper.SysRoleCatalogRelMapper;
import com.gb28181.domain.mapper.SysRoleMapper;
import com.gb28181.domain.mapper.SysUserMapper;
import com.gb28181.server.service.TenantQuotaService;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 基于国密 SM3 加盐口令 + Redis 会话令牌 + 动态角色权限集解析的认证授权服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService implements CommandLineRunner {

    private static final String REDIS_TOKEN_PREFIX = "gb:auth:token:";

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleCatalogRelMapper roleCatalogRelMapper;
    private final TenantQuotaService tenantQuotaService;
    private final StringRedisTemplate redisTemplate;
    private final AuthProperties authProperties;
    private final ObjectMapper objectMapper;

    @Override
    public void run(String... args) {
        TenantContextHolder.setIgnore(true);
        try {
            Long count = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                    .eq(SysUser::getUsername, "admin"));
            if (count == null || count == 0) {
                LocalDateTime now = LocalDateTime.now();
                String salt = DigestAuthHelper.generateNonce();
                SysUser admin = new SysUser();
                admin.setTenantId(1L);
                admin.setUsername("admin");
                admin.setPasswordSalt(salt);
                admin.setPasswordHash(hashPassword("admin123", salt));
                admin.setNickname("超级管理员");
                admin.setRoleCode("ADMIN");
                admin.setEnabled(1);
                admin.setCreateTime(now);
                admin.setUpdateTime(now);
                userMapper.insert(admin);
                log.info("已初始化内置超级管理员: admin / admin123 (SM3+随机盐加密存储)");
            }
        } finally {
            TenantContextHolder.clear();
        }
    }

    public LoginResult login(String username, String password) {
        TenantContextHolder.setIgnore(true);
        try {
            SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                    .eq(SysUser::getUsername, username));
            if (user == null || user.getEnabled() == null || user.getEnabled() != 1) {
                throw new BizException(401, "账号不存在或已禁用");
            }
            Long tid = user.getTenantId() != null ? user.getTenantId() : 1L;
            tenantQuotaService.assertTenantActive(tid);

            String computed = hashPassword(password, user.getPasswordSalt());
            if (!computed.equalsIgnoreCase(user.getPasswordHash())) {
                throw new BizException(401, "用户名或密码错误");
            }

            user.setLastLoginTime(LocalDateTime.now());
            user.setUpdateTime(LocalDateTime.now());
            userMapper.updateById(user);

            UserPrincipal principal = buildPrincipal(user);
            String token = DigestAuthHelper.sm3Hex(UUID.randomUUID() + ":" + username + ":" + authProperties.getSecret());
            redisTemplate.opsForValue().set(
                    REDIS_TOKEN_PREFIX + token,
                    objectMapper.writeValueAsString(principal),
                    Duration.ofHours(authProperties.getTokenExpireHours()));
            return new LoginResult(token, principal);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(500, "签发登录令牌失败", e);
        } finally {
            TenantContextHolder.clear();
        }
    }

    public UserPrincipal verifyToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String json = redisTemplate.opsForValue().get(REDIS_TOKEN_PREFIX + token);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, UserPrincipal.class);
        } catch (Exception e) {
            return null;
        }
    }

    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            redisTemplate.delete(REDIS_TOKEN_PREFIX + token);
        }
    }

    public void changePassword(String username, String oldPassword, String newPassword) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
        if (user == null) {
            throw new BizException(404, "用户不存在");
        }
        if (!hashPassword(oldPassword, user.getPasswordSalt()).equalsIgnoreCase(user.getPasswordHash())) {
            throw new BizException(400, "原密码不正确");
        }
        String newSalt = DigestAuthHelper.generateNonce();
        user.setPasswordSalt(newSalt);
        user.setPasswordHash(hashPassword(newPassword, newSalt));
        user.setUpdateTime(LocalDateTime.now());
        userMapper.updateById(user);
    }

    /**
     * 按角色表实时装配细粒度操作权限码与目录数据权限范围（严格落实三员分立）
     */
    public UserPrincipal buildPrincipal(SysUser user) {
        Long tid = user.getTenantId() != null ? user.getTenantId() : 1L;
        String roleCode = user.getRoleCode() != null ? user.getRoleCode().toUpperCase() : "OPERATOR";
        Set<String> perms = new LinkedHashSet<>();
        String dataScope = "ALL";
        Set<String> allowedGroupIds = new LinkedHashSet<>();

        if ("ADMIN".equals(roleCode)) {
            perms.add("*");
        } else {
            SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                    .eq(SysRole::getTenantId, tid)
                    .eq(SysRole::getRoleCode, roleCode));
            if (role == null) {
                role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                        .eq(SysRole::getRoleCode, roleCode)
                        .last("LIMIT 1"));
            }

            if ("SYS_ADMIN".equals(roleCode)) {
                perms.addAll(List.of("video:live", "video:playback", "video:ptz", "video:download",
                        "device:manage", "system:config", "license:manage", "openapi:manage"));
            } else if ("SEC_ADMIN".equals(roleCode)) {
                perms.addAll(List.of("security:manage", "system:config"));
            } else if ("AUDITOR".equals(roleCode)) {
                perms.add("audit:view");
            }

            if (role != null) {
                if (Integer.valueOf(1).equals(role.getCanLive())) perms.add("video:live");
                if (Integer.valueOf(1).equals(role.getCanPlayback())) perms.add("video:playback");
                if (Integer.valueOf(1).equals(role.getCanPtz())) perms.add("video:ptz");
                if (Integer.valueOf(1).equals(role.getCanDownload())) perms.add("video:download");
                if (Integer.valueOf(1).equals(role.getCanManageDevice())) perms.add("device:manage");
                if (Integer.valueOf(1).equals(role.getCanViewAudit())) perms.add("audit:view");
                if (role.getDataScope() != null && !role.getDataScope().isBlank()) {
                    dataScope = role.getDataScope();
                }
                if ("CUSTOM_GROUPS".equalsIgnoreCase(dataScope)) {
                    roleCatalogRelMapper.selectList(new LambdaQueryWrapper<SysRoleCatalogRel>()
                                    .eq(SysRoleCatalogRel::getRoleId, role.getId()))
                            .forEach(r -> allowedGroupIds.add(String.valueOf(r.getGroupId())));
                }
            }
        }

        return new UserPrincipal(
                user.getId(), tid, user.getUsername(), user.getNickname(),
                roleCode, dataScope, perms, allowedGroupIds);
    }

    private String hashPassword(String rawPassword, String salt) {
        return DigestAuthHelper.sm3Hex(salt + ":" + rawPassword + ":" + salt);
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserPrincipal {
        @JsonSerialize(using = ToStringSerializer.class)
        private Long userId;
        @JsonSerialize(using = ToStringSerializer.class)
        private Long tenantId;
        private String username;
        private String nickname;
        private String roleCode;
        private String dataScope;
        private Set<String> permissions;
        private Set<String> allowedGroupIds;

        public boolean hasPermission(String perm) {
            if (perm == null || perm.isBlank()) {
                return true;
            }
            if (permissions == null) {
                return false;
            }
            return permissions.contains("*") || permissions.contains(perm);
        }

        public boolean isSuperAdmin() {
            return "ADMIN".equalsIgnoreCase(roleCode);
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoginResult {
        private String token;
        private UserPrincipal user;
    }
}
