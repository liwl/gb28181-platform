package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.context.TenantContextHolder;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.entity.GbDeviceChannel;
import com.gb28181.domain.entity.GbMapLayer;
import com.gb28181.domain.entity.GbMapMarker;
import com.gb28181.domain.entity.GbMobilePosition;
import com.gb28181.domain.mapper.GbDeviceChannelMapper;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.domain.mapper.GbMapLayerMapper;
import com.gb28181.domain.mapper.GbMapMarkerMapper;
import com.gb28181.domain.mapper.GbMobilePositionMapper;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.sip.service.SipCommandSender;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 离线 GIS 电子地图 / 室内楼层平面图指挥与 GB/T 28181 MobilePosition 移动位置轨迹接口
 */
@RestController
@RequestMapping("/api/v1/map")
@RequiredArgsConstructor
public class MapCommandController {

    private final GbMapLayerMapper layerMapper;
    private final GbMapMarkerMapper markerMapper;
    private final GbMobilePositionMapper mobilePositionMapper;
    private final GbDeviceMapper deviceMapper;
    private final GbDeviceChannelMapper channelMapper;
    private final SipCommandSender sipCommandSender;

    @GetMapping("/layers")
    public ApiResult<List<GbMapLayer>> listLayers() {
        List<GbMapLayer> layers = layerMapper.selectList(new LambdaQueryWrapper<GbMapLayer>()
                .orderByAsc(GbMapLayer::getSortOrder)
                .orderByDesc(GbMapLayer::getCreateTime));
        // 若尚未初始化图层，自动创建一个默认离线 GIS 图层方便开箱即用
        if (layers.isEmpty()) {
            GbMapLayer def = new GbMapLayer();
            Long tid = TenantContextHolder.getTenantId();
            def.setTenantId(tid != null ? tid : 1L);
            def.setLayerName("默认离线电子地图");
            def.setLayerType("GIS_OFFLINE");
            def.setTileUrl("");
            def.setCenterLng(new BigDecimal("116.397428"));
            def.setCenterLat(new BigDecimal("39.909230"));
            def.setZoomLevel(15);
            def.setSortOrder(0);
            LocalDateTime now = LocalDateTime.now();
            def.setCreateTime(now);
            def.setUpdateTime(now);
            layerMapper.insert(def);
            return ApiResult.ok(List.of(def));
        }
        return ApiResult.ok(layers);
    }

    @RequirePermission("device:manage")
    @PostMapping("/layers")
    public ApiResult<GbMapLayer> saveLayer(@RequestBody GbMapLayer req) {
        if (req.getLayerName() == null || req.getLayerName().isBlank()) {
            throw new BizException(400, "图层名称不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getLayerType() == null || req.getLayerType().isBlank()) {
            req.setLayerType("GIS_OFFLINE");
        }
        if (req.getZoomLevel() == null) {
            req.setZoomLevel(15);
        }
        if (req.getSortOrder() == null) {
            req.setSortOrder(0);
        }
        if (req.getTenantId() == null) {
            Long tid = TenantContextHolder.getTenantId();
            req.setTenantId(tid != null ? tid : 1L);
        }
        if (req.getId() == null) {
            req.setCreateTime(now);
            layerMapper.insert(req);
        } else {
            layerMapper.updateById(req);
        }
        return ApiResult.ok(req);
    }

    @RequirePermission("device:manage")
    @DeleteMapping("/layers/{id}")
    public ApiResult<Void> deleteLayer(@PathVariable Long id) {
        layerMapper.deleteById(id);
        markerMapper.delete(new LambdaQueryWrapper<GbMapMarker>().eq(GbMapMarker::getLayerId, id));
        return ApiResult.ok();
    }

    /**
     * 查询指定图层的所有摄像头标注点（附带通道实时在线状态与云台类型）
     */
    @GetMapping("/markers")
    public ApiResult<List<Map<String, Object>>> listMarkers(@RequestParam Long layerId) {
        List<GbMapMarker> markers = markerMapper.selectList(new LambdaQueryWrapper<GbMapMarker>()
                .eq(GbMapMarker::getLayerId, layerId)
                .orderByAsc(GbMapMarker::getCreateTime));
        Map<String, GbDeviceChannel> chMap = new HashMap<>();
        if (!markers.isEmpty()) {
            for (GbDeviceChannel ch : channelMapper.selectList(null)) {
                chMap.put(ch.getDeviceId() + ":" + ch.getChannelId(), ch);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (GbMapMarker mk : markers) {
            GbDeviceChannel ch = chMap.get(mk.getDeviceId() + ":" + mk.getChannelId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", String.valueOf(mk.getId()));
            item.put("layerId", String.valueOf(mk.getLayerId()));
            item.put("deviceId", mk.getDeviceId());
            item.put("channelId", mk.getChannelId());
            item.put("markerName", mk.getMarkerName());
            item.put("lng", mk.getLng());
            item.put("lat", mk.getLat());
            item.put("posX", mk.getPosX());
            item.put("posY", mk.getPosY());
            item.put("azimuth", mk.getAzimuth());
            item.put("fov", mk.getFov());
            item.put("onlineStatus", ch != null && ch.getOnlineStatus() != null ? ch.getOnlineStatus() : 0);
            item.put("ptzType", ch != null ? ch.getPtzType() : 3);
            out.add(item);
        }
        return ApiResult.ok(out);
    }

    @RequirePermission("device:manage")
    @PostMapping("/markers")
    public ApiResult<GbMapMarker> saveMarker(@RequestBody GbMapMarker req) {
        if (req.getLayerId() == null || req.getDeviceId() == null || req.getChannelId() == null) {
            throw new BizException(400, "图层、设备与通道参数不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        req.setUpdateTime(now);
        if (req.getAzimuth() == null) req.setAzimuth(0);
        if (req.getFov() == null) req.setFov(60);
        if (req.getTenantId() == null) {
            Long tid = TenantContextHolder.getTenantId();
            req.setTenantId(tid != null ? tid : 1L);
        }
        if (req.getId() == null) {
            req.setCreateTime(now);
            markerMapper.insert(req);
        } else {
            markerMapper.updateById(req);
        }
        // 同步更新国标通道表的经纬度字段
        if (req.getLng() != null && req.getLat() != null) {
            GbDeviceChannel ch = channelMapper.selectOne(new LambdaQueryWrapper<GbDeviceChannel>()
                    .eq(GbDeviceChannel::getDeviceId, req.getDeviceId())
                    .eq(GbDeviceChannel::getChannelId, req.getChannelId()));
            if (ch != null) {
                ch.setLongitude(req.getLng());
                ch.setLatitude(req.getLat());
                ch.setUpdateTime(now);
                channelMapper.updateById(ch);
            }
        }
        return ApiResult.ok(req);
    }

    @RequirePermission("device:manage")
    @DeleteMapping("/markers/{id}")
    public ApiResult<Void> deleteMarker(@PathVariable Long id) {
        markerMapper.deleteById(id);
        return ApiResult.ok();
    }

    /**
     * 下发 GB/T 28181 MobilePosition 移动位置订阅指令
     */
    @RequirePermission("device:manage")
    @PostMapping("/mobile-position/subscribe/{deviceId}")
    public ApiResult<Void> subscribeMobilePosition(@PathVariable String deviceId,
                                                   @RequestParam(defaultValue = "3600") int expires,
                                                   @RequestParam(defaultValue = "5") int interval) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        if (device == null || device.getOnlineStatus() == null || device.getOnlineStatus() != 1) {
            throw new BizException(409, "设备不存在或当前离线");
        }
        sipCommandSender.subscribeMobilePosition(device, expires, interval);
        return ApiResult.ok();
    }

    /**
     * 查询单兵/车载移动设备 GPS 历史轨迹点
     */
    @GetMapping("/mobile-position/tracks/{deviceId}")
    public ApiResult<List<GbMobilePosition>> listTracks(@PathVariable String deviceId,
                                                        @RequestParam(defaultValue = "200") int limit) {
        List<GbMobilePosition> list = mobilePositionMapper.selectList(new LambdaQueryWrapper<GbMobilePosition>()
                .eq(GbMobilePosition::getDeviceId, deviceId)
                .orderByDesc(GbMobilePosition::getReportTime)
                .last("LIMIT " + Math.max(1, Math.min(limit, 1000))));
        Collections.reverse(list);
        return ApiResult.ok(list);
    }

    /**
     * 模拟或外部上报移动位置点（便于演示或第三方 GPS 网关回写轨迹）
     */
    @PostMapping("/mobile-position/report")
    public ApiResult<GbMobilePosition> reportPosition(@RequestBody GbMobilePosition pos) {
        LocalDateTime now = LocalDateTime.now();
        if (pos.getTenantId() == null) {
            Long tid = TenantContextHolder.getTenantId();
            pos.setTenantId(tid != null ? tid : 1L);
        }
        if (pos.getReportTime() == null) pos.setReportTime(now);
        pos.setCreateTime(now);
        mobilePositionMapper.insert(pos);
        return ApiResult.ok(pos);
    }
}
