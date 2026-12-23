package com.gb28181.server.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.domain.entity.SysRole;
import com.gb28181.domain.entity.SysTenant;
import com.gb28181.domain.entity.SysUser;
import com.gb28181.domain.mapper.SysRoleMapper;
import com.gb28181.domain.mapper.SysTenantMapper;
import com.gb28181.domain.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 企业级多租户与等保三级“三员分立”默认角色/演示账号初始化器（幂等执行，不覆盖已有生产数据）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EnterpriseSeedRunner implements CommandLineRunner {

    private final SysTenantMapper tenantMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserMapper userMapper;

    @Override
    public void run(String... args) {
        try {
            seedDefaultTenant();
            seedDefaultRoles();
            seedDemoUsers();
        } catch (Exception e) {
            log.warn("企业级默认租户/三员角色初始化跳过（如尚未执行 upgrade_v2.0_mysql.sql 请先执行）: {}", e.getMessage());
        }
    }

    private void seedDefaultTenant() {
        if (tenantMapper.selectById(1L) == null) {
            LocalDateTime now = LocalDateTime.now();
            SysTenant root = new SysTenant();
            root.setId(1L);
            root.setTenantCode("default");
            root.setTenantName("默认总部租户");
            root.setContactName("系统管理员");
            root.setMaxDevices(2000);
            root.setMaxStreams(500);
            root.setEnabled(1);
            root.setDeleted(0);
            root.setVersion(0);
            root.setCreateTime(now);
            root.setUpdateTime(now);
            tenantMapper.insert(root);
        }
    }

    private void seedDefaultRoles() {
        ensureRole("SYS_ADMIN", "系统管理员（三员）", "ALL", 1, 1, 1, 1, 1, 0,
                "负责设备/节点/录像/级联配置运维，不查看安全审计日志");
        ensureRole("SEC_ADMIN", "安全保密员（三员）", "ALL", 0, 0, 0, 0, 0, 0,
                "负责用户、角色、通道数据权限及安全策略管理");
        ensureRole("AUDITOR", "安全审计员（三员）", "ALL", 0, 0, 0, 0, 0, 1,
                "独立审计系统全部操作日志与 SM3 完整性校验");
        ensureRole("OPERATOR", "监控值班员", "CUSTOM_GROUPS", 1, 1, 1, 0, 0, 0,
                "仅可查看授权编排目录下的实时预览、回放与云台控制");
    }

    private void ensureRole(String code, String name, String scope,
                            int live, int playback, int ptz, int download, int manageDev, int audit, String remark) {
        Long cnt = roleMapper.selectCount(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getTenantId, 1L)
                .eq(SysRole::getRoleCode, code));
        if (cnt != null && cnt > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        SysRole role = new SysRole();
        role.setTenantId(1L);
        role.setRoleCode(code);
        role.setRoleName(name);
        role.setDataScope(scope);
        role.setCanLive(live);
        role.setCanPlayback(playback);
        role.setCanPtz(ptz);
        role.setCanDownload(download);
        role.setCanManageDevice(manageDev);
        role.setCanViewAudit(audit);
        role.setRemark(remark);
        role.setDeleted(0);
        role.setCreateTime(now);
        role.setUpdateTime(now);
        roleMapper.insert(role);
    }

    private void seedDemoUsers() {
        ensureUser("secadmin", "安全保密员", "SEC_ADMIN");
        ensureUser("auditor", "安全审计员", "AUDITOR");
    }

    private void ensureUser(String username, String nickname, String roleCode) {
        Long cnt = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
        if (cnt != null && cnt > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        String salt = DigestAuthHelper.generateNonce();
        SysUser user = new SysUser();
        user.setTenantId(1L);
        user.setUsername(username);
        user.setPasswordSalt(salt);
        user.setPasswordHash(DigestAuthHelper.sm3Hex(salt + ":admin123:" + salt));
        user.setNickname(nickname);
        user.setRoleCode(roleCode);
        user.setEnabled(1);
        user.setCreateTime(now);
        user.setUpdateTime(now);
        userMapper.insert(user);
    }
}
