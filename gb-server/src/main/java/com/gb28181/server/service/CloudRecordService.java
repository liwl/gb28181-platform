package com.gb28181.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.domain.entity.GbCloudRecord;
import com.gb28181.domain.entity.GbMediaServer;
import com.gb28181.domain.entity.GbRecordPlan;
import com.gb28181.domain.mapper.GbCloudRecordMapper;
import com.gb28181.domain.mapper.GbRecordPlanMapper;
import com.gb28181.media.client.ZlmRestClient;
import com.gb28181.media.event.CloudRecordCreatedEvent;
import com.gb28181.media.model.PlayUrlResult;
import com.gb28181.media.service.MediaNodeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 云端录像计划编排、ZLM 录制启停、on_record_mp4 自动索引入库与超期循环清理服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CloudRecordService {

    private final GbRecordPlanMapper planMapper;
    private final GbCloudRecordMapper cloudRecordMapper;
    private final StreamPlayService streamPlayService;
    private final MediaNodeService mediaNodeService;
    private final ZlmRestClient zlmRestClient;

    /**
     * 手动或按计划触发指定通道开启云端 MP4 录制
     */
    public PlayUrlResult startCloudRecord(String deviceId, String channelId, int sliceSeconds) {
        try {
            PlayUrlResult playUrl = streamPlayService.startLivePlay(deviceId, channelId, 0)
                    .get(12, TimeUnit.SECONDS);
            GbMediaServer node = mediaNodeService.findByServerId(playUrl.getMediaServerId());
            if (node == null) {
                throw new BizException(503, "未找到对应流媒体节点");
            }
            boolean ok = zlmRestClient.startRecord(node, playUrl.getApp(), playUrl.getStreamId(), sliceSeconds);
            if (!ok) {
                throw new BizException(502, "ZLM 开启云端录制失败，请检查 ZLM 录制目录权限");
            }
            return playUrl;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(500, "开启云端录像失败: " + e.getMessage(), e);
        }
    }

    public void stopCloudRecord(String deviceId, String channelId) {
        String streamId = deviceId + "_" + channelId;
        GbMediaServer node = mediaNodeService.selectNode(null);
        zlmRestClient.stopRecord(node, "rtp", streamId);
    }

    /**
     * 监听 ZLM on_record_mp4 事件，自动将新生成的 MP4 切片落库并计算 SM3 完整性摘要
     */
    @EventListener
    public void onCloudRecordCreated(CloudRecordCreatedEvent event) {
        try {
            GbCloudRecord rec = new GbCloudRecord();
            rec.setTenantId(1L);
            rec.setApp(event.getApp());
            rec.setStreamId(event.getStreamId());

            String[] parts = event.getStreamId().split("_");
            if (parts.length >= 2) {
                rec.setDeviceId(parts[0]);
                rec.setChannelId(parts[1]);
            }

            rec.setMediaServerId(event.getMediaServerId());
            rec.setFileName(event.getFileName());
            rec.setFilePath(event.getFilePath());

            GbMediaServer node = mediaNodeService.findByServerId(event.getMediaServerId());
            if (node != null && event.getUrlPath() != null && !event.getUrlPath().isBlank()) {
                String normalizedPath = event.getUrlPath().startsWith("/")
                        ? event.getUrlPath()
                        : "/" + event.getUrlPath();
                rec.setPlayUrl(String.format("http://%s:%d%s",
                        node.getStreamIp(), node.getHttpPort(), normalizedPath));
            }
            rec.setFileSize(event.getFileSize());
            long durationMs = (long) (event.getDurationSec() * 1000);
            rec.setDurationMs(durationMs);

            LocalDateTime startTime = LocalDateTime.ofInstant(
                    Instant.ofEpochSecond(event.getStartEpochSec()), ZoneId.systemDefault());
            rec.setStartTime(startTime);
            rec.setEndTime(startTime.plusSeconds((long) Math.ceil(event.getDurationSec())));
            rec.setRecordSource("PLAN");
            rec.setSm3Hash(DigestAuthHelper.sm3Hex(
                    rec.getStreamId() + "|" + rec.getFileName() + "|" + rec.getFileSize() + "|" + rec.getStartTime()));
            rec.setCreateTime(LocalDateTime.now());
            cloudRecordMapper.insert(rec);
            log.info("云端录像切片已入库: stream={}, file={}, size={}B",
                    rec.getStreamId(), rec.getFileName(), rec.getFileSize());
        } catch (Exception e) {
            log.warn("云端录像切片入库失败: {}", e.getMessage());
        }
    }

    /**
     * 每 10 分钟巡检一次录像计划与超期录像清理
     */
    @Scheduled(fixedDelay = 600_000)
    public void scheduledPlanAndRetention() {
        List<GbRecordPlan> plans = planMapper.selectList(new LambdaQueryWrapper<GbRecordPlan>()
                .eq(GbRecordPlan::getEnabled, 1));
        DayOfWeek today = LocalDateTime.now().getDayOfWeek();
        boolean isWorkday = today != DayOfWeek.SATURDAY && today != DayOfWeek.SUNDAY;

        for (GbRecordPlan plan : plans) {
            // 1. 清理超出保留天数的历史索引
            int keepDays = plan.getRetentionDays() != null && plan.getRetentionDays() > 0 ? plan.getRetentionDays() : 30;
            LocalDateTime expireBefore = LocalDateTime.now().minusDays(keepDays);
            int cleaned = cloudRecordMapper.delete(new LambdaQueryWrapper<GbCloudRecord>()
                    .eq(GbCloudRecord::getDeviceId, plan.getDeviceId())
                    .eq(GbCloudRecord::getChannelId, plan.getChannelId())
                    .lt(GbCloudRecord::getEndTime, expireBefore));
            if (cleaned > 0) {
                log.info("录像计划 [{}] 自动清理 {} 条过期云端录像索引 (保留{}天)",
                        plan.getPlanName(), cleaned, keepDays);
            }

            // 2. 触发全天/工作日录像保活
            boolean shouldRecord = "ALL_DAY".equalsIgnoreCase(plan.getPlanType())
                    || ("WORKDAY".equalsIgnoreCase(plan.getPlanType()) && isWorkday);
            if (shouldRecord) {
                try {
                    startCloudRecord(plan.getDeviceId(), plan.getChannelId(),
                            plan.getSliceSeconds() != null ? plan.getSliceSeconds() : 300);
                } catch (Exception e) {
                    log.debug("定时录像计划保活跳过(设备可能离线): plan={}, err={}", plan.getPlanName(), e.getMessage());
                }
            }
        }
    }
}
