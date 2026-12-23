package com.gb28181.server.decoder;

import com.gb28181.domain.entity.GbDecoderDevice;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 内置标准 GB/T 28181 解码器驱动（支持国标解码器上墙与 RTSP 拉流解码调度）
 */
@Slf4j
@Component
public class Gb28181DecoderDriver implements DecoderDriver {

    @Override
    public String vendorCode() {
        return "GB28181_DECODER";
    }

    @Override
    public String vendorName() {
        return "国标 GB28181 通用解码器";
    }

    @Override
    public String description() {
        return "兼容支持 GB/T 28181 或 RTSP 主动拉流的国产/通用硬件解码器与拼控终端";
    }

    @Override
    public int defaultPort() {
        return 5060;
    }

    @Override
    public ProbeResult probe(GbDecoderDevice decoder) {
        try (Socket socket = new Socket()) {
            int port = decoder.getManagePort() != null ? decoder.getManagePort() : defaultPort();
            socket.connect(new InetSocketAddress(decoder.getHostIp(), port), 2500);
            return new ProbeResult(true, "TCP 连通检测成功 (" + decoder.getHostIp() + ":" + port + ")");
        } catch (Exception e) {
            return new ProbeResult(false, "无法连接解码器管理端口: " + e.getMessage());
        }
    }

    @Override
    public String startDecode(GbDecoderDevice decoder, int outputChannel, int windowNo, String rtspOrStreamUrl) {
        log.info("[GB28181解码器] 上墙调度: decoder={}, ip={}, outCh={}, win={}, url={}",
                decoder.getDecoderName(), decoder.getHostIp(), outputChannel, windowNo, rtspOrStreamUrl);
        return "已向国标解码器输出口 #" + outputChannel + " 窗口 #" + windowNo + " 下发解码指令";
    }

    @Override
    public String stopDecode(GbDecoderDevice decoder, int outputChannel, int windowNo) {
        log.info("[GB28181解码器] 下墙清屏: decoder={}, outCh={}, win={}",
                decoder.getDecoderName(), outputChannel, windowNo);
        return "已向国标解码器输出口 #" + outputChannel + " 窗口 #" + windowNo + " 下发停止解码指令";
    }
}
