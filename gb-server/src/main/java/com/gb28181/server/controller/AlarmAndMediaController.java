package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbAlarmRecord;
import com.gb28181.domain.entity.GbAlarmRule;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.entity.GbMediaServer;
import com.gb28181.domain.mapper.GbAlarmRecordMapper;
import com.gb28181.domain.mapper.GbAlarmRuleMapper;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.domain.mapper.GbMediaServerMapper;
import com.gb28181.server.security.AuthAndAuditInterceptor;
import com.gb28181.server.security.AuthService;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.sip.service.SipCommandSender;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 告警处置闭环、设备布防撤防、告警联动规则引擎与流媒体节点管理接口
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AlarmAndMediaController {

    private final GbAlarmRecordMapper alarmRecordMapper;
    private final GbAlarmRuleMapper alarmRuleMapper;
    private final GbDeviceMapper deviceMapper;
    private final GbMediaServerMapper mediaServerMapper;
    private final SipCommandSender sipCommandSender;

    // ==================== 1. 告警记录查询与工单处置闭环 ====================

    @GetMapping("/alarms")
    public ApiResult<Page<GbAlarmRecord>> pageAlarms(@RequestParam(defaultValue = "1") long pageNum,
                                                     @RequestParam(defaultValue = "20") long pageSize,
                                                     @RequestParam(required = false) String deviceId,
                                                     @RequestParam(required = false) Integer handleStatus,
                                                     @RequestParam(required = false) Integer maxPriority) {
        LambdaQueryWrapper<GbAlarmRecord> wrapper = new LambdaQueryWrapper<>();
        if (deviceId != null && !deviceId.isBlank()) {
            wrapper.eq(GbAlarmRecord::getDeviceId, deviceId);
        }
        if (handleStatus != null) {
            wrapper.eq(GbAlarmRecord::getHandleStatus, handleStatus);
        }
        if (maxPriority != null) {
            wrapper.le(GbAlarmRecord::getAlarmPriority, maxPriority);
        }
        wrapper.orderByDesc(GbAlarmRecord::getAlarmTime);
        return ApiResult.ok(alarmRecordMapper.selectPage(new Page<>(pageNum, pageSize), wrapper));
    }

    @GetMapping("/alarms/summary")
    public ApiResult<Map<String, Long>> alarmSummary() {
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        long todayTotal = alarmRecordMapper.selectCount(new LambdaQueryWrapper<GbAlarmRecord>()
                .ge(GbAlarmRecord::getAlarmTime, todayStart));
        long pending = alarmRecordMapper.selectCount(new LambdaQueryWrapper<GbAlarmRecord>()
                .eq(GbAlarmRecord::getHandleStatus, 0));
        long highPriorityPending = alarmRecordMapper.selectCount(new LambdaQueryWrapper<GbAlarmRecord>()
                .eq(GbAlarmRecord::getHandleStatus, 0)
                .le(GbAlarmRecord::getAlarmPriority, 2));
        long confirmed = alarmRecordMapper.selectCount(new LambdaQueryWrapper<GbAlarmRecord>()
                .eq(GbAlarmRecord::getHandleStatus, 1));
        long falseAlarm = alarmRecordMapper.selectCount(new LambdaQueryWrapper<GbAlarmRecord>()
                .eq(GbAlarmRecord::getHandleStatus, 2));

        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("todayTotal", todayTotal);
        stats.put("pending", pending);
        stats.put("highPriorityPending", highPriorityPending);
        stats.put("confirmed", confirmed);
        stats.put("falseAlarm", falseAlarm);
        return ApiResult.ok(stats);
    }

    @PutMapping("/alarms/{id}/handle")
    public ApiResult<GbAlarmRecord> handleAlarm(@PathVariable Long id,
                                                @RequestBody AlarmHandleRequest req,
                                                HttpServletRequest request) {
        GbAlarmRecord record = alarmRecordMapper.selectById(id);
        if (record == null) {
            throw new BizException(404, "告警记录不存在");
        }
        record.setHandleStatus(req.getHandleStatus() != null ? req.getHandleStatus() : 1);
        record.setHandleRemark(req.getHandleRemark());
        record.setHandlerName(currentUsername(request));
        record.setHandleTime(LocalDateTime.now());
        alarmRecordMapper.updateById(record);
        return ApiResult.ok(record);
    }

    @PostMapping("/alarms/batch-confirm")
    public ApiResult<Integer> batchConfirm(@RequestBody(required = false) AlarmHandleRequest req,
                                           HttpServletRequest request) {
        List<GbAlarmRecord> pendingList = alarmRecordMapper.selectList(new LambdaQueryWrapper<GbAlarmRecord>()
                .eq(GbAlarmRecord::getHandleStatus, 0));
        LocalDateTime now = LocalDateTime.now();
        String user = currentUsername(request);
        String remark = (req != null && req.getHandleRemark() != null) ? req.getHandleRemark() : "批量一键确认";
        for (GbAlarmRecord r : pendingList) {
            r.setHandleStatus(1);
            r.setHandlerName(user);
            r.setHandleTime(now);
            r.setHandleRemark(remark);
            alarmRecordMapper.updateById(r);
        }
        return ApiResult.ok(pendingList.size());
    }

    /**
     * 向国标设备下发布防 (SetGuard) / 撤防 (ResetGuard) 指令
     */
    @RequirePermission("device:manage")
    @PostMapping("/alarms/guard/{deviceId}")
    public ApiResult<Void> controlGuard(@PathVariable String deviceId,
                                        @RequestParam(required = false) String channelId,
                                        @RequestParam boolean setGuard) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        if (device == null || device.getOnlineStatus() == null || device.getOnlineStatus() != 1) {
            throw new BizException(409, "设备不存在或已离线");
        }
        sipCommandSender.sendGuardCommand(device, channelId, setGuard);
        return ApiResult.ok();
    }

    // ==================== 2. 告警联动规则引擎 CRUD ====================

    @GetMapping("/alarm-rules")
    public ApiResult<List<GbAlarmRule>> listAlarmRules() {
        return ApiResult.ok(alarmRuleMapper.selectList(new LambdaQueryWrapper<GbAlarmRule>()
                .orderByDesc(GbAlarmRule::getUpdateTime)));
    }

    @RequirePermission("device:manage")
    @PostMapping("/alarm-rules")
    public ApiResult<GbAlarmRule> saveAlarmRule(@RequestBody GbAlarmRule req) {
        if (req.getRuleName() == null || req.getRuleName().isBlank()) {
            throw new BizException(400, "联动规则名称不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getTenantId() == null) {
            Long tid = TenantContextHolder.getTenantId();
            req.setTenantId(tid != null ? tid : 1L);
        }
        if (req.getMinPriority() == null) req.setMinPriority(4);
        if (req.getAutoCloudRecord() == null) req.setAutoCloudRecord(1);
        if (req.getAutoSnapshot() == null) req.setAutoSnapshot(0);
        if (req.getEnabled() == null) req.setEnabled(1);
        if (req.getId() == null) {
            req.setCreateTime(now);
            alarmRuleMapper.insert(req);
        } else {
            alarmRuleMapper.updateById(req);
        }
        return ApiResult.ok(req);
    }

    @RequirePermission("device:manage")
    @DeleteMapping("/alarm-rules/{id}")
    public ApiResult<Void> deleteAlarmRule(@PathVariable Long id) {
        alarmRuleMapper.deleteById(id);
        return ApiResult.ok();
    }

    // ==================== 3. 流媒体节点管理 ====================

    @GetMapping("/media-servers")
    public ApiResult<List<GbMediaServer>> listMediaServers() {
        return ApiResult.ok(mediaServerMapper.selectList(new LambdaQueryWrapper<GbMediaServer>()
                .orderByDesc(GbMediaServer::getWeight)));
    }

    @RequirePermission("device:manage")
    @PostMapping("/media-servers")
    public ApiResult<GbMediaServer> saveMediaServer(@RequestBody GbMediaServer server) {
        LocalDateTime now = LocalDateTime.now();
        server.setUpdateTime(now);

        GbMediaServer existing = null;
        if (server.getId() != null) {
            existing = mediaServerMapper.selectById(server.getId());
        }
        if (existing == null && server.getServerId() != null && !server.getServerId().isBlank()) {
            existing = mediaServerMapper.selectOne(new LambdaQueryWrapper<GbMediaServer>()
                    .eq(GbMediaServer::getServerId, server.getServerId()));
        }

        if (existing == null) {
            server.setId(null);
            server.setCreateTime(now);
            if (server.getOnlineStatus() == null) {
                server.setOnlineStatus(1);
            }
            mediaServerMapper.insert(server);
        } else {
            server.setId(existing.getId());
            if (server.getCreateTime() == null) {
                server.setCreateTime(existing.getCreateTime());
            }
            mediaServerMapper.updateById(server);
        }
        return ApiResult.ok(server);
    }

    @RequirePermission("device:manage")
    @DeleteMapping("/media-servers/{id}")
    public ApiResult<Void> deleteMediaServer(@PathVariable Long id) {
        mediaServerMapper.deleteById(id);
        return ApiResult.ok();
    }

    private String currentUsername(HttpServletRequest request) {
        Object attr = request.getAttribute(AuthAndAuditInterceptor.ATTR_USER);
        if (attr instanceof AuthService.UserPrincipal u && u.getUsername() != null) {
            return u.getUsername();
        }
        return "admin";
    }

    @Data
    public static class AlarmHandleRequest {
        private Integer handleStatus;
        private String handleRemark;
    }
}
