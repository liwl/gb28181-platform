package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbCatalogChannelRel;
import com.gb28181.domain.entity.GbCatalogGroup;
import com.gb28181.domain.entity.GbDeviceChannel;
import com.gb28181.domain.mapper.GbCatalogChannelRelMapper;
import com.gb28181.domain.mapper.GbCatalogGroupMapper;
import com.gb28181.domain.mapper.GbDeviceChannelMapper;
import com.gb28181.server.security.AuthAndAuditInterceptor;
import com.gb28181.server.security.AuthService;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.sip.config.SipProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 虚拟目录编排管理接口：
 * 支持构建自定义业务分组(215)/虚拟组织(216)树形目录，并将物理设备与下级平台通道灵活挂载编排。
 */
@RestController
@RequestMapping("/api/v1/catalog")
@RequiredArgsConstructor
public class CatalogOrchestrationController {

    private final GbCatalogGroupMapper groupMapper;
    private final GbCatalogChannelRelMapper relMapper;
    private final GbDeviceChannelMapper deviceChannelMapper;
    private final SipProperties sipProperties;

    /**
     * 获取完整编排目录树（自动按当前角色 dataScope=CUSTOM_GROUPS 进行目录级数据权限过滤）
     */
    @GetMapping("/tree")
    public ApiResult<List<Map<String, Object>>> getCatalogTree(HttpServletRequest request) {
        List<GbCatalogGroup> groups = groupMapper.selectList(new LambdaQueryWrapper<GbCatalogGroup>()
                .orderByAsc(GbCatalogGroup::getSortOrder, GbCatalogGroup::getCreateTime));

        // 落实角色目录数据权限隔离：非超管且配置了 CUSTOM_GROUPS 时，仅保留已授权目录及其祖先路径
        AuthService.UserPrincipal user = (AuthService.UserPrincipal) request.getAttribute(AuthAndAuditInterceptor.ATTR_USER);
        if (user != null && !user.isSuperAdmin() && "CUSTOM_GROUPS".equalsIgnoreCase(user.getDataScope())) {
            Set<String> allowed = user.getAllowedGroupIds() != null ? user.getAllowedGroupIds() : Set.of();
            Map<Long, GbCatalogGroup> byId = groups.stream().collect(Collectors.toMap(GbCatalogGroup::getId, g -> g, (a, b) -> a));
            Set<Long> visibleIds = new HashSet<>();
            for (GbCatalogGroup g : groups) {
                if (allowed.contains(String.valueOf(g.getId()))) {
                    // 向下包含子孙，向上保留祖先以保持树完整
                    collectDescendantIds(g.getId(), groups, visibleIds);
                    Long pid = g.getParentId();
                    while (pid != null && pid != 0L && byId.containsKey(pid)) {
                        visibleIds.add(pid);
                        pid = byId.get(pid).getParentId();
                    }
                }
            }
            groups = groups.stream().filter(g -> visibleIds.contains(g.getId())).toList();
        }
        List<GbCatalogChannelRel> rels = relMapper.selectList(new LambdaQueryWrapper<GbCatalogChannelRel>()
                .orderByAsc(GbCatalogChannelRel::getSortOrder, GbCatalogChannelRel::getCreateTime));

        // 批量查通道状态信息避免 N+1 查询
        Map<String, GbDeviceChannel> channelMap = deviceChannelMapper.selectList(null).stream()
                .collect(Collectors.toMap(
                        c -> c.getDeviceId() + "::" + c.getChannelId(),
                        c -> c,
                        (a, b) -> a));

        Map<Long, List<Map<String, Object>>> relsByGroup = new HashMap<>();
        for (GbCatalogChannelRel rel : rels) {
            GbDeviceChannel ch = channelMap.get(rel.getDeviceId() + "::" + rel.getChannelId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("relId", String.valueOf(rel.getId()));
            item.put("groupId", String.valueOf(rel.getGroupId()));
            item.put("deviceId", rel.getDeviceId());
            item.put("channelId", rel.getChannelId());
            item.put("originalName", ch != null ? ch.getChannelName() : rel.getChannelId());
            item.put("customName", rel.getCustomName());
            item.put("displayName", (rel.getCustomName() != null && !rel.getCustomName().isBlank())
                    ? rel.getCustomName()
                    : (ch != null && ch.getChannelName() != null ? ch.getChannelName() : rel.getChannelId()));
            item.put("customGbCode", rel.getCustomGbCode());
            item.put("onlineStatus", ch != null && ch.getOnlineStatus() != null ? ch.getOnlineStatus() : 0);
            item.put("ptzType", ch != null ? ch.getPtzType() : 3);
            relsByGroup.computeIfAbsent(rel.getGroupId(), k -> new ArrayList<>()).add(item);
        }

        Map<Long, Map<String, Object>> nodeMap = new LinkedHashMap<>();
        for (GbCatalogGroup g : groups) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("id", String.valueOf(g.getId()));
            node.put("groupCode", g.getGroupCode());
            node.put("groupName", g.getGroupName());
            node.put("parentId", String.valueOf(g.getParentId() != null ? g.getParentId() : 0L));
            node.put("parentCode", g.getParentCode());
            node.put("businessGroupId", g.getBusinessGroupId());
            node.put("sortOrder", g.getSortOrder());
            node.put("remark", g.getRemark());
            node.put("channels", relsByGroup.getOrDefault(g.getId(), new ArrayList<>()));
            node.put("children", new ArrayList<Map<String, Object>>());
            nodeMap.put(g.getId(), node);
        }

        List<Map<String, Object>> roots = new ArrayList<>();
        for (GbCatalogGroup g : groups) {
            Map<String, Object> node = nodeMap.get(g.getId());
            Long pid = g.getParentId();
            if (pid == null || pid == 0L || !nodeMap.containsKey(pid)) {
                roots.add(node);
            } else {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> children = (List<Map<String, Object>>) nodeMap.get(pid).get("children");
                children.add(node);
            }
        }
        return ApiResult.ok(roots);
    }

    /**
     * 新增或编辑编排目录节点（若未填写 20 位国标编码则按 215/216 规范自动生成）
     */
    @RequirePermission("device:manage")
    @PostMapping("/groups")
    public ApiResult<GbCatalogGroup> saveGroup(@RequestBody GbCatalogGroup req) {
        if (req.getGroupName() == null || req.getGroupName().isBlank()) {
            throw new BizException(400, "目录名称不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getParentId() == null) {
            req.setParentId(0L);
        }
        if (req.getSortOrder() == null) {
            req.setSortOrder(0);
        }

        GbCatalogGroup parent = (req.getParentId() > 0) ? groupMapper.selectById(req.getParentId()) : null;
        if (req.getId() == null) {
            if (req.getGroupCode() == null || req.getGroupCode().isBlank()) {
                req.setGroupCode(generateCatalogCode(parent == null));
            }
            if (parent == null) {
                req.setParentCode(sipProperties.getServerId());
                req.setBusinessGroupId(req.getGroupCode());
            } else {
                req.setParentCode(parent.getGroupCode());
                req.setBusinessGroupId(parent.getBusinessGroupId() != null
                        ? parent.getBusinessGroupId()
                        : parent.getGroupCode());
            }
            req.setCreateTime(now);
            groupMapper.insert(req);
        } else {
            GbCatalogGroup existing = groupMapper.selectById(req.getId());
            if (existing == null) {
                throw new BizException(404, "编排目录节点不存在");
            }
            existing.setGroupName(req.getGroupName());
            if (req.getGroupCode() != null && !req.getGroupCode().isBlank()) {
                existing.setGroupCode(req.getGroupCode());
            }
            existing.setSortOrder(req.getSortOrder());
            existing.setRemark(req.getRemark());
            existing.setUpdateTime(now);
            groupMapper.updateById(existing);
            return ApiResult.ok(existing);
        }
        return ApiResult.ok(req);
    }

    /**
     * 递归删除编排目录节点及其所有子节点与挂载关系
     */
    @RequirePermission("device:manage")
    @DeleteMapping("/groups/{id}")
    public ApiResult<Void> deleteGroup(@PathVariable Long id) {
        List<GbCatalogGroup> all = groupMapper.selectList(null);
        Set<Long> toDelete = new HashSet<>();
        collectDescendantIds(id, all, toDelete);
        if (!toDelete.isEmpty()) {
            relMapper.delete(new LambdaQueryWrapper<GbCatalogChannelRel>()
                    .in(GbCatalogChannelRel::getGroupId, toDelete));
            groupMapper.deleteBatchIds(toDelete);
        }
        return ApiResult.ok();
    }

    /**
     * 批量挂载通道到指定编排目录节点
     */
    @RequirePermission("device:manage")
    @PostMapping("/groups/{groupId}/channels")
    public ApiResult<Integer> bindChannels(@PathVariable Long groupId,
                                           @RequestBody List<ChannelMountRequest> items) {
        if (groupMapper.selectById(groupId) == null) {
            throw new BizException(404, "编排目录节点不存在");
        }
        int added = 0;
        LocalDateTime now = LocalDateTime.now();
        for (ChannelMountRequest item : items) {
            if (item.getDeviceId() == null || item.getChannelId() == null) {
                continue;
            }
            Long exists = relMapper.selectCount(new LambdaQueryWrapper<GbCatalogChannelRel>()
                    .eq(GbCatalogChannelRel::getGroupId, groupId)
                    .eq(GbCatalogChannelRel::getDeviceId, item.getDeviceId())
                    .eq(GbCatalogChannelRel::getChannelId, item.getChannelId()));
            if (exists != null && exists > 0) {
                continue;
            }
            GbCatalogChannelRel rel = new GbCatalogChannelRel();
            rel.setGroupId(groupId);
            rel.setDeviceId(item.getDeviceId());
            rel.setChannelId(item.getChannelId());
            rel.setCustomName(item.getCustomName());
            rel.setCustomGbCode(item.getCustomGbCode());
            rel.setSortOrder(0);
            rel.setCreateTime(now);
            relMapper.insert(rel);
            added++;
        }
        return ApiResult.ok(added);
    }

    /**
     * 修改已挂载通道的编排别名或映射编码
     */
    @RequirePermission("device:manage")
    @PutMapping("/relations/{relId}")
    public ApiResult<GbCatalogChannelRel> updateRelation(@PathVariable Long relId,
                                                         @RequestBody ChannelMountRequest req) {
        GbCatalogChannelRel rel = relMapper.selectById(relId);
        if (rel == null) {
            throw new BizException(404, "目录通道绑定关系不存在");
        }
        rel.setCustomName(req.getCustomName());
        rel.setCustomGbCode(req.getCustomGbCode());
        relMapper.updateById(rel);
        return ApiResult.ok(rel);
    }

    /**
     * 从编排目录移出通道
     */
    @RequirePermission("device:manage")
    @DeleteMapping("/relations/{relId}")
    public ApiResult<Void> unbindChannel(@PathVariable Long relId) {
        relMapper.deleteById(relId);
        return ApiResult.ok();
    }

    private void collectDescendantIds(Long rootId, List<GbCatalogGroup> all, Set<Long> out) {
        out.add(rootId);
        for (GbCatalogGroup g : all) {
            if (rootId.equals(g.getParentId()) && !out.contains(g.getId())) {
                collectDescendantIds(g.getId(), all, out);
            }
        }
    }

    /**
     * 生成符合 GB/T 28181 规范的 20 位虚拟目录编码：
     * 顶级业务分组使用 215，下级虚拟组织使用 216
     */
    private String generateCatalogCode(boolean isRootBusinessGroup) {
        String domain = sipProperties.getDomain();
        String prefix10 = (domain != null && domain.length() >= 10)
                ? domain.substring(0, 10)
                : String.format("%-10s", domain != null ? domain : "3402000000").replace(' ', '0');
        String typeCode = isRootBusinessGroup ? "215" : "216";
        for (int i = 0; i < 50; i++) {
            int seq = ThreadLocalRandom.current().nextInt(1, 9_999_999);
            String code = prefix10 + typeCode + String.format("%07d", seq);
            Long exists = groupMapper.selectCount(new LambdaQueryWrapper<GbCatalogGroup>()
                    .eq(GbCatalogGroup::getGroupCode, code));
            if (exists == null || exists == 0) {
                return code;
            }
        }
        return prefix10 + typeCode + String.format("%07d", System.currentTimeMillis() % 10_000_000);
    }

    @Data
    public static class ChannelMountRequest {
        private String deviceId;
        private String channelId;
        private String customName;
        private String customGbCode;
    }
}
