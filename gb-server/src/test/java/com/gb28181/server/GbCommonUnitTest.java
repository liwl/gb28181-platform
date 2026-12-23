package com.gb28181.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gb28181.common.enums.AuthAlgorithm;
import com.gb28181.common.enums.GbVersion;
import com.gb28181.common.enums.StreamMode;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.common.security.LicenseEnvelope;
import com.gb28181.common.security.Sm2LicenseHelper;
import com.gb28181.common.util.GbXmlUtils;
import com.gb28181.common.util.PtzCommandBuilder;
import com.gb28181.domain.entity.GbSdkDevice;
import com.gb28181.sdk.driver.DahuaSdkDriver;
import com.gb28181.sdk.driver.HikvisionSdkDriver;
import com.gb28181.sip.util.GbSdpBuilder;
import org.dom4j.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 国标核心基础能力与商用组件单元测试：
 * MD5/SM3 Digest、PTZ 指令、GBK/UTF-8 XML、GB2011/2016/2022 SDP、国密 SM2 License、海康/大华 SDK 驱动
 */
class GbCommonUnitTest {

    @Test
    void testDigestAuthMd5AndSm3() {
        String nonce = DigestAuthHelper.generateNonce();
        String uri = "sip:34020000002000000001@3402000000";

        String md5Resp = DigestAuthHelper.computeResponse(
                "34020000001320000001", "3402000000", "admin123",
                "REGISTER", uri, nonce, null, null, null, AuthAlgorithm.MD5);
        assertTrue(DigestAuthHelper.verify(
                "34020000001320000001", "3402000000", "admin123",
                "REGISTER", uri, nonce, null, null, null, md5Resp, AuthAlgorithm.MD5));

        String sm3Resp = DigestAuthHelper.computeResponse(
                "34020000001320000002", "3402000000", "admin123",
                "REGISTER", uri, nonce, "00000001", "abcdef12", "auth", AuthAlgorithm.SM3);
        assertEquals(64, sm3Resp.length());
        assertTrue(DigestAuthHelper.verify(
                "34020000001320000002", "3402000000", "admin123",
                "REGISTER", uri, nonce, "00000001", "abcdef12", "auth", sm3Resp, AuthAlgorithm.SM3));
    }

    @Test
    void testSm2LicenseSignAndTamperDetection() throws Exception {
        String[] vendorKp = Sm2LicenseHelper.generateKeyPairHex();
        String[] attackerKp = Sm2LicenseHelper.generateKeyPairHex();

        LicenseEnvelope env = new LicenseEnvelope();
        env.setCustomerName("某政务客户");
        env.setMachineFingerprint("FP123456");
        env.setMaxChannels(2000);
        env.setMaxStreams(500);
        env.setEnabledModules("GB2011,GB2016,GB2022,SDK");
        env.setIssueTime("2026-12-20T00:00:00");
        env.setExpireTime("2027-12-20T00:00:00");
        env.setSignature(Sm2LicenseHelper.sign(env.canonicalPayload(), vendorKp[1]));

        ObjectMapper mapper = new ObjectMapper();
        String armor = LicenseEnvelope.wrapArmor(mapper.writeValueAsString(env));
        LicenseEnvelope parsed = mapper.readValue(LicenseEnvelope.unwrapArmor(armor), LicenseEnvelope.class);

        // 厂商固化公钥验签通过
        assertTrue(Sm2LicenseHelper.verify(parsed.canonicalPayload(), parsed.getSignature(), vendorKp[0]));
        // 篡改通道配额或使用伪造密钥均必须失败
        parsed.setMaxChannels(99999);
        assertFalse(Sm2LicenseHelper.verify(parsed.canonicalPayload(), parsed.getSignature(), vendorKp[0]));
        assertFalse(Sm2LicenseHelper.verify(env.canonicalPayload(), env.getSignature(), attackerKp[0]));
        assertNotNull(Sm2LicenseHelper.collectMachineFingerprint());
    }

    @Test
    void testPtzCommandBuilder() {
        assertEquals("A50F0100000000B5", PtzCommandBuilder.buildStopCommand());
        assertEquals("A50F018200010038", PtzCommandBuilder.buildPresetCommand(PtzCommandBuilder.CMD_PRESET_CALL, 1));
    }

    @Test
    void testXmlParsingGbkAndUtf8() {
        String gbkXml = "<?xml version=\"1.0\" encoding=\"GB2312\"?><Notify><CmdType>Keepalive</CmdType><Name>海康球机</Name></Notify>";
        Document gbkDoc = GbXmlUtils.parse(gbkXml.getBytes(Charset.forName("GBK")), "GB2312");
        assertEquals("海康球机", GbXmlUtils.getText(gbkDoc.getRootElement(), "Name"));

        String utf8Xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Response><CmdType>Catalog</CmdType><Name>大华新国标2022</Name></Response>";
        Document utf8Doc = GbXmlUtils.parse(utf8Xml.getBytes(StandardCharsets.UTF_8), "UTF-8");
        assertEquals("大华新国标2022", GbXmlUtils.getText(utf8Doc.getRootElement(), "Name"));
    }

    @Test
    void testSdpBuilderFor2011And2016And2022() {
        // GB/T 28181-2011 即使传入 TCP_PASSIVE 也必须自动降级为标准 UDP RTP/AVP 且携带 f=
        String sdp2011 = GbSdpBuilder.buildLivePlaySdp(
                "34020000001320000001", "192.168.1.100", 30002, "0000000001",
                StreamMode.TCP_PASSIVE, GbVersion.GB2011, null);
        assertTrue(sdp2011.contains("RTP/AVP 96 98 97"));
        assertFalse(sdp2011.contains("TCP/RTP/AVP"));
        assertTrue(sdp2011.contains("f=\r\n"));

        String sdp2016 = GbSdpBuilder.buildLivePlaySdp(
                "34020000001320000001", "192.168.1.100", 30002, "0000000001",
                StreamMode.TCP_PASSIVE, GbVersion.GB2016, null);
        assertTrue(sdp2016.contains("TCP/RTP/AVP"));
        assertTrue(sdp2016.contains("a=setup:passive"));

        String sdp2022 = GbSdpBuilder.buildLivePlaySdp(
                "34020000001320000002", "192.168.1.100", 30004, "0000000002",
                StreamMode.TCP_PASSIVE, GbVersion.GB2022, 1);
        assertTrue(sdp2022.contains("a=rtpmap:99 H265/90000"));
        assertTrue(sdp2022.contains("a=streamnumber:1"));
    }

    @Test
    void testHikvisionAndDahuaRtspBuilders() {
        ObjectProvider<List<com.gb28181.sdk.spi.NativeSdkBridge>> emptyProvider = new ObjectProvider<>() {
            @Override public List<com.gb28181.sdk.spi.NativeSdkBridge> getObject(Object... args) { return List.of(); }
            @Override public List<com.gb28181.sdk.spi.NativeSdkBridge> getIfAvailable() { return List.of(); }
            @Override public List<com.gb28181.sdk.spi.NativeSdkBridge> getIfUnique() { return List.of(); }
            @Override public List<com.gb28181.sdk.spi.NativeSdkBridge> getObject() { return List.of(); }
        };

        GbSdkDevice dev = new GbSdkDevice();
        dev.setHostIp("192.168.110.64");
        dev.setRtspPort(554);
        dev.setUsername("admin");
        dev.setPassword("pass123");

        HikvisionSdkDriver hik = new HikvisionSdkDriver(emptyProvider);
        assertEquals("rtsp://admin:pass123@192.168.110.64:554/Streaming/Channels/101", hik.buildRtspUrl(dev, 1, 0));
        assertEquals("rtsp://admin:pass123@192.168.110.64:554/Streaming/Channels/202", hik.buildRtspUrl(dev, 2, 1));

        DahuaSdkDriver dahua = new DahuaSdkDriver(emptyProvider);
        assertEquals("rtsp://admin:pass123@192.168.110.64:554/cam/realmonitor?channel=1&subtype=0", dahua.buildRtspUrl(dev, 1, 0));
        assertEquals("rtsp://admin:pass123@192.168.110.64:554/cam/realmonitor?channel=3&subtype=1", dahua.buildRtspUrl(dev, 3, 1));
    }
}
