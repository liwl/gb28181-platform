package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbCloudRecord;
import com.gb28181.domain.entity.GbRecordPlan;
import com.gb28181.domain.mapper.GbCloudRecordMapper;
import com.gb28181.domain.mapper.GbRecordPlanMapper;
import com.gb28181.media.model.PlayUrlResult;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.CloudRecordService;
import com.gb28181.server.service.LicenseService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 云端录像计划与云端 MP4 切片检索管理接口
 */
@RestController
@RequestMapping("/api/v1/cloud-records")
@RequiredArgsConstructor
public class CloudRecordController {

    private final GbRecordPlanMapper planMapper;
    private final GbCloudRecordMapper cloudRecordMapper;
    private final CloudRecordService cloudRecordService;
    private final LicenseService licenseService;

    @GetMapping("/plans")
    public ApiResult<List<GbRecordPlan>> listPlans() {
        return ApiResult.ok(planMapper.selectList(new LambdaQueryWrapper<GbRecordPlan>()
                .orderByDesc(GbRecordPlan::getUpdateTime)));
    }

    @RequirePermission("device:manage")
    @PostMapping("/plans")
    public ApiResult<GbRecordPlan> savePlan(@RequestBody GbRecordPlan plan) {
        licenseService.assertModuleEnabled("CLOUD_RECORD");
        LocalDateTime now = LocalDateTime.now();
        plan.setUpdateTime(now);
        if (plan.getTenantId() == null) {
            plan.setTenantId(1L);
        }
        if (plan.getRetentionDays() == null || plan.getRetentionDays() < 1) {
            plan.setRetentionDays(30);
        }
        if (plan.getSliceSeconds() == null || plan.getSliceSeconds() < 30) {
            plan.setSliceSeconds(300);
        }
        if (plan.getId() == null) {
            plan.setCreateTime(now);
            if (plan.getEnabled() == null) {
                plan.setEnabled(1);
            }
            planMapper.insert(plan);
        } else {
            planMapper.updateById(plan);
        }
        return ApiResult.ok(plan);
    }

    @RequirePermission("device:manage")
    @DeleteMapping("/plans/{id}")
    public ApiResult<Void> deletePlan(@PathVariable Long id) {
        planMapper.deleteById(id);
        return ApiResult.ok();
    }

    @RequirePermission("device:manage")
    @PostMapping("/start/{deviceId}/{channelId}")
    public ApiResult<PlayUrlResult> startRecord(@PathVariable String deviceId,
                                                @PathVariable String channelId,
                                                @RequestParam(defaultValue = "300") int sliceSeconds) {
        licenseService.assertModuleEnabled("CLOUD_RECORD");
        return ApiResult.ok(cloudRecordService.startCloudRecord(deviceId, channelId, sliceSeconds));
    }

    @RequirePermission("device:manage")
    @PostMapping("/stop/{deviceId}/{channelId}")
    public ApiResult<Void> stopRecord(@PathVariable String deviceId, @PathVariable String channelId) {
        cloudRecordService.stopCloudRecord(deviceId, channelId);
        return ApiResult.ok();
    }

    @RequirePermission("video:playback")
    @GetMapping("/files")
    public ApiResult<Page<GbCloudRecord>> pageCloudFiles(@RequestParam(defaultValue = "1") long pageNum,
                                                         @RequestParam(defaultValue = "20") long pageSize,
                                                         @RequestParam(required = false) String deviceId,
                                                         @RequestParam(required = false) String channelId) {
        LambdaQueryWrapper<GbCloudRecord> wrapper = new LambdaQueryWrapper<>();
        if (deviceId != null && !deviceId.isBlank()) {
            wrapper.eq(GbCloudRecord::getDeviceId, deviceId);
        }
        if (channelId != null && !channelId.isBlank()) {
            wrapper.eq(GbCloudRecord::getChannelId, channelId);
        }
        wrapper.orderByDesc(GbCloudRecord::getStartTime);
        return ApiResult.ok(cloudRecordMapper.selectPage(new Page<>(pageNum, pageSize), wrapper));
    }

    @DeleteMapping("/files/{id}")
    public ApiResult<Void> deleteFile(@PathVariable Long id) {
        cloudRecordMapper.deleteById(id);
        return ApiResult.ok();
    }
}
