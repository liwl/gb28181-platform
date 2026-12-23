package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbCloudRecord;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.mapper.GbCloudRecordMapper;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.domain.model.GbRecordItem;
import com.gb28181.domain.model.GbStreamSession;
import com.gb28181.media.config.MediaProperties;
import com.gb28181.media.model.PlayUrlResult;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.StreamPlayService;
import com.gb28181.sip.service.SipCommandSender;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 实时预览、融合录像检索（设备端+云端）、多路历史回放、MANSRTSP 播放控制及国标倍速下载接口
 */
@RestController
@RequestMapping("/api/v1/stream")
@RequiredArgsConstructor
public class PreviewPlaybackController {

    private final StreamPlayService streamPlayService;
    private final MediaProperties mediaProperties;
    private final GbDeviceMapper deviceMapper;
    private final GbCloudRecordMapper cloudRecordMapper;
    private final SipCommandSender sipCommandSender;

    @GetMapping("/active")
    public ApiResult<List<GbStreamSession>> listActiveStreams() {
        return ApiResult.ok(streamPlayService.listActiveStreams());
    }

    /**
     * 检索设备端历史录像列表 (RecordInfo)
     */
    @RequirePermission("video:playback")
    @GetMapping("/records/{deviceId}/{channelId}")
    public DeferredResult<ApiResult<List<GbRecordItem>>> queryRecords(@PathVariable String deviceId,
                                                                      @PathVariable String channelId,
                                                                      @RequestParam String startTime,
                                                                      @RequestParam String endTime,
                                                                      @RequestParam(defaultValue = "all") String recordType) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        if (device == null || device.getOnlineStatus() == null || device.getOnlineStatus() != 1) {
            throw new BizException(409, "设备不存在或当前不在线");
        }
        CompletableFuture<List<GbRecordItem>> future =
                sipCommandSender.queryRecordInfo(device, channelId, startTime, endTime, recordType);
        DeferredResult<ApiResult<List<GbRecordItem>>> deferred = new DeferredResult<>(
                10_000L, ApiResult.ok(List.of()));
        future.whenComplete((items, ex) -> {
            if (ex != null) {
                deferred.setResult(ApiResult.fail(500, ex.getMessage()));
            } else {
                if (items != null) {
                    items.forEach(i -> i.setSource("DEVICE"));
                }
                deferred.setResult(ApiResult.ok(items));
            }
        });
        return deferred;
    }

    /**
     * 跨源融合检索：自动合并【平台云端 MP4 录像】与【设备端 GB28181 录像】到统一时间轴
     *
     * @param sourceFilter ALL / DEVICE / CLOUD
     */
    @RequirePermission("video:playback")
    @GetMapping("/unified-records/{deviceId}/{channelId}")
    public DeferredResult<ApiResult<List<GbRecordItem>>> queryUnifiedRecords(
            @PathVariable String deviceId,
            @PathVariable String channelId,
            @RequestParam String startTime,
            @RequestParam String endTime,
            @RequestParam(defaultValue = "ALL") String sourceFilter,
            @RequestParam(defaultValue = "all") String recordType) {

        List<GbRecordItem> cloudItems = new ArrayList<>();
        if (!"DEVICE".equalsIgnoreCase(sourceFilter)) {
            LocalDateTime startDt = parseIso(startTime, LocalDateTime.now().withHour(0).withMinute(0).withSecond(0));
            LocalDateTime endDt = parseIso(endTime, LocalDateTime.now().withHour(23).withMinute(59).withSecond(59));
            List<GbCloudRecord> cloudRows = cloudRecordMapper.selectList(new LambdaQueryWrapper<GbCloudRecord>()
                    .eq(GbCloudRecord::getDeviceId, deviceId)
                    .eq(GbCloudRecord::getChannelId, channelId)
                    .ge(GbCloudRecord::getStartTime, startDt)
                    .le(GbCloudRecord::getStartTime, endDt)
                    .orderByAsc(GbCloudRecord::getStartTime));
            DateTimeFormatter fmt = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
            for (GbCloudRecord c : cloudRows) {
                GbRecordItem item = new GbRecordItem();
                item.setDeviceId(deviceId);
                item.setChannelId(channelId);
                item.setName(c.getFileName());
                item.setStartTime(c.getStartTime() != null ? c.getStartTime().format(fmt) : startTime);
                item.setEndTime(c.getEndTime() != null ? c.getEndTime().format(fmt) : endTime);
                if (c.getStartTime() != null) {
                    item.setStartEpochSec(c.getStartTime().atZone(ZoneId.systemDefault()).toEpochSecond());
                }
                if (c.getEndTime() != null) {
                    item.setEndEpochSec(c.getEndTime().atZone(ZoneId.systemDefault()).toEpochSecond());
                } else if (item.getStartEpochSec() != null && c.getDurationMs() != null) {
                    item.setEndEpochSec(item.getStartEpochSec() + Math.max(1, c.getDurationMs() / 1000));
                }
                item.setFileSize(c.getFileSize());
                item.setRecordType(c.getRecordSource() != null ? c.getRecordSource().toLowerCase() : "cloud");
                item.setSource("CLOUD");
                item.setPlayUrl(c.getPlayUrl());
                cloudItems.add(item);
            }
        }

        // 若只需云端录像或设备当前离线，直接返回云端录像列表（离线也能查云存）
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        boolean needDevice = !"CLOUD".equalsIgnoreCase(sourceFilter)
                && device != null && device.getOnlineStatus() != null && device.getOnlineStatus() == 1;

        DeferredResult<ApiResult<List<GbRecordItem>>> deferred = new DeferredResult<>(
                10_000L, ApiResult.ok(cloudItems));
        if (!needDevice) {
            deferred.setResult(ApiResult.ok(cloudItems));
            return deferred;
        }

        CompletableFuture<List<GbRecordItem>> future =
                sipCommandSender.queryRecordInfo(device, channelId, startTime, endTime, recordType);
        future.whenComplete((devItems, ex) -> {
            List<GbRecordItem> merged = new ArrayList<>(cloudItems);
            if (ex == null && devItems != null) {
                for (GbRecordItem d : devItems) {
                    d.setSource("DEVICE");
                    merged.add(d);
                }
            }
            merged.sort(Comparator.comparingLong(r -> r.getStartEpochSec() != null ? r.getStartEpochSec() : 0L));
            deferred.setResult(ApiResult.ok(merged));
        });
        return deferred;
    }

    @RequirePermission("video:playback")
    @PostMapping("/playback/control/{streamId}")
    public ApiResult<Void> controlPlayback(@PathVariable String streamId,
                                           @RequestParam String action,
                                           @RequestParam(required = false) Double scale,
                                           @RequestParam(required = false) Long seekSeconds) {
        streamPlayService.controlPlayback(streamId, action, scale, seekSeconds);
        return ApiResult.ok();
    }

    @RequirePermission("video:live")
    @PostMapping("/play/{deviceId}/{channelId}")
    public DeferredResult<ApiResult<PlayUrlResult>> startPlay(@PathVariable String deviceId,
                                                              @PathVariable String channelId,
                                                              @RequestParam(required = false) Integer streamNumber) {
        CompletableFuture<PlayUrlResult> future = streamPlayService.startLivePlay(deviceId, channelId, streamNumber);
        return wrapAsyncResult(future);
    }

    @RequirePermission("video:playback")
    @PostMapping("/playback/{deviceId}/{channelId}")
    public DeferredResult<ApiResult<PlayUrlResult>> startPlayback(@PathVariable String deviceId,
                                                                  @PathVariable String channelId,
                                                                  @RequestParam long startEpochSec,
                                                                  @RequestParam long endEpochSec) {
        CompletableFuture<PlayUrlResult> future =
                streamPlayService.startPlayback(deviceId, channelId, startEpochSec, endEpochSec);
        return wrapAsyncResult(future);
    }

    /**
     * 发起 GB/T 28181 设备历史录像倍速下载 (1x / 2x / 4x)，同步自动触发 ZLM MP4 落盘取证
     */
    @RequirePermission("video:download")
    @PostMapping("/download/{deviceId}/{channelId}")
    public DeferredResult<ApiResult<PlayUrlResult>> startDownload(@PathVariable String deviceId,
                                                                  @PathVariable String channelId,
                                                                  @RequestParam long startEpochSec,
                                                                  @RequestParam long endEpochSec,
                                                                  @RequestParam(defaultValue = "4") int speed) {
        CompletableFuture<PlayUrlResult> future =
                streamPlayService.startDownload(deviceId, channelId, startEpochSec, endEpochSec, speed);
        return wrapAsyncResult(future);
    }

    @RequirePermission("video:live")
    @PostMapping("/stop/{streamId}")
    public ApiResult<Void> stopStream(@PathVariable String streamId) {
        streamPlayService.stopStream(streamId);
        return ApiResult.ok();
    }

    private DeferredResult<ApiResult<PlayUrlResult>> wrapAsyncResult(CompletableFuture<PlayUrlResult> future) {
        DeferredResult<ApiResult<PlayUrlResult>> deferred = new DeferredResult<>(
                mediaProperties.getStreamWaitTimeoutMs(),
                ApiResult.fail(504, "等待设备推流超时，请检查设备网络、流模式或流媒体端口连通性"));
        future.whenComplete((res, ex) -> {
            if (ex != null) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                deferred.setResult(ApiResult.fail(500, cause.getMessage()));
            } else {
                deferred.setResult(ApiResult.ok(res));
            }
        });
        return deferred;
    }

    private LocalDateTime parseIso(String text, LocalDateTime fallback) {
        try {
            return LocalDateTime.parse(text.trim(), DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } catch (Exception e) {
            return fallback;
        }
    }
}
