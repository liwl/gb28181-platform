package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbCatalogChannelRel;
import com.gb28181.domain.entity.GbCatalogGroup;
import com.gb28181.domain.entity.GbParentPlatform;
import com.gb28181.domain.entity.GbPlatformChannelRel;
import com.gb28181.domain.mapper.GbCatalogChannelRelMapper;
import com.gb28181.domain.mapper.GbCatalogGroupMapper;
import com.gb28181.domain.mapper.GbParentPlatformMapper;
import com.gb28181.domain.mapper.GbPlatformChannelRelMapper;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.LicenseService;
import com.gb28181.sip.service.CascadeSipClient;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 国标向上级联平台管理接口（受 device:manage 权限与 CASCADE 商业授权模块双重保护）
 */
@RestController
@RequestMapping("/api/v1/cascade/platforms")
@RequirePermission("device:manage")
@RequiredArgsConstructor
public class CascadeController {

    private final GbParentPlatformMapper platformMapper;
    private final GbPlatformChannelRelMapper relMapper;
    private final GbCatalogGroupMapper catalogGroupMapper;
    private final GbCatalogChannelRelMapper catalogChannelRelMapper;
    private final CascadeSipClient cascadeSipClient;
    private final LicenseService licenseService;

    @GetMapping
    public ApiResult<List<GbParentPlatform>> listPlatforms() {
        return ApiResult.ok(platformMapper.selectList(new LambdaQueryWrapper<GbParentPlatform>()
                .orderByDesc(GbParentPlatform::getUpdateTime)));
    }

    @PostMapping
    public ApiResult<GbParentPlatform> savePlatform(@RequestBody GbParentPlatform platform) {
        licenseService.assertModuleEnabled("CASCADE");
        LocalDateTime now = LocalDateTime.now();
        platform.setUpdateTime(now);
        if (platform.getId() == null) {
            platform.setCreateTime(now);
            if (platform.getOnlineStatus() == null) {
                platform.setOnlineStatus(0);
            }
            if (platform.getEnabled() == null) {
                platform.setEnabled(0);
            }
            platformMapper.insert(platform);
        } else {
            platformMapper.updateById(platform);
        }
        return ApiResult.ok(platform);
    }

    @PostMapping("/{id}/toggle")
    public ApiResult<GbParentPlatform> togglePlatform(@PathVariable Long id, @RequestParam boolean enable) {
        GbParentPlatform platform = platformMapper.selectById(id);
        if (platform == null) {
            throw new BizException(404, "上级平台配置不存在");
        }
        platform.setEnabled(enable ? 1 : 0);
        platform.setUpdateTime(LocalDateTime.now());
        platformMapper.updateById(platform);
        cascadeSipClient.sendRegister(platform, enable ? platform.getExpires() : 0);
        return ApiResult.ok(platform);
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> deletePlatform(@PathVariable Long id) {
        GbParentPlatform platform = platformMapper.selectById(id);
        if (platform != null && platform.getOnlineStatus() != null && platform.getOnlineStatus() == 1) {
            cascadeSipClient.sendRegister(platform, 0);
        }
        relMapper.delete(new LambdaQueryWrapper<GbPlatformChannelRel>()
                .eq(GbPlatformChannelRel::getPlatformId, id));
        platformMapper.deleteById(id);
        return ApiResult.ok();
    }

    @GetMapping("/{id}/channels")
    public ApiResult<List<GbPlatformChannelRel>> listBoundChannels(@PathVariable Long id) {
        return ApiResult.ok(relMapper.selectList(new LambdaQueryWrapper<GbPlatformChannelRel>()
                .eq(GbPlatformChannelRel::getPlatformId, id)));
    }

    /**
     * 按通道明细覆盖绑定共享通道（可附带编排目录 groupId 与别名 customName）
     */
    @PutMapping("/{id}/channels")
    public ApiResult<Integer> updateBoundChannels(@PathVariable Long id,
                                                  @RequestBody List<ChannelBindItem> items) {
        relMapper.delete(new LambdaQueryWrapper<GbPlatformChannelRel>()
                .eq(GbPlatformChannelRel::getPlatformId, id));
        LocalDateTime now = LocalDateTime.now();
        int count = 0;
        Set<String> dedup = new HashSet<>();
        for (ChannelBindItem item : items) {
            if (item.getDeviceId() == null || item.getChannelId() == null) {
                continue;
            }
            String key = item.getDeviceId() + "::" + item.getChannelId();
            if (!dedup.add(key)) {
                continue;
            }
            GbPlatformChannelRel rel = new GbPlatformChannelRel();
            rel.setPlatformId(id);
            rel.setGroupId(item.getGroupId());
            rel.setDeviceId(item.getDeviceId());
            rel.setChannelId(item.getChannelId());
            rel.setCustomName(item.getCustomName());
            rel.setCreateTime(now);
            relMapper.insert(rel);
            count++;
        }
        return ApiResult.ok(count);
    }

    /**
     * 一键按编排目录节点 ID 授权给上级平台（自动展开所选目录及所有子目录下编排的通道，保留完整目录层级与别名）
     */
    @PutMapping("/{id}/bind-groups")
    public ApiResult<Map<String, Object>> bindByCatalogGroups(@PathVariable Long id,
                                                              @RequestBody GroupBindRequest req) {
        if (platformMapper.selectById(id) == null) {
            throw new BizException(404, "上级平台不存在");
        }
        List<GbCatalogGroup> allGroups = catalogGroupMapper.selectList(null);
        Set<Long> targetGroupIds = new HashSet<>();
        if (req.getGroupIds() != null) {
            for (Long gid : req.getGroupIds()) {
                collectDescendants(gid, allGroups, targetGroupIds);
            }
        }

        relMapper.delete(new LambdaQueryWrapper<GbPlatformChannelRel>()
                .eq(GbPlatformChannelRel::getPlatformId, id));

        int boundCount = 0;
        if (!targetGroupIds.isEmpty()) {
            List<GbCatalogChannelRel> mounted = catalogChannelRelMapper.selectList(
                    new LambdaQueryWrapper<GbCatalogChannelRel>()
                            .in(GbCatalogChannelRel::getGroupId, targetGroupIds));
            Set<String> dedup = new HashSet<>();
            LocalDateTime now = LocalDateTime.now();
            for (GbCatalogChannelRel m : mounted) {
                String key = m.getDeviceId() + "::" + m.getChannelId();
                if (!dedup.add(key)) {
                    continue;
                }
                GbPlatformChannelRel rel = new GbPlatformChannelRel();
                rel.setPlatformId(id);
                rel.setGroupId(m.getGroupId());
                rel.setDeviceId(m.getDeviceId());
                rel.setChannelId(m.getChannelId());
                rel.setCustomName(m.getCustomName());
                rel.setCreateTime(now);
                relMapper.insert(rel);
                boundCount++;
            }
        }
        return ApiResult.ok(Map.of(
                "groupCount", targetGroupIds.size(),
                "channelCount", boundCount
        ));
    }

    /**
     * 手动一键向该上级平台推送已编排的虚拟目录树与共享通道 (NOTIFY Catalog)
     */
    @PostMapping("/{id}/push-catalog")
    public ApiResult<Map<String, Object>> pushCatalogToParent(@PathVariable Long id) {
        GbParentPlatform platform = platformMapper.selectById(id);
        if (platform == null) {
            throw new BizException(404, "上级平台不存在");
        }
        if (platform.getOnlineStatus() == null || platform.getOnlineStatus() != 1) {
            throw new BizException(409, "上级平台当前未注册上线，请先启用并等待注册成功");
        }
        int pushed = cascadeSipClient.pushCatalogToParent(platform);
        return ApiResult.ok(Map.of(
                "platformName", platform.getPlatformName(),
                "pushedItems", pushed
        ));
    }

    private void collectDescendants(Long rootId, List<GbCatalogGroup> all, Set<Long> out) {
        if (rootId == null) {
            return;
        }
        out.add(rootId);
        for (GbCatalogGroup g : all) {
            if (rootId.equals(g.getParentId()) && !out.contains(g.getId())) {
                collectDescendants(g.getId(), all, out);
            }
        }
    }

    @Data
    public static class ChannelBindItem {
        private Long groupId;
        private String deviceId;
        private String channelId;
        private String customName;
    }

    @Data
    public static class GroupBindRequest {
        private List<Long> groupIds;
    }
}
