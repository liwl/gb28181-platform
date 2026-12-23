package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.domain.entity.SysRole;
import com.gb28181.domain.entity.SysRoleCatalogRel;
import com.gb28181.domain.entity.SysTenant;
import com.gb28181.domain.entity.SysUser;
import com.gb28181.domain.mapper.SysRoleCatalogRelMapper;
import com.gb28181.domain.mapper.SysRoleMapper;
import com.gb28181.domain.mapper.SysTenantMapper;
import com.gb28181.domain.mapper.SysUserMapper;
import com.gb28181.server.security.RequirePermission;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 企业级多租户、三员分立角色、用户及通道目录数据权限管理接口（强制校验 security:manage，仅 SEC_ADMIN / ADMIN 可操作）
 */
@RestController
@RequestMapping("/api/v1/rbac")
@RequirePermission("security:manage")
@RequiredArgsConstructor
public class TenantRbacController {

    private final SysTenantMapper tenantMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleCatalogRelMapper roleCatalogRelMapper;
    private final SysUserMapper userMapper;

    @GetMapping("/tenants")
    public ApiResult<List<SysTenant>> listTenants() {
        return ApiResult.ok(tenantMapper.selectList(new LambdaQueryWrapper<SysTenant>()
                .orderByAsc(SysTenant::getCreateTime)));
    }

    @PostMapping("/tenants")
    public ApiResult<SysTenant> saveTenant(@RequestBody SysTenant req) {
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getId() == null) {
            req.setCreateTime(now);
            req.setDeleted(0);
            req.setVersion(0);
            if (req.getEnabled() == null) {
                req.setEnabled(1);
            }
            tenantMapper.insert(req);
        } else {
            tenantMapper.updateById(req);
        }
        return ApiResult.ok(req);
    }

    @GetMapping("/roles")
    public ApiResult<List<SysRole>> listRoles(@RequestParam(required = false) Long tenantId) {
        LambdaQueryWrapper<SysRole> wrapper = new LambdaQueryWrapper<>();
        if (tenantId != null) {
            wrapper.eq(SysRole::getTenantId, tenantId);
        }
        wrapper.orderByAsc(SysRole::getCreateTime);
        return ApiResult.ok(roleMapper.selectList(wrapper));
    }

    @PostMapping("/roles")
    public ApiResult<SysRole> saveRole(@RequestBody SysRole req) {
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getTenantId() == null) {
            req.setTenantId(1L);
        }
        if (req.getId() == null) {
            req.setCreateTime(now);
            req.setDeleted(0);
            roleMapper.insert(req);
        } else {
            roleMapper.updateById(req);
        }
        return ApiResult.ok(req);
    }

    @GetMapping("/roles/{roleId}/groups")
    public ApiResult<List<String>> listRoleGroups(@PathVariable Long roleId) {
        return ApiResult.ok(roleCatalogRelMapper.selectList(new LambdaQueryWrapper<SysRoleCatalogRel>()
                        .eq(SysRoleCatalogRel::getRoleId, roleId))
                .stream()
                .map(r -> String.valueOf(r.getGroupId()))
                .toList());
    }

    @PutMapping("/roles/{roleId}/groups")
    public ApiResult<Integer> updateRoleGroups(@PathVariable Long roleId, @RequestBody List<Long> groupIds) {
        roleCatalogRelMapper.delete(new LambdaQueryWrapper<SysRoleCatalogRel>()
                .eq(SysRoleCatalogRel::getRoleId, roleId));
        LocalDateTime now = LocalDateTime.now();
        int count = 0;
        for (Long gid : groupIds) {
            if (gid == null) {
                continue;
            }
            SysRoleCatalogRel rel = new SysRoleCatalogRel();
            rel.setRoleId(roleId);
            rel.setGroupId(gid);
            rel.setCreateTime(now);
            roleCatalogRelMapper.insert(rel);
            count++;
        }
        return ApiResult.ok(count);
    }

    @GetMapping("/users")
    public ApiResult<List<SysUser>> listUsers(@RequestParam(required = false) Long tenantId) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        if (tenantId != null) {
            wrapper.eq(SysUser::getTenantId, tenantId);
        }
        wrapper.orderByAsc(SysUser::getCreateTime);
        List<SysUser> users = userMapper.selectList(wrapper);
        users.forEach(u -> {
            u.setPasswordHash(null);
            u.setPasswordSalt(null);
        });
        return ApiResult.ok(users);
    }

    @PostMapping("/users")
    public ApiResult<SysUser> saveUser(@RequestBody UserSaveRequest req) {
        LocalDateTime now = LocalDateTime.now();
        if (req.getId() == null) {
            if (req.getUsername() == null || req.getUsername().isBlank()) {
                throw new BizException(400, "用户名不能为空");
            }
            Long exists = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                    .eq(SysUser::getUsername, req.getUsername().trim()));
            if (exists != null && exists > 0) {
                throw new BizException(409, "用户名已存在: " + req.getUsername());
            }
            String rawPwd = (req.getPassword() != null && !req.getPassword().isBlank()) ? req.getPassword() : "admin123";
            String salt = DigestAuthHelper.generateNonce();
            SysUser user = new SysUser();
            user.setTenantId(req.getTenantId() != null ? req.getTenantId() : 1L);
            user.setUsername(req.getUsername().trim());
            user.setNickname(req.getNickname() != null ? req.getNickname() : req.getUsername());
            user.setRoleCode(req.getRoleCode() != null ? req.getRoleCode() : "OPERATOR");
            user.setPasswordSalt(salt);
            user.setPasswordHash(DigestAuthHelper.sm3Hex(salt + ":" + rawPwd + ":" + salt));
            user.setEnabled(req.getEnabled() != null ? req.getEnabled() : 1);
            user.setCreateTime(now);
            user.setUpdateTime(now);
            userMapper.insert(user);
            user.setPasswordHash(null);
            user.setPasswordSalt(null);
            return ApiResult.ok(user);
        } else {
            SysUser existing = userMapper.selectById(req.getId());
            if (existing == null) {
                throw new BizException(404, "用户不存在");
            }
            if (req.getNickname() != null) {
                existing.setNickname(req.getNickname());
            }
            if (req.getRoleCode() != null) {
                existing.setRoleCode(req.getRoleCode());
            }
            if (req.getTenantId() != null) {
                existing.setTenantId(req.getTenantId());
            }
            if (req.getEnabled() != null) {
                existing.setEnabled(req.getEnabled());
            }
            if (req.getPassword() != null && !req.getPassword().isBlank()) {
                String newSalt = DigestAuthHelper.generateNonce();
                existing.setPasswordSalt(newSalt);
                existing.setPasswordHash(DigestAuthHelper.sm3Hex(newSalt + ":" + req.getPassword() + ":" + newSalt));
            }
            existing.setUpdateTime(now);
            userMapper.updateById(existing);
            existing.setPasswordHash(null);
            existing.setPasswordSalt(null);
            return ApiResult.ok(existing);
        }
    }

    @DeleteMapping("/users/{id}")
    public ApiResult<Void> deleteUser(@PathVariable Long id) {
        SysUser user = userMapper.selectById(id);
        if (user != null && "admin".equalsIgnoreCase(user.getUsername())) {
            throw new BizException(400, "禁止删除内置系统管理员 admin");
        }
        userMapper.deleteById(id);
        return ApiResult.ok();
    }

    @Data
    public static class UserSaveRequest {
        private Long id;
        private Long tenantId;
        private String username;
        private String nickname;
        private String roleCode;
        private String password;
        private Integer enabled;
    }
}
