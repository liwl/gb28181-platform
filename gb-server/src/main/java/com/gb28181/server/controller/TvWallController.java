package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbDecoderDevice;
import com.gb28181.domain.entity.GbTvWall;
import com.gb28181.domain.entity.GbTvWallScene;
import com.gb28181.domain.mapper.GbDecoderDeviceMapper;
import com.gb28181.domain.mapper.GbTvWallMapper;
import com.gb28181.domain.mapper.GbTvWallSceneMapper;
import com.gb28181.media.model.PlayUrlResult;
import com.gb28181.server.decoder.DecoderDriver;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.StreamPlayService;
import com.gb28181.server.ws.TvWallWebSocketHandler;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 电视墙管理（Web 软电视墙双屏协同 + 硬解码器 SPI 上墙）与大屏免登录展示接口
 */
@RestController
@RequestMapping("/api/v1/tvwall")
@RequiredArgsConstructor
public class TvWallController {

    private final GbTvWallMapper wallMapper;
    private final GbTvWallSceneMapper sceneMapper;
    private final GbDecoderDeviceMapper decoderMapper;
    private final List<DecoderDriver> decoderDrivers;
    private final TvWallWebSocketHandler wallWsHandler;
    private final StreamPlayService streamPlayService;

    // ==================== 1. 电视墙矩阵管理 ====================

    @GetMapping("/walls")
    public ApiResult<List<Map<String, Object>>> listWalls() {
        List<GbTvWall> list = wallMapper.selectList(new LambdaQueryWrapper<GbTvWall>()
                .orderByDesc(GbTvWall::getUpdateTime));
        List<Map<String, Object>> out = new ArrayList<>();
        for (GbTvWall w : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", String.valueOf(w.getId()));
            m.put("wallName", w.getWallName());
            m.put("wallCode", w.getWallCode());
            m.put("wallType", w.getWallType());
            m.put("rowsCount", w.getRowsCount());
            m.put("colsCount", w.getColsCount());
            m.put("screenToken", w.getScreenToken());
            m.put("layoutJson", w.getLayoutJson());
            m.put("activeSceneId", w.getActiveSceneId() != null ? String.valueOf(w.getActiveSceneId()) : null);
            m.put("remark", w.getRemark());
            m.put("onlineScreens", wallWsHandler.countOnlineScreens(w.getWallCode()));
            m.put("updateTime", w.getUpdateTime());
            out.add(m);
        }
        return ApiResult.ok(out);
    }

    @RequirePermission("device:manage")
    @PostMapping("/walls")
    public ApiResult<GbTvWall> saveWall(@RequestBody GbTvWall req) {
        if (req.getWallName() == null || req.getWallName().isBlank()) {
            throw new BizException(400, "电视墙名称不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getWallType() == null || req.getWallType().isBlank()) {
            req.setWallType("WEB_WALL");
        }
        if (req.getRowsCount() == null || req.getRowsCount() < 1) {
            req.setRowsCount(2);
        }
        if (req.getColsCount() == null || req.getColsCount() < 1) {
            req.setColsCount(2);
        }
        if (req.getTenantId() == null) {
            Long tid = TenantContextHolder.getTenantId();
            req.setTenantId(tid != null ? tid : 1L);
        }
        if (req.getId() == null) {
            if (req.getWallCode() == null || req.getWallCode().isBlank()) {
                req.setWallCode("WALL_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase());
            }
            req.setScreenToken(UUID.randomUUID().toString().replace("-", "").substring(0, 16));
            req.setCreateTime(now);
            wallMapper.insert(req);
        } else {
            GbTvWall old = wallMapper.selectById(req.getId());
            if (old != null) {
                if (req.getScreenToken() == null || req.getScreenToken().isBlank()) {
                    req.setScreenToken(old.getScreenToken());
                }
                if (req.getWallCode() == null || req.getWallCode().isBlank()) {
                    req.setWallCode(old.getWallCode());
                }
            }
            wallMapper.updateById(req);
        }
        wallWsHandler.broadcastToWall(req.getWallCode(), "WALL_SYNC", Map.of(
                "wallName", req.getWallName(),
                "rowsCount", req.getRowsCount(),
                "colsCount", req.getColsCount(),
                "layoutJson", req.getLayoutJson() != null ? req.getLayoutJson() : "{}"
        ));
        return ApiResult.ok(req);
    }

    @RequirePermission("device:manage")
    @DeleteMapping("/walls/{id}")
    public ApiResult<Void> deleteWall(@PathVariable Long id) {
        wallMapper.deleteById(id);
        sceneMapper.delete(new LambdaQueryWrapper<GbTvWallScene>().eq(GbTvWallScene::getWallId, id));
        return ApiResult.ok();
    }

    /**
     * 控制台同步整墙布局 / 上墙 / 下墙 / 清屏指令（同步推送 Web 软大屏并按需调度硬件解码器）
     */
    @RequirePermission("video:live")
    @PostMapping("/walls/{id}/dispatch")
    public ApiResult<Map<String, Object>> dispatchWallCommand(@PathVariable Long id,
                                                              @RequestBody WallDispatchRequest req) {
        GbTvWall wall = wallMapper.selectById(id);
        if (wall == null) {
            throw new BizException(404, "电视墙不存在");
        }
        if (req.getLayoutJson() != null) {
            wall.setLayoutJson(req.getLayoutJson());
            wall.setUpdateTime(LocalDateTime.now());
            wallMapper.updateById(wall);
        }

        // 若绑定了硬件解码器，同步通过 SPI 驱动下发解码/清屏指令
        String decoderMsg = null;
        if ("HARDWARE_DECODER".equalsIgnoreCase(wall.getWallType()) && req.getDecoderId() != null) {
            GbDecoderDevice decoder = decoderMapper.selectById(req.getDecoderId());
            if (decoder != null) {
                DecoderDriver driver = findDriver(decoder.getVendorCode());
                int outCh = req.getOutputChannel() != null ? req.getOutputChannel() : 1;
                int winNo = req.getWindowNo() != null ? req.getWindowNo() : 1;
                if ("WINDOW_STOP".equalsIgnoreCase(req.getAction()) || "WALL_CLEAR".equalsIgnoreCase(req.getAction())) {
                    decoderMsg = driver.stopDecode(decoder, outCh, winNo);
                } else if ("WINDOW_PLAY".equalsIgnoreCase(req.getAction())
                        && req.getDeviceId() != null && req.getChannelId() != null) {
                    try {
                        PlayUrlResult playUrl = streamPlayService
                                .startLivePlay(req.getDeviceId(), req.getChannelId(), req.getStreamNumber())
                                .join();
                        decoderMsg = driver.startDecode(decoder, outCh, winNo, playUrl.getRtspUrl());
                    } catch (Exception e) {
                        decoderMsg = "硬件解码器拉流调度异常: " + e.getMessage();
                    }
                }
            }
        }

        // 通过 WebSocket 广播至所有在线大屏端与协同控制台
        String eventType = (req.getAction() != null && !req.getAction().isBlank()) ? req.getAction() : "WALL_SYNC";
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("wallName", wall.getWallName());
        payload.put("rowsCount", wall.getRowsCount());
        payload.put("colsCount", wall.getColsCount());
        payload.put("layoutJson", wall.getLayoutJson() != null ? wall.getLayoutJson() : "{}");
        if (req.getScreenIndex() != null) payload.put("screenIndex", req.getScreenIndex());
        if (req.getWindowNo() != null) payload.put("windowNo", req.getWindowNo());
        if (req.getDeviceId() != null) payload.put("deviceId", req.getDeviceId());
        if (req.getChannelId() != null) payload.put("channelId", req.getChannelId());
        if (req.getTitle() != null) payload.put("title", req.getTitle());
        if (req.getStreamNumber() != null) payload.put("streamNumber", req.getStreamNumber());
        wallWsHandler.broadcastToWall(wall.getWallCode(), eventType, payload);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("onlineScreens", wallWsHandler.countOnlineScreens(wall.getWallCode()));
        result.put("decoderMessage", decoderMsg != null ? decoderMsg : "已通过 WebSocket 实时同步至大屏端");
        return ApiResult.ok(result);
    }

    // ==================== 2. 电视墙场景预案管理 ====================

    @GetMapping("/walls/{wallId}/scenes")
    public ApiResult<List<GbTvWallScene>> listScenes(@PathVariable Long wallId) {
        return ApiResult.ok(sceneMapper.selectList(new LambdaQueryWrapper<GbTvWallScene>()
                .eq(GbTvWallScene::getWallId, wallId)
                .orderByDesc(GbTvWallScene::getUpdateTime)));
    }

    @RequirePermission("video:live")
    @PostMapping("/walls/{wallId}/scenes")
    public ApiResult<GbTvWallScene> saveScene(@PathVariable Long wallId, @RequestBody GbTvWallScene req) {
        GbTvWall wall = wallMapper.selectById(wallId);
        if (wall == null) {
            throw new BizException(404, "电视墙不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        req.setWallId(wallId);
        req.setUpdateTime(now);
        if (req.getTenantId() == null) {
            req.setTenantId(wall.getTenantId());
        }
        if (req.getPatrolInterval() == null || req.getPatrolInterval() < 5) {
            req.setPatrolInterval(30);
        }
        if (req.getIsDefault() == null) {
            req.setIsDefault(0);
        }
        if (req.getId() == null) {
            req.setCreateTime(now);
            sceneMapper.insert(req);
        } else {
            sceneMapper.updateById(req);
        }
        return ApiResult.ok(req);
    }

    @RequirePermission("video:live")
    @PostMapping("/walls/{wallId}/scenes/{sceneId}/apply")
    public ApiResult<Void> applyScene(@PathVariable Long wallId, @PathVariable Long sceneId) {
        GbTvWall wall = wallMapper.selectById(wallId);
        GbTvWallScene scene = sceneMapper.selectById(sceneId);
        if (wall == null || scene == null) {
            throw new BizException(404, "电视墙或场景预案不存在");
        }
        wall.setActiveSceneId(sceneId);
        wall.setLayoutJson(scene.getLayoutJson());
        wall.setUpdateTime(LocalDateTime.now());
        wallMapper.updateById(wall);

        wallWsHandler.broadcastToWall(wall.getWallCode(), "SCENE_APPLY", Map.of(
                "sceneId", String.valueOf(scene.getId()),
                "sceneName", scene.getSceneName(),
                "rowsCount", wall.getRowsCount(),
                "colsCount", wall.getColsCount(),
                "layoutJson", scene.getLayoutJson() != null ? scene.getLayoutJson() : "{}"
        ));
        return ApiResult.ok();
    }

    @DeleteMapping("/scenes/{sceneId}")
    public ApiResult<Void> deleteScene(@PathVariable Long sceneId) {
        sceneMapper.deleteById(sceneId);
        return ApiResult.ok();
    }

    // ==================== 3. 硬件解码器 SPI 驱动与设备管理 ====================

    @GetMapping("/decoders/drivers")
    public ApiResult<List<Map<String, Object>>> listDecoderDrivers() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (DecoderDriver d : decoderDrivers) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("vendorCode", d.vendorCode());
            m.put("vendorName", d.vendorName());
            m.put("description", d.description());
            m.put("defaultPort", d.defaultPort());
            out.add(m);
        }
        return ApiResult.ok(out);
    }

    @GetMapping("/decoders")
    public ApiResult<List<GbDecoderDevice>> listDecoders() {
        return ApiResult.ok(decoderMapper.selectList(new LambdaQueryWrapper<GbDecoderDevice>()
                .orderByDesc(GbDecoderDevice::getUpdateTime)));
    }

    @RequirePermission("device:manage")
    @PostMapping("/decoders")
    public ApiResult<GbDecoderDevice> saveDecoder(@RequestBody GbDecoderDevice req) {
        if (req.getDecoderName() == null || req.getDecoderName().isBlank()
                || req.getHostIp() == null || req.getHostIp().isBlank()) {
            throw new BizException(400, "解码器名称与 IP 地址不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getTenantId() == null) {
            Long tid = TenantContextHolder.getTenantId();
            req.setTenantId(tid != null ? tid : 1L);
        }
        if (req.getOutputChannels() == null || req.getOutputChannels() < 1) {
            req.setOutputChannels(4);
        }
        if (req.getId() == null) {
            req.setOnlineStatus(0);
            req.setCreateTime(now);
            decoderMapper.insert(req);
        } else {
            GbDecoderDevice old = decoderMapper.selectById(req.getId());
            if (old != null && (req.getPassword() == null || req.getPassword().isBlank())) {
                req.setPassword(old.getPassword());
            }
            decoderMapper.updateById(req);
        }
        return ApiResult.ok(req);
    }

    @RequirePermission("device:manage")
    @PostMapping("/decoders/{id}/probe")
    public ApiResult<DecoderDriver.ProbeResult> probeDecoder(@PathVariable Long id) {
        GbDecoderDevice decoder = decoderMapper.selectById(id);
        if (decoder == null) {
            throw new BizException(404, "解码器不存在");
        }
        DecoderDriver driver = findDriver(decoder.getVendorCode());
        DecoderDriver.ProbeResult res = driver.probe(decoder);
        decoder.setOnlineStatus(res.online() ? 1 : 0);
        decoder.setLastError(res.online() ? null : res.message());
        decoder.setUpdateTime(LocalDateTime.now());
        decoderMapper.updateById(decoder);
        return ApiResult.ok(res);
    }

    @RequirePermission("device:manage")
    @DeleteMapping("/decoders/{id}")
    public ApiResult<Void> deleteDecoder(@PathVariable Long id) {
        decoderMapper.deleteById(id);
        return ApiResult.ok();
    }

    // ==================== 4. 大屏展示端免登录口令接口 (/screen/**) ====================

    @GetMapping("/screen/{wallCode}")
    public ApiResult<Map<String, Object>> getScreenBootstrap(@PathVariable String wallCode,
                                                             @RequestParam String token) {
        GbTvWall wall = requireValidScreenWall(wallCode, token);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", String.valueOf(wall.getId()));
        m.put("wallName", wall.getWallName());
        m.put("wallCode", wall.getWallCode());
        m.put("rowsCount", wall.getRowsCount());
        m.put("colsCount", wall.getColsCount());
        m.put("layoutJson", wall.getLayoutJson());
        return ApiResult.ok(m);
    }

    @PostMapping("/screen/{wallCode}/play/{deviceId}/{channelId}")
    public DeferredResult<ApiResult<PlayUrlResult>> screenPlay(@PathVariable String wallCode,
                                                               @RequestParam String token,
                                                               @PathVariable String deviceId,
                                                               @PathVariable String channelId,
                                                               @RequestParam(required = false) Integer streamNumber) {
        GbTvWall wall = requireValidScreenWall(wallCode, token);
        DeferredResult<ApiResult<PlayUrlResult>> deferred = new DeferredResult<>(
                15_000L, ApiResult.fail(504, "大屏端等待设备推流超时"));
        TenantContextHolder.setTenantId(wall.getTenantId() != null ? wall.getTenantId() : 1L);
        try {
            streamPlayService.startLivePlay(deviceId, channelId, streamNumber).whenComplete((res, ex) -> {
                if (ex != null) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    deferred.setResult(ApiResult.fail(500, cause.getMessage()));
                } else {
                    deferred.setResult(ApiResult.ok(res));
                }
            });
        } finally {
            TenantContextHolder.clear();
        }
        return deferred;
    }

    private GbTvWall requireValidScreenWall(String wallCode, String token) {
        TenantContextHolder.setIgnore(true);
        try {
            GbTvWall wall = wallMapper.selectOne(new LambdaQueryWrapper<GbTvWall>()
                    .eq(GbTvWall::getWallCode, wallCode));
            if (wall == null || wall.getScreenToken() == null || !wall.getScreenToken().equals(token)) {
                throw new BizException(401, "大屏投屏口令无效或电视墙不存在");
            }
            return wall;
        } finally {
            TenantContextHolder.clear();
        }
    }

    private DecoderDriver findDriver(String vendorCode) {
        return decoderDrivers.stream()
                .filter(d -> d.vendorCode().equalsIgnoreCase(vendorCode))
                .findFirst()
                .orElse(decoderDrivers.get(0));
    }

    @Data
    public static class WallDispatchRequest {
        private String action;
        private String layoutJson;
        private Integer screenIndex;
        private Integer windowNo;
        private String deviceId;
        private String channelId;
        private String title;
        private Integer streamNumber;
        private Long decoderId;
        private Integer outputChannel;
    }
}
