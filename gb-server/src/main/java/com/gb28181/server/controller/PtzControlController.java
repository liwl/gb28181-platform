package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.model.ApiResult;
import com.gb28181.common.util.PtzCommandBuilder;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.mapper.GbDeviceMapper;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.VoiceBroadcastService;
import com.gb28181.sip.service.SipCommandSender;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * PTZ 云台控制（8方向/变倍/聚焦/光圈/辅助开关/巡航）、语音广播对讲与 GB/T 28181-2022 设备抓拍接口
 */
@RestController
@RequestMapping("/api/v1/control")
@RequirePermission("video:ptz")
@RequiredArgsConstructor
public class PtzControlController {

    private final GbDeviceMapper deviceMapper;
    private final SipCommandSender sipCommandSender;
    private final VoiceBroadcastService voiceBroadcastService;

    /**
     * 云台移动、变倍、聚焦、光圈、辅助开关及巡航控制
     *
     * @param action UP / DOWN / LEFT / RIGHT / UP_LEFT / UP_RIGHT / DOWN_LEFT / DOWN_RIGHT /
     *               ZOOM_IN / ZOOM_OUT / FOCUS_NEAR / FOCUS_FAR / IRIS_IN / IRIS_OUT /
     *               WIPER_ON / WIPER_OFF / LIGHT_ON / LIGHT_OFF / CRUISE_START / STOP
     * @param speed  速度 (1~255，变倍为 1~15；巡航启动时代表巡航组号 1~255)
     */
    @PostMapping("/ptz/{deviceId}/{channelId}")
    public ApiResult<String> ptzControl(@PathVariable String deviceId,
                                        @PathVariable String channelId,
                                        @RequestParam String action,
                                        @RequestParam(defaultValue = "128") int speed) {
        GbDevice device = requireOnlineDevice(deviceId);
        int zoomSpeed = Math.max(1, Math.min(speed / 16, 15));
        String ptzHex = switch (action.toUpperCase()) {
            case "UP" -> PtzCommandBuilder.buildMoveCommand(PtzCommandBuilder.CMD_UP, 0, speed, 0);
            case "DOWN" -> PtzCommandBuilder.buildMoveCommand(PtzCommandBuilder.CMD_DOWN, 0, speed, 0);
            case "LEFT" -> PtzCommandBuilder.buildMoveCommand(PtzCommandBuilder.CMD_LEFT, speed, 0, 0);
            case "RIGHT" -> PtzCommandBuilder.buildMoveCommand(PtzCommandBuilder.CMD_RIGHT, speed, 0, 0);
            case "UP_LEFT" -> PtzCommandBuilder.buildMoveCommand(
                    PtzCommandBuilder.CMD_UP | PtzCommandBuilder.CMD_LEFT, speed, speed, 0);
            case "UP_RIGHT" -> PtzCommandBuilder.buildMoveCommand(
                    PtzCommandBuilder.CMD_UP | PtzCommandBuilder.CMD_RIGHT, speed, speed, 0);
            case "DOWN_LEFT" -> PtzCommandBuilder.buildMoveCommand(
                    PtzCommandBuilder.CMD_DOWN | PtzCommandBuilder.CMD_LEFT, speed, speed, 0);
            case "DOWN_RIGHT" -> PtzCommandBuilder.buildMoveCommand(
                    PtzCommandBuilder.CMD_DOWN | PtzCommandBuilder.CMD_RIGHT, speed, speed, 0);
            case "ZOOM_IN" -> PtzCommandBuilder.buildMoveCommand(PtzCommandBuilder.CMD_ZOOM_IN, 0, 0, zoomSpeed);
            case "ZOOM_OUT" -> PtzCommandBuilder.buildMoveCommand(PtzCommandBuilder.CMD_ZOOM_OUT, 0, 0, zoomSpeed);
            case "FOCUS_NEAR" -> PtzCommandBuilder.buildFiCommand(PtzCommandBuilder.CMD_FOCUS_NEAR, speed, 0);
            case "FOCUS_FAR" -> PtzCommandBuilder.buildFiCommand(PtzCommandBuilder.CMD_FOCUS_FAR, speed, 0);
            case "IRIS_IN" -> PtzCommandBuilder.buildFiCommand(PtzCommandBuilder.CMD_IRIS_IN, 0, speed);
            case "IRIS_OUT" -> PtzCommandBuilder.buildFiCommand(PtzCommandBuilder.CMD_IRIS_OUT, 0, speed);
            case "WIPER_ON" -> PtzCommandBuilder.buildAuxCommand(PtzCommandBuilder.CMD_AUX_ON, 1);
            case "WIPER_OFF" -> PtzCommandBuilder.buildAuxCommand(PtzCommandBuilder.CMD_AUX_OFF, 1);
            case "LIGHT_ON" -> PtzCommandBuilder.buildAuxCommand(PtzCommandBuilder.CMD_AUX_ON, 2);
            case "LIGHT_OFF" -> PtzCommandBuilder.buildAuxCommand(PtzCommandBuilder.CMD_AUX_OFF, 2);
            case "CRUISE_START" -> PtzCommandBuilder.buildCruiseStartCommand(speed);
            case "STOP" -> PtzCommandBuilder.buildStopCommand();
            default -> throw new BizException(400, "不支持的 PTZ 动作: " + action);
        };
        sipCommandSender.sendPtzControl(device, channelId, ptzHex);
        return ApiResult.ok(ptzHex);
    }

    /**
     * 云台预置位操作: SET / CALL / DEL
     */
    @PostMapping("/preset/{deviceId}/{channelId}")
    public ApiResult<String> presetControl(@PathVariable String deviceId,
                                           @PathVariable String channelId,
                                           @RequestParam String action,
                                           @RequestParam int presetIndex) {
        GbDevice device = requireOnlineDevice(deviceId);
        int code = switch (action.toUpperCase()) {
            case "SET" -> PtzCommandBuilder.CMD_PRESET_SET;
            case "CALL" -> PtzCommandBuilder.CMD_PRESET_CALL;
            case "DEL" -> PtzCommandBuilder.CMD_PRESET_DEL;
            default -> throw new BizException(400, "不支持的预置位操作: " + action);
        };
        String ptzHex = PtzCommandBuilder.buildPresetCommand(code, presetIndex);
        sipCommandSender.sendPtzControl(device, channelId, ptzHex);
        return ApiResult.ok(ptzHex);
    }

    /**
     * GB/T 28181-2022 设备端抓拍指令
     */
    @PostMapping("/snapshot/{deviceId}/{channelId}")
    public ApiResult<String> snapshot(@PathVariable String deviceId,
                                      @PathVariable String channelId,
                                      @RequestParam String uploadUrl) {
        GbDevice device = requireOnlineDevice(deviceId);
        String sessionId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        sipCommandSender.sendSnapshotCommand(device, channelId, sessionId, uploadUrl);
        return ApiResult.ok(sessionId);
    }

    /**
     * GB/T 28181 语音广播 / 语音对讲通知指令 (Broadcast)
     */
    @PostMapping("/broadcast/{deviceId}/{channelId}")
    public ApiResult<Void> broadcast(@PathVariable String deviceId, @PathVariable String channelId) {
        GbDevice device = requireOnlineDevice(deviceId);
        sipCommandSender.sendBroadcast(device, channelId);
        return ApiResult.ok();
    }

    /**
     * 开启语音对讲 / 喊话会话：返回 ZLM WebRTC 音频推流地址并下发 GB28181 Broadcast 信令
     */
    @PostMapping("/broadcast/start/{deviceId}/{channelId}")
    public ApiResult<Map<String, String>> startBroadcastTalk(@PathVariable String deviceId,
                                                             @PathVariable String channelId) {
        return ApiResult.ok(voiceBroadcastService.startTalk(deviceId, channelId));
    }

    /**
     * 结束语音对讲 / 喊话会话并回收 ZLM 推流与 SIP 对话
     */
    @PostMapping("/broadcast/stop/{deviceId}/{channelId}")
    public ApiResult<Void> stopBroadcastTalk(@PathVariable String deviceId, @PathVariable String channelId) {
        voiceBroadcastService.stopTalk(deviceId, channelId);
        return ApiResult.ok();
    }

    private GbDevice requireOnlineDevice(String deviceId) {
        GbDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<GbDevice>()
                .eq(GbDevice::getDeviceId, deviceId));
        if (device == null || device.getOnlineStatus() == null || device.getOnlineStatus() != 1) {
            throw new BizException(409, "设备不存在或已离线: " + deviceId);
        }
        return device;
    }
}
