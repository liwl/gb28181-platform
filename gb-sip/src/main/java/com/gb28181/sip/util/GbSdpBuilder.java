package com.gb28181.sip.util;

import com.gb28181.common.enums.GbVersion;
import com.gb28181.common.enums.StreamMode;

/**
 * GB/T 28181-2011 / 2016 / 2022 三版本标准 SDP 构造器。
 * <ul>
 *     <li>GB2011: 严格遵循 2011 版规范，强制使用 UDP (RTP/AVP)，不附加 TCP setup/connection 与 2022 多码流扩展，防止老设备返回 488/400</li>
 *     <li>GB2016: 支持 UDP / TCP-Passive / TCP-Active</li>
 *     <li>GB2022: 正式支持 H.265/HEVC (PT=99) 与标准 a=streamnumber 多码流协商</li>
 * </ul>
 */
public final class GbSdpBuilder {

    private GbSdpBuilder() {
    }

    public static String buildLivePlaySdp(String channelId,
                                          String mediaSdpIp,
                                          int rtpPort,
                                          String ssrc,
                                          StreamMode streamMode,
                                          GbVersion gbVersion,
                                          Integer streamNumber) {
        StringBuilder sb = new StringBuilder();
        sb.append("v=0\r\n");
        sb.append("o=").append(channelId).append(" 0 0 IN IP4 ").append(mediaSdpIp).append("\r\n");
        sb.append("s=Play\r\n");
        sb.append("c=IN IP4 ").append(mediaSdpIp).append("\r\n");
        sb.append("t=0 0\r\n");
        appendMediaSection(sb, rtpPort, streamMode, gbVersion, streamNumber);
        sb.append("y=").append(ssrc).append("\r\n");
        // GB2011 部分老设备要求末尾带空的 f= 行以标识媒体参数缺省
        if (gbVersion == GbVersion.GB2011) {
            sb.append("f=\r\n");
        }
        return sb.toString();
    }

    public static String buildPlaybackSdp(String channelId,
                                          String mediaSdpIp,
                                          int rtpPort,
                                          String ssrc,
                                          StreamMode streamMode,
                                          GbVersion gbVersion,
                                          long startEpochSec,
                                          long endEpochSec) {
        StringBuilder sb = new StringBuilder();
        sb.append("v=0\r\n");
        sb.append("o=").append(channelId).append(" 0 0 IN IP4 ").append(mediaSdpIp).append("\r\n");
        sb.append("s=Playback\r\n");
        sb.append("u=").append(channelId).append(":0\r\n");
        sb.append("c=IN IP4 ").append(mediaSdpIp).append("\r\n");
        sb.append("t=").append(startEpochSec).append(" ").append(endEpochSec).append("\r\n");
        appendMediaSection(sb, rtpPort, streamMode, gbVersion, null);
        sb.append("y=").append(ssrc).append("\r\n");
        if (gbVersion == GbVersion.GB2011) {
            sb.append("f=\r\n");
        }
        return sb.toString();
    }

    /**
     * 构造 GB/T 28181 历史录像倍速下载 SDP (s=Download + a=downloadspeed)
     */
    public static String buildDownloadSdp(String channelId,
                                          String mediaSdpIp,
                                          int rtpPort,
                                          String ssrc,
                                          StreamMode streamMode,
                                          GbVersion gbVersion,
                                          long startEpochSec,
                                          long endEpochSec,
                                          int downloadSpeed) {
        StringBuilder sb = new StringBuilder();
        sb.append("v=0\r\n");
        sb.append("o=").append(channelId).append(" 0 0 IN IP4 ").append(mediaSdpIp).append("\r\n");
        sb.append("s=Download\r\n");
        sb.append("u=").append(channelId).append(":0\r\n");
        sb.append("c=IN IP4 ").append(mediaSdpIp).append("\r\n");
        sb.append("t=").append(startEpochSec).append(" ").append(endEpochSec).append("\r\n");
        appendMediaSection(sb, rtpPort, streamMode, gbVersion, null);
        sb.append("a=downloadspeed:").append(Math.max(1, Math.min(downloadSpeed, 8))).append("\r\n");
        sb.append("y=").append(ssrc).append("\r\n");
        if (gbVersion == GbVersion.GB2011) {
            sb.append("f=\r\n");
        }
        return sb.toString();
    }

    private static void appendMediaSection(StringBuilder sb,
                                           int rtpPort,
                                           StreamMode streamMode,
                                           GbVersion gbVersion,
                                           Integer streamNumber) {
        // GB/T 28181-2011 标准仅支持 UDP RTP/AVP，强制降级避免 488 Not Acceptable Here
        StreamMode effectiveMode = (gbVersion == GbVersion.GB2011) ? StreamMode.UDP : streamMode;

        if (gbVersion == GbVersion.GB2011) {
            sb.append("m=video ").append(rtpPort).append(" RTP/AVP 96 98 97\r\n");
            sb.append("a=recvonly\r\n");
            sb.append("a=rtpmap:96 PS/90000\r\n");
            sb.append("a=rtpmap:98 H264/90000\r\n");
            sb.append("a=rtpmap:97 MPEG4/90000\r\n");
            return;
        }

        String proto = (effectiveMode == StreamMode.UDP) ? "RTP/AVP" : "TCP/RTP/AVP";
        sb.append("m=video ").append(rtpPort).append(" ").append(proto).append(" 96 97 98 99\r\n");
        sb.append("a=recvonly\r\n");
        sb.append("a=rtpmap:96 PS/90000\r\n");
        sb.append("a=rtpmap:97 MPEG4/90000\r\n");
        if (gbVersion == GbVersion.GB2022) {
            sb.append("a=rtpmap:98 H264/90000\r\n");
            sb.append("a=rtpmap:99 H265/90000\r\n");
            if (streamNumber != null) {
                sb.append("a=streamnumber:").append(streamNumber).append("\r\n");
            }
        } else {
            sb.append("a=rtpmap:98 H264/90000\r\n");
            sb.append("a=rtpmap:99 SVAC/90000\r\n");
        }

        if (effectiveMode == StreamMode.TCP_PASSIVE) {
            sb.append("a=setup:passive\r\n");
            sb.append("a=connection:new\r\n");
        } else if (effectiveMode == StreamMode.TCP_ACTIVE) {
            sb.append("a=setup:active\r\n");
            sb.append("a=connection:new\r\n");
        }
    }
}
