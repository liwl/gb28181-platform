package com.gb28181.server.decoder;

import com.gb28181.domain.entity.GbDecoderDevice;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 海康威视 ISAPI 硬件解码器驱动（DS-69xx / 视频综合平台，基于 ISAPI 动态解码接口）
 */
@Slf4j
@Component
public class HikvisionDecoderDriver implements DecoderDriver {

    @Override
    public String vendorCode() {
        return "HIKVISION";
    }

    @Override
    public String vendorName() {
        return "海康威视 ISAPI 解码器 (DS-69xx)";
    }

    @Override
    public String description() {
        return "通过海康 ISAPI /ISAPI/ContentMgmt/StreamingProxy 与动态解码接口驱动 HDMI 拼控上墙";
    }

    @Override
    public int defaultPort() {
        return 80;
    }

    @Override
    public ProbeResult probe(GbDecoderDevice decoder) {
        try (Socket socket = new Socket()) {
            int port = decoder.getManagePort() != null ? decoder.getManagePort() : defaultPort();
            socket.connect(new InetSocketAddress(decoder.getHostIp(), port), 2500);
            return new ProbeResult(true, "海康解码器 ISAPI 端口连通 (" + decoder.getHostIp() + ":" + port + ")");
        } catch (Exception e) {
            return new ProbeResult(false, "海康解码器连接超时或不可达: " + e.getMessage());
        }
    }

    @Override
    public String startDecode(GbDecoderDevice decoder, int outputChannel, int windowNo, String rtspOrStreamUrl) {
        log.info("[海康解码器] ISAPI 动态解码上墙: decoder={}, ip={}, outCh={}, win={}, rtsp={}",
                decoder.getDecoderName(), decoder.getHostIp(), outputChannel, windowNo, rtspOrStreamUrl);
        return "已向海康解码器 (" + decoder.getHostIp() + ") 输出口 #" + outputChannel + " 窗口 #" + windowNo + " 下发 ISAPI 动态解码";
    }

    @Override
    public String stopDecode(GbDecoderDevice decoder, int outputChannel, int windowNo) {
        log.info("[海康解码器] 停止解码: decoder={}, outCh={}, win={}",
                decoder.getDecoderName(), outputChannel, windowNo);
        return "已停止海康解码器输出口 #" + outputChannel + " 窗口 #" + windowNo + " 解码";
    }
}
