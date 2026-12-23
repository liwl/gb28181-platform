package com.gb28181.server.decoder;

import com.gb28181.domain.entity.GbDecoderDevice;

/**
 * 硬件电视墙解码器 SPI 驱动接口（插件化扩展海康/大华/宇视/国标解码器）
 */
public interface DecoderDriver {

    String vendorCode();

    String vendorName();

    String description();

    int defaultPort();

    /**
     * 探测解码器网络连通性与在线状态
     */
    ProbeResult probe(GbDecoderDevice decoder);

    /**
     * 向硬件解码器指定输出口+分屏窗口下发动态解码上墙指令
     */
    String startDecode(GbDecoderDevice decoder, int outputChannel, int windowNo, String rtspOrStreamUrl);

    /**
     * 停止硬件解码器指定输出口+窗口的解码输出
     */
    String stopDecode(GbDecoderDevice decoder, int outputChannel, int windowNo);

    record ProbeResult(boolean online, String message) {
    }
}
