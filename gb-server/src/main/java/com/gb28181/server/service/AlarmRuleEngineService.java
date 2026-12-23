package com.gb28181.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.util.PtzCommandBuilder;
import com.gb28181.domain.entity.GbAlarmRecord;
import com.gb28181.domain.entity.GbAlarmRule;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.mapper.GbAlarmRuleMapper;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.server.ws.TvWallWebSocketHandler;
import com.gb28181.sip.event.AlarmReceivedEvent;
import com.gb28181.sip.service.SipCommandSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 告警联动规则引擎：监听国标实时告警事件，自动匹配规则并触发：
 * 1. 自动云端 MP4 录像留证
 * 2. 自动调用球机预置位追踪
 * 3. 自动向指定电视墙推送告警弹屏事件
 * 4. 自动推送 Webhook（钉钉 / 企业微信 / 第三方应急系统）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlarmRuleEngineService {

    private final GbAlarmRuleMapper ruleMapper;
    private final GbDeviceMapper deviceMapper;
    private final CloudRecordService cloudRecordService;
    private final SipCommandSender sipCommandSender;
    private final TvWallWebSocketHandler tvWallWebSocketHandler;

    private final RestClient restClient = RestClient.builder().build();

    @EventListener
    public void onAlarmReceived(AlarmReceivedEvent event) {
        GbAlarmRecord alarm = event.getAlarmRecord();
        if (alarm == null) {
            return;
        }
        CompletableFuture.runAsync(() -> executeMatchedRules(alarm));
    }

    private void executeMatchedRules(GbAlarmRecord alarm) {
        TenantContextHolder.setIgnore(true);
        try {
            List<GbAlarmRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<GbAlarmRule>()
                    .eq(GbAlarmRule::getEnabled, 1));
            for (GbAlarmRule rule : rules) {
                if (!matches(rule, alarm)) {
                    continue;
                }
                log.info("告警命中联动规则 [{}]: deviceId={}, channelId={}, priority={}",
                        rule.getRuleName(), alarm.getDeviceId(), alarm.getChannelId(), alarm.getAlarmPriority());
                triggerRuleActions(rule, alarm);
            }
        } catch (Exception e) {
            log.warn("执行告警联动规则异常: err={}", e.getMessage());
        } finally {
            TenantContextHolder.clear();
        }
    }

    private boolean matches(GbAlarmRule rule, GbAlarmRecord alarm) {
        if (rule.getTenantId() != null && alarm.getTenantId() != null
                && !rule.getTenantId().equals(alarm.getTenantId())) {
            return false;
        }
        if (rule.getDeviceId() != null && !rule.getDeviceId().isBlank()
                && !rule.getDeviceId().equals(alarm.getDeviceId())) {
            return false;
        }
        if (rule.getChannelId() != null && !rule.getChannelId().isBlank()
                && !rule.getChannelId().equals(alarm.getChannelId())) {
            return false;
        }
        int priority = alarm.getAlarmPriority() != null ? alarm.getAlarmPriority() : 4;
        int threshold = rule.getMinPriority() != null ? rule.getMinPriority() : 4;
        if (priority > threshold) {
            return false;
        }
        if (rule.getAlarmMethod() != null && alarm.getAlarmMethod() != null
                && !rule.getAlarmMethod().equals(alarm.getAlarmMethod())) {
            return false;
        }
        return true;
    }

    private void triggerRuleActions(GbAlarmRule rule, GbAlarmRecord alarm) {
        String deviceId = alarm.getDeviceId();
        String channelId = (alarm.getChannelId() != null && !alarm.getChannelId().isBlank())
                ? alarm.getChannelId() : deviceId;

        // 1. 自动开启云端录像
        if (Integer.valueOf(1).equals(rule.getAutoCloudRecord()) && deviceId != null) {
            try {
                cloudRecordService.startCloudRecord(deviceId, channelId, 180);
            } catch (Exception e) {
                log.warn("告警联动开启云录像失败: rule={}, err={}", rule.getRuleName(), e.getMessage());
            }
        }

        // 2. 自动调用球机预置位
        if (rule.getAutoPtzPreset() != null && rule.getAutoPtzPreset() > 0 && deviceId != null) {
            try {
                GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                        .eq(GbDevice::getDeviceId, deviceId));
                if (device != null && Integer.valueOf(1).equals(device.getOnlineStatus())) {
                    String hex = PtzCommandBuilder.buildPresetCommand(
                            PtzCommandBuilder.CMD_PRESET_CALL, rule.getAutoPtzPreset());
                    sipCommandSender.sendPtzControl(device, channelId, hex);
                }
            } catch (Exception e) {
                log.warn("告警联动调用预置位失败: rule={}, err={}", rule.getRuleName(), e.getMessage());
            }
        }

        // 3. 自动推送电视墙大屏告警弹屏
        if (rule.getAutoTvwallCode() != null && !rule.getAutoTvwallCode().isBlank()) {
            Map<String, Object> popup = new LinkedHashMap<>();
            popup.put("deviceId", deviceId);
            popup.put("channelId", channelId);
            popup.put("alarmId", alarm.getId() != null ? String.valueOf(alarm.getId()) : "");
            popup.put("alarmPriority", alarm.getAlarmPriority());
            popup.put("alarmDesc", alarm.getAlarmDesc() != null ? alarm.getAlarmDesc() : "触发联动告警");
            popup.put("ruleName", rule.getRuleName());
            tvWallWebSocketHandler.broadcastToWall(rule.getAutoTvwallCode(), "ALARM_POPUP", popup);
        }

        // 4. 自动推送外部 Webhook
        if (rule.getWebhookUrl() != null && !rule.getWebhookUrl().isBlank()) {
            try {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("msgtype", "text");
                body.put("ruleName", rule.getRuleName());
                body.put("deviceId", deviceId);
                body.put("channelId", channelId);
                body.put("alarmPriority", alarm.getAlarmPriority());
                body.put("alarmDesc", alarm.getAlarmDesc());
                body.put("alarmTime", alarm.getAlarmTime() != null ? alarm.getAlarmTime().toString() : "");
                body.put("text", Map.of("content",
                        String.format("[国标告警联动:%s] 设备:%s 通道:%s 级别:%s级 描述:%s",
                                rule.getRuleName(), deviceId, channelId, alarm.getAlarmPriority(), alarm.getAlarmDesc())));
                restClient.post()
                        .uri(rule.getWebhookUrl())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .toBodilessEntity();
            } catch (Exception e) {
                log.warn("告警联动推送 Webhook 失败: url={}, err={}", rule.getWebhookUrl(), e.getMessage());
            }
        }
    }
}
