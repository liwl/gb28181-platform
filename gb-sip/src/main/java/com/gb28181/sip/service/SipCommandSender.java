package com.gb28181.sip.service;

import com.gb28181.common.enums.GbVersion;
import com.gb28181.common.enums.StreamMode;
import com.gb28181.common.exception.BizException;
import com.gb28181.domain.entity.GbDevice;
import com.gb28181.domain.model.GbRecordItem;
import com.gb28181.sip.config.SipProperties;
import com.gb28181.sip.core.SipDialogManager;
import com.gb28181.sip.core.SipServerBootstrap;
import com.gb28181.sip.util.GbSdpBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.sip.ClientTransaction;
import javax.sip.Dialog;
import javax.sip.SipProvider;
import javax.sip.address.Address;
import javax.sip.address.SipURI;
import javax.sip.header.CSeqHeader;
import javax.sip.header.CallIdHeader;
import javax.sip.header.ContactHeader;
import javax.sip.header.ContentTypeHeader;
import javax.sip.header.FromHeader;
import javax.sip.header.Header;
import javax.sip.header.MaxForwardsHeader;
import javax.sip.header.ToHeader;
import javax.sip.header.ViaHeader;
import javax.sip.message.Request;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 平台主动向国标设备下发 SIP 信令指令（Catalog / DeviceInfo / INVITE / BYE / PTZ / GB2022 Snapshot）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SipCommandSender {

    private final SipServerBootstrap bootstrap;
    private final SipProperties sipProperties;
    private final SipDialogManager dialogManager;
    private final RecordInfoResponseRegistry recordInfoRegistry;
    private final AtomicInteger mansrtspCseq = new AtomicInteger(1);

    /**
     * 下发 Catalog 目录订阅 (SIP SUBSCRIBE)，下级平台/设备通道变更将通过 NOTIFY 实时推送
     *
     * @param expires 订阅有效期（秒），0 表示取消订阅
     */
    public void subscribeCatalog(GbDevice device, int expires) {
        try {
            String transport = device.getSipTransport() != null ? device.getSipTransport() : "UDP";
            SipProvider provider = bootstrap.getProvider(transport);
            String charsetName = resolveCharset(device);
            int sn = nextSn();
            String xml = String.format("""
                    <?xml version="1.0" encoding="%s"?>
                    <Query>
                      <CmdType>Catalog</CmdType>
                      <SN>%d</SN>
                      <DeviceID>%s</DeviceID>
                    </Query>
                    """, charsetName, sn, device.getDeviceId());

            SipURI requestUri = bootstrap.getAddressFactory().createSipURI(
                    device.getDeviceId(), device.getRemoteIp() + ":" + device.getRemotePort());
            requestUri.setTransportParam(transport);

            CallIdHeader callIdHeader = provider.getNewCallId();
            CSeqHeader cSeqHeader = bootstrap.getHeaderFactory().createCSeqHeader(1L, Request.SUBSCRIBE);
            FromHeader fromHeader = createLocalFromHeader();
            ToHeader toHeader = createRemoteToHeader(device.getDeviceId());
            ViaHeader viaHeader = createViaHeader(transport);
            MaxForwardsHeader maxForwards = bootstrap.getHeaderFactory().createMaxForwardsHeader(70);

            Request req = bootstrap.getMessageFactory().createRequest(
                    requestUri, Request.SUBSCRIBE, callIdHeader, cSeqHeader, fromHeader, toHeader,
                    Collections.singletonList(viaHeader), maxForwards);
            req.addHeader(createContactHeader());
            req.addHeader(bootstrap.getHeaderFactory().createEventHeader("Catalog"));
            req.setExpires(bootstrap.getHeaderFactory().createExpiresHeader(expires));

            ContentTypeHeader contentType = bootstrap.getHeaderFactory()
                    .createContentTypeHeader("Application", "MANSCDP+xml");
            Charset charset = Charset.forName(charsetName.toUpperCase().contains("UTF") ? "UTF-8" : "GBK");
            req.setContent(xml.getBytes(charset), contentType);

            ClientTransaction ct = provider.getNewClientTransaction(req);
            ct.sendRequest();
            log.info("已向 [{}] 下发 Catalog 目录订阅 (SUBSCRIBE): expires={}s, sn={}",
                    device.getDeviceId(), expires, sn);
        } catch (Exception e) {
            throw new BizException(500, "下发 Catalog 目录订阅失败: " + e.getMessage(), e);
        }
    }

    /**
     * 查询设备通道目录 (Catalog)
     */
    public void queryCatalog(GbDevice device) {
        int sn = nextSn();
        String charsetName = resolveCharset(device);
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Query>
                  <CmdType>Catalog</CmdType>
                  <SN>%d</SN>
                  <DeviceID>%s</DeviceID>
                </Query>
                """, charsetName, sn, device.getDeviceId());
        sendXmlMessage(device, device.getDeviceId(), xml, charsetName);
        log.info("已下发 Catalog 目录查询: deviceId={}, sn={}", device.getDeviceId(), sn);
    }

    /**
     * 查询设备基础信息 (DeviceInfo)
     */
    public void queryDeviceInfo(GbDevice device) {
        int sn = nextSn();
        String charsetName = resolveCharset(device);
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Query>
                  <CmdType>DeviceInfo</CmdType>
                  <SN>%d</SN>
                  <DeviceID>%s</DeviceID>
                </Query>
                """, charsetName, sn, device.getDeviceId());
        sendXmlMessage(device, device.getDeviceId(), xml, charsetName);
    }

    /**
     * 下发 PTZ 云台控制指令
     */
    public void sendPtzControl(GbDevice device, String channelId, String ptzHexCmd) {
        int sn = nextSn();
        String charsetName = resolveCharset(device);
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Control>
                  <CmdType>DeviceControl</CmdType>
                  <SN>%d</SN>
                  <DeviceID>%s</DeviceID>
                  <PTZCmd>%s</PTZCmd>
                </Control>
                """, charsetName, sn, channelId, ptzHexCmd);
        sendXmlMessage(device, channelId, xml, charsetName);
        log.info("已下发 PTZ 指令: deviceId={}, channelId={}, cmd={}", device.getDeviceId(), channelId, ptzHexCmd);
    }

    /**
     * GB/T 28181-2022 标准设备端抓拍指令 (Snapshot)
     */
    public void sendSnapshotCommand(GbDevice device, String channelId, String sessionId, String uploadUrl) {
        int sn = nextSn();
        String charsetName = resolveCharset(device);
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Control>
                  <CmdType>DeviceControl</CmdType>
                  <SN>%d</SN>
                  <DeviceID>%s</DeviceID>
                  <SnapShotConfig>
                    <SnapNum>1</SnapNum>
                    <Interval>1</Interval>
                    <UploadURL>%s</UploadURL>
                    <SessionID>%s</SessionID>
                  </SnapShotConfig>
                </Control>
                """, charsetName, sn, channelId, uploadUrl, sessionId);
        sendXmlMessage(device, channelId, xml, charsetName);
        log.info("已下发 GB2022 Snapshot 抓拍指令: deviceId={}, channelId={}, sessionId={}",
                device.getDeviceId(), channelId, sessionId);
    }

    /**
     * 发起实时预览 SIP INVITE
     *
     * @return SIP Call-ID（用于后续 BYE 关闭流）
     */
    public String sendInvitePlay(GbDevice device,
                                 String channelId,
                                 String mediaSdpIp,
                                 int rtpPort,
                                 String ssrc,
                                 StreamMode streamMode,
                                 Integer streamNumber) {
        GbVersion version = GbVersion.fromCode(device.getGbVersion());
        String sdp = GbSdpBuilder.buildLivePlaySdp(
                channelId, mediaSdpIp, rtpPort, ssrc, streamMode, version, streamNumber);
        return sendInvite(device, channelId, ssrc, sdp);
    }

    /**
     * 发起历史录像回放 SIP INVITE
     */
    public String sendInvitePlayback(GbDevice device,
                                     String channelId,
                                     String mediaSdpIp,
                                     int rtpPort,
                                     String ssrc,
                                     StreamMode streamMode,
                                     long startEpochSec,
                                     long endEpochSec) {
        GbVersion version = GbVersion.fromCode(device.getGbVersion());
        String sdp = GbSdpBuilder.buildPlaybackSdp(
                channelId, mediaSdpIp, rtpPort, ssrc, streamMode, version, startEpochSec, endEpochSec);
        return sendInvite(device, channelId, ssrc, sdp);
    }

    /**
     * 查询设备端历史录像列表 (RecordInfo)，返回异步聚合后的录像片段
     */
    public CompletableFuture<List<GbRecordItem>> queryRecordInfo(GbDevice device,
                                                                 String channelId,
                                                                 String startTimeIso,
                                                                 String endTimeIso,
                                                                 String recordType) {
        int sn = nextSn();
        String snStr = String.valueOf(sn);
        String charsetName = resolveCharset(device);
        String type = (recordType == null || recordType.isBlank()) ? "all" : recordType;
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Query>
                  <CmdType>RecordInfo</CmdType>
                  <SN>%d</SN>
                  <DeviceID>%s</DeviceID>
                  <StartTime>%s</StartTime>
                  <EndTime>%s</EndTime>
                  <Secrecy>0</Secrecy>
                  <Type>%s</Type>
                </Query>
                """, charsetName, sn, channelId, startTimeIso, endTimeIso, type);
        CompletableFuture<List<GbRecordItem>> future = recordInfoRegistry.register(snStr);
        // 10秒兜底回收，避免设备无响应导致聚合表内存泄漏
        CompletableFuture.delayedExecutor(10, TimeUnit.SECONDS)
                .execute(() -> recordInfoRegistry.finishOnTimeout(snStr));
        sendXmlMessage(device, channelId, xml, charsetName);
        log.info("已下发 RecordInfo 录像查询: deviceId={}, channelId={}, range=[{} ~ {}], sn={}",
                device.getDeviceId(), channelId, startTimeIso, endTimeIso, sn);
        return future;
    }

    /**
     * GB/T 28181 语音广播 / 语音对讲通知指令 (Broadcast)，触发设备反向 INVITE 接收平台音频流
     */
    public void sendBroadcast(GbDevice device, String targetChannelId) {
        int sn = nextSn();
        String charsetName = resolveCharset(device);
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Notify>
                  <CmdType>Broadcast</CmdType>
                  <SN>%d</SN>
                  <SourceID>%s</SourceID>
                  <TargetID>%s</TargetID>
                </Notify>
                """, charsetName, sn, sipProperties.getServerId(), targetChannelId);
        sendXmlMessage(device, device.getDeviceId(), xml, charsetName);
        log.info("已下发国标语音广播 Broadcast 指令: deviceId={}, targetChannelId={}, sn={}",
                device.getDeviceId(), targetChannelId, sn);
    }

    /**
     * 设备远程重启指令 (TeleBoot)
     */
    public void sendTeleBoot(GbDevice device) {
        int sn = nextSn();
        String charsetName = resolveCharset(device);
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Control>
                  <CmdType>DeviceControl</CmdType>
                  <SN>%d</SN>
                  <DeviceID>%s</DeviceID>
                  <TeleBoot>Boot</TeleBoot>
                </Control>
                """, charsetName, sn, device.getDeviceId());
        sendXmlMessage(device, device.getDeviceId(), xml, charsetName);
        log.info("已下发 TeleBoot 设备远程重启指令: deviceId={}", device.getDeviceId());
    }

    /**
     * GB/T 28181 告警布防 / 撤防控制指令 (GuardCmd: SetGuard / ResetGuard)
     */
    public void sendGuardCommand(GbDevice device, String targetChannelId, boolean setGuard) {
        int sn = nextSn();
        String charsetName = resolveCharset(device);
        String targetId = (targetChannelId != null && !targetChannelId.isBlank()) ? targetChannelId : device.getDeviceId();
        String guardCmd = setGuard ? "SetGuard" : "ResetGuard";
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Control>
                  <CmdType>DeviceControl</CmdType>
                  <SN>%d</SN>
                  <DeviceID>%s</DeviceID>
                  <GuardCmd>%s</GuardCmd>
                </Control>
                """, charsetName, sn, targetId, guardCmd);
        sendXmlMessage(device, targetId, xml, charsetName);
        log.info("已下发国标{}指令: deviceId={}, targetId={}, sn={}",
                setGuard ? "布防(SetGuard)" : "撤防(ResetGuard)", device.getDeviceId(), targetId, sn);
    }

    /**
     * GB/T 28181 移动设备位置订阅指令 (SUBSCRIBE MobilePosition)
     */
    public void subscribeMobilePosition(GbDevice device, int expires, int intervalSec) {
        try {
            String transport = device.getSipTransport() != null ? device.getSipTransport() : "UDP";
            SipProvider provider = bootstrap.getProvider(transport);
            String charsetName = resolveCharset(device);
            int sn = nextSn();
            String xml = String.format("""
                    <?xml version="1.0" encoding="%s"?>
                    <Query>
                      <CmdType>MobilePosition</CmdType>
                      <SN>%d</SN>
                      <DeviceID>%s</DeviceID>
                      <Interval>%d</Interval>
                    </Query>
                    """, charsetName, sn, device.getDeviceId(), Math.max(1, intervalSec));

            SipURI requestUri = bootstrap.getAddressFactory().createSipURI(
                    device.getDeviceId(), device.getRemoteIp() + ":" + device.getRemotePort());
            requestUri.setTransportParam(transport);

            CallIdHeader callIdHeader = provider.getNewCallId();
            CSeqHeader cSeqHeader = bootstrap.getHeaderFactory().createCSeqHeader(1L, Request.SUBSCRIBE);
            FromHeader fromHeader = createLocalFromHeader();
            ToHeader toHeader = createRemoteToHeader(device.getDeviceId());
            ViaHeader viaHeader = createViaHeader(transport);
            MaxForwardsHeader maxForwards = bootstrap.getHeaderFactory().createMaxForwardsHeader(70);

            Request req = bootstrap.getMessageFactory().createRequest(
                    requestUri, Request.SUBSCRIBE, callIdHeader, cSeqHeader, fromHeader, toHeader,
                    Collections.singletonList(viaHeader), maxForwards);
            req.addHeader(createContactHeader());
            req.addHeader(bootstrap.getHeaderFactory().createEventHeader("presence"));
            req.setExpires(bootstrap.getHeaderFactory().createExpiresHeader(expires));

            ContentTypeHeader contentType = bootstrap.getHeaderFactory()
                    .createContentTypeHeader("Application", "MANSCDP+xml");
            Charset charset = Charset.forName(charsetName.toUpperCase().contains("UTF") ? "UTF-8" : "GBK");
            req.setContent(xml.getBytes(charset), contentType);

            ClientTransaction ct = provider.getNewClientTransaction(req);
            ct.sendRequest();
            log.info("已下发 MobilePosition 位置订阅: deviceId={}, expires={}s, interval={}s, sn={}",
                    device.getDeviceId(), expires, intervalSec, sn);
        } catch (Exception e) {
            throw new BizException(500, "下发 MobilePosition 移动位置订阅失败: " + e.getMessage(), e);
        }
    }

    /**
     * 发起设备历史录像倍速下载 SIP INVITE (s=Download + a=downloadspeed)
     */
    public String sendInviteDownload(GbDevice device,
                                     String channelId,
                                     String mediaSdpIp,
                                     int rtpPort,
                                     String ssrc,
                                     StreamMode streamMode,
                                     long startEpochSec,
                                     long endEpochSec,
                                     int downloadSpeed) {
        GbVersion version = GbVersion.fromCode(device.getGbVersion());
        String sdp = GbSdpBuilder.buildDownloadSdp(
                channelId, mediaSdpIp, rtpPort, ssrc, streamMode, version, startEpochSec, endEpochSec, downloadSpeed);
        return sendInvite(device, channelId, ssrc, sdp);
    }

    /**
     * 历史回放会话内控制 (SIP INFO + Application/MANSRTSP)：
     * 支持 PAUSE(暂停) / PLAY(恢复/倍速) / SEEK(相对起播时间拖拽秒数)
     */
    public void sendPlaybackControl(String callId,
                                    String transport,
                                    String action,
                                    Double scale,
                                    Long seekSeconds) {
        Dialog dialog = dialogManager.get(callId);
        if (dialog == null) {
            throw new BizException(404, "未找到活跃回放会话 Dialog: callId=" + callId);
        }
        int seq = mansrtspCseq.getAndIncrement();
        String mansrtsp;
        if ("PAUSE".equalsIgnoreCase(action)) {
            mansrtsp = "PAUSE MANSRTSP/1.0\r\n"
                    + "CSeq: " + seq + "\r\n"
                    + "PauseTime: now\r\n";
        } else {
            StringBuilder sb = new StringBuilder();
            sb.append("PLAY MANSRTSP/1.0\r\n");
            sb.append("CSeq: ").append(seq).append("\r\n");
            if (scale != null && scale > 0) {
                sb.append("Scale: ").append(scale).append("\r\n");
            }
            if (seekSeconds != null && seekSeconds >= 0) {
                sb.append("Range: npt=").append(seekSeconds).append("-\r\n");
            } else {
                sb.append("Range: npt=now-\r\n");
            }
            mansrtsp = sb.toString();
        }
        try {
            Request info = dialog.createRequest(Request.INFO);
            ContentTypeHeader contentType = bootstrap.getHeaderFactory()
                    .createContentTypeHeader("Application", "MANSRTSP");
            info.setContent(mansrtsp.getBytes(StandardCharsets.UTF_8), contentType);
            SipProvider provider = bootstrap.getProvider(transport);
            ClientTransaction ct = provider.getNewClientTransaction(info);
            dialog.sendRequest(ct);
            log.info("已发送回放控制 SIP INFO: callId={}, action={}, scale={}, seek={}",
                    callId, action, scale, seekSeconds);
        } catch (Exception e) {
            throw new BizException(500, "发送回放 MANSRTSP 控制失败: " + e.getMessage(), e);
        }
    }

    /**
     * 关闭实时预览或回放会话 (SIP BYE)
     */
    public void sendBye(String callId, String transport) {
        Dialog dialog = dialogManager.remove(callId);
        if (dialog == null) {
            log.warn("未找到对应活跃 SIP Dialog，跳过 BYE: callId={}", callId);
            return;
        }
        try {
            Request bye = dialog.createRequest(Request.BYE);
            SipProvider provider = bootstrap.getProvider(transport);
            ClientTransaction ct = provider.getNewClientTransaction(bye);
            dialog.sendRequest(ct);
            log.info("已发送 SIP BYE 关闭媒体流: callId={}", callId);
        } catch (Exception e) {
            log.warn("发送 SIP BYE 异常: callId={}, err={}", callId, e.getMessage());
        }
    }

    private String sendInvite(GbDevice device, String channelId, String ssrc, String sdp) {
        try {
            String transport = device.getSipTransport() != null ? device.getSipTransport() : "UDP";
            SipProvider provider = bootstrap.getProvider(transport);

            SipURI requestUri = bootstrap.getAddressFactory().createSipURI(
                    channelId, device.getRemoteIp() + ":" + device.getRemotePort());
            requestUri.setTransportParam(transport);

            CallIdHeader callIdHeader = provider.getNewCallId();
            CSeqHeader cSeqHeader = bootstrap.getHeaderFactory().createCSeqHeader(1L, Request.INVITE);
            FromHeader fromHeader = createLocalFromHeader();
            ToHeader toHeader = createRemoteToHeader(channelId);
            ViaHeader viaHeader = createViaHeader(transport);
            MaxForwardsHeader maxForwards = bootstrap.getHeaderFactory().createMaxForwardsHeader(70);

            Request invite = bootstrap.getMessageFactory().createRequest(
                    requestUri, Request.INVITE, callIdHeader, cSeqHeader, fromHeader, toHeader,
                    Collections.singletonList(viaHeader), maxForwards);

            invite.addHeader(createContactHeader());
            // GB/T 28181 必需的 Subject 头: 媒体发送者ID:发送方流序号,媒体接收者ID:接收方流序号
            Header subjectHeader = bootstrap.getHeaderFactory().createHeader(
                    "Subject", channelId + ":" + ssrc + "," + sipProperties.getServerId() + ":0");
            invite.addHeader(subjectHeader);

            ContentTypeHeader contentType = bootstrap.getHeaderFactory().createContentTypeHeader("Application", "SDP");
            invite.setContent(sdp.getBytes(StandardCharsets.UTF_8), contentType);

            ClientTransaction ct = provider.getNewClientTransaction(invite);
            ct.sendRequest();
            String callId = callIdHeader.getCallId();
            log.info("已发送 SIP INVITE: deviceId={}, channelId={}, ssrc={}, callId={}",
                    device.getDeviceId(), channelId, ssrc, callId);
            return callId;
        } catch (Exception e) {
            throw new BizException(500, "发送 SIP INVITE 失败: " + e.getMessage(), e);
        }
    }

    private void sendXmlMessage(GbDevice device, String targetId, String xml, String charsetName) {
        try {
            String transport = device.getSipTransport() != null ? device.getSipTransport() : "UDP";
            SipProvider provider = bootstrap.getProvider(transport);

            SipURI requestUri = bootstrap.getAddressFactory().createSipURI(
                    targetId, device.getRemoteIp() + ":" + device.getRemotePort());
            requestUri.setTransportParam(transport);

            CallIdHeader callIdHeader = provider.getNewCallId();
            CSeqHeader cSeqHeader = bootstrap.getHeaderFactory().createCSeqHeader(1L, Request.MESSAGE);
            FromHeader fromHeader = createLocalFromHeader();
            ToHeader toHeader = createRemoteToHeader(targetId);
            ViaHeader viaHeader = createViaHeader(transport);
            MaxForwardsHeader maxForwards = bootstrap.getHeaderFactory().createMaxForwardsHeader(70);

            Request req = bootstrap.getMessageFactory().createRequest(
                    requestUri, Request.MESSAGE, callIdHeader, cSeqHeader, fromHeader, toHeader,
                    Collections.singletonList(viaHeader), maxForwards);

            ContentTypeHeader contentType = bootstrap.getHeaderFactory()
                    .createContentTypeHeader("Application", "MANSCDP+xml");
            Charset charset = Charset.forName(charsetName.toUpperCase().contains("UTF") ? "UTF-8" : "GBK");
            req.setContent(xml.getBytes(charset), contentType);

            ClientTransaction ct = provider.getNewClientTransaction(req);
            ct.sendRequest();
        } catch (Exception e) {
            throw new BizException(500, "发送 SIP MESSAGE 失败: " + e.getMessage(), e);
        }
    }

    private FromHeader createLocalFromHeader() throws Exception {
        SipURI fromUri = bootstrap.getAddressFactory().createSipURI(
                sipProperties.getServerId(), sipProperties.getDomain());
        Address fromAddress = bootstrap.getAddressFactory().createAddress(fromUri);
        return bootstrap.getHeaderFactory().createFromHeader(fromAddress, randomTag());
    }

    private ToHeader createRemoteToHeader(String targetId) throws Exception {
        SipURI toUri = bootstrap.getAddressFactory().createSipURI(targetId, sipProperties.getDomain());
        Address toAddress = bootstrap.getAddressFactory().createAddress(toUri);
        return bootstrap.getHeaderFactory().createToHeader(toAddress, null);
    }

    private ViaHeader createViaHeader(String transport) throws Exception {
        String branch = "z9hG4bK" + UUID.randomUUID().toString().replace("-", "");
        return bootstrap.getHeaderFactory().createViaHeader(
                sipProperties.getPublicIp(), sipProperties.getPort(), transport, branch);
    }

    private ContactHeader createContactHeader() throws Exception {
        SipURI contactUri = bootstrap.getAddressFactory().createSipURI(
                sipProperties.getServerId(), sipProperties.getPublicIp() + ":" + sipProperties.getPort());
        Address contactAddress = bootstrap.getAddressFactory().createAddress(contactUri);
        return bootstrap.getHeaderFactory().createContactHeader(contactAddress);
    }

    private String resolveCharset(GbDevice device) {
        if (device.getCharset() != null && !device.getCharset().isBlank()) {
            return device.getCharset();
        }
        return GbVersion.fromCode(device.getGbVersion()).getDefaultCharset();
    }

    private String randomTag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private int nextSn() {
        return ThreadLocalRandom.current().nextInt(100000, 999999);
    }
}
