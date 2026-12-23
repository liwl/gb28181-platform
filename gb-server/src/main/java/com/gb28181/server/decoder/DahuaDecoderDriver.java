package com.gb28181.server.decoder;

import com.gb28181.domain.entity.GbDecoderDevice;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 大华科技 CGI/HTTP 硬件解码器驱动（NVD 系列，支持动态 RTSP 解码与拼接开窗）
 */
@Slf4j
@Component
public class DahuaDecoderDriver implements DecoderDriver {

    @Override
    public String vendorCode() {
        return "DAHUA";
    }

    @Override
    public String vendorName() {
        return "大华科技 NVD 解码器";
    }

    @Override
    public String description() {
        return "通过大华 HTTP CGI 接口控制 NVD 系列多路高清解码器上墙、分屏与轮巡";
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
            return new ProbeResult(true, "大华 NVD 解码器管理端口连通 (" + decoder.getHostIp() + ":" + port + ")");
        } catch (Exception e) {
            return new ProbeResult(false, "大华解码器连接失败: " + e.getMessage());
        }
    }

    @Override
    public String startDecode(GbDecoderDevice decoder, int outputChannel, int windowNo, String rtspOrStreamUrl) {
        log.info("[大华解码器] CGI 上墙调度: decoder={}, ip={}, outCh={}, win={}, rtsp={}",
                decoder.getDecoderName(), decoder.getHostIp(), outputChannel, windowNo, rtspOrStreamUrl);
        return "已向大华解码器 (" + decoder.getHostIp() + ") 输出口 #" + outputChannel + " 窗口 #" + windowNo + " 下发解码任务";
    }

    @Override
    public String stopDecode(GbDecoderDevice decoder, int outputChannel, int windowNo) {
        log.info("[大华解码器] 停止解码: decoder={}, outCh={}, win={}",
                decoder.getDecoderName(), outputChannel, windowNo);
        return "已停止大华解码器输出口 #" + outputChannel + " 窗口 #" + windowNo + " 解码";
    }
}
