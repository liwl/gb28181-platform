package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbPreviewPreset;
import com.gb28181.domain.mapper.GbPreviewPresetMapper;
import com.gb28181.server.security.AuthAndAuditInterceptor;
import com.gb28181.server.security.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 实时预览持久化管理接口：视图预案收藏、定时轮巡方案、通道预置位命名列表（支持个人私有/租户公共共享）
 */
@RestController
@RequestMapping("/api/v1/preview-presets")
@RequiredArgsConstructor
public class PreviewPresetController {

    private final GbPreviewPresetMapper presetMapper;

    @GetMapping
    public ApiResult<List<GbPreviewPreset>> list(@RequestParam String presetType,
                                                 @RequestParam(required = false) String deviceId,
                                                 @RequestParam(required = false) String channelId,
                                                 HttpServletRequest request) {
        String username = currentUsername(request);
        LambdaQueryWrapper<GbPreviewPreset> wrapper = new LambdaQueryWrapper<GbPreviewPreset>()
                .eq(GbPreviewPreset::getPresetType, presetType.toUpperCase())
                .and(w -> w.eq(GbPreviewPreset::getIsShared, 1).or().eq(GbPreviewPreset::getOwnerUser, username));

        if (deviceId != null && !deviceId.isBlank()) {
            wrapper.eq(GbPreviewPreset::getDeviceId, deviceId);
        }
        if (channelId != null && !channelId.isBlank()) {
            wrapper.eq(GbPreviewPreset::getChannelId, channelId);
        }
        if ("PTZ_PRESET".equalsIgnoreCase(presetType)) {
            wrapper.orderByAsc(GbPreviewPreset::getPresetIndex);
        } else {
            wrapper.orderByDesc(GbPreviewPreset::getUpdateTime);
        }
        return ApiResult.ok(presetMapper.selectList(wrapper));
    }

    @PostMapping
    public ApiResult<GbPreviewPreset> save(@RequestBody GbPreviewPreset req, HttpServletRequest request) {
        if (req.getPresetType() == null || req.getPresetType().isBlank()
                || req.getPresetName() == null || req.getPresetName().isBlank()) {
            throw new BizException(400, "预案类型与名称不能为空");
        }
        String username = currentUsername(request);
        LocalDateTime now = LocalDateTime.now();
        req.setPresetType(req.getPresetType().toUpperCase());
        req.setUpdateTime(now);
        if (req.getIsShared() == null) {
            req.setIsShared(1);
        }
        if (req.getTenantId() == null) {
            Long tid = TenantContextHolder.getTenantId();
            req.setTenantId(tid != null ? tid : 1L);
        }

        // 预置位按同设备+同通道+同编号幂等覆盖
        if ("PTZ_PRESET".equals(req.getPresetType())
                && req.getId() == null
                && req.getDeviceId() != null
                && req.getChannelId() != null
                && req.getPresetIndex() != null) {
            GbPreviewPreset existing = presetMapper.selectOne(new LambdaQueryWrapper<GbPreviewPreset>()
                    .eq(GbPreviewPreset::getPresetType, "PTZ_PRESET")
                    .eq(GbPreviewPreset::getDeviceId, req.getDeviceId())
                    .eq(GbPreviewPreset::getChannelId, req.getChannelId())
                    .eq(GbPreviewPreset::getPresetIndex, req.getPresetIndex()));
            if (existing != null) {
                existing.setPresetName(req.getPresetName());
                existing.setIsShared(req.getIsShared());
                existing.setUpdateTime(now);
                presetMapper.updateById(existing);
                return ApiResult.ok(existing);
            }
        }

        if (req.getId() == null) {
            req.setOwnerUser(username);
            req.setCreateTime(now);
            presetMapper.insert(req);
        } else {
            presetMapper.updateById(req);
        }
        return ApiResult.ok(req);
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        presetMapper.deleteById(id);
        return ApiResult.ok();
    }

    @DeleteMapping("/ptz-item")
    public ApiResult<Void> deletePtzItem(@RequestParam String deviceId,
                                         @RequestParam String channelId,
                                         @RequestParam int presetIndex) {
        presetMapper.delete(new LambdaQueryWrapper<GbPreviewPreset>()
                .eq(GbPreviewPreset::getPresetType, "PTZ_PRESET")
                .eq(GbPreviewPreset::getDeviceId, deviceId)
                .eq(GbPreviewPreset::getChannelId, channelId)
                .eq(GbPreviewPreset::getPresetIndex, presetIndex));
        return ApiResult.ok();
    }

    private String currentUsername(HttpServletRequest request) {
        Object attr = request.getAttribute(AuthAndAuditInterceptor.ATTR_USER);
        if (attr instanceof AuthService.UserPrincipal u && u.getUsername() != null) {
            return u.getUsername();
        }
        return "admin";
    }
}
