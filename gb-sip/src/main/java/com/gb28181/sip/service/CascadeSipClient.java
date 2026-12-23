package com.gb28181.sip.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.gb28181.common.enums.AuthAlgorithm;
import com.gb28181.common.security.DigestAuthHelper;
import com.gb28181.domain.entity.GbCatalogGroup;
import com.gb28181.domain.entity.GbDeviceChannel;
import com.gb28181.domain.entity.GbParentPlatform;
import com.gb28181.domain.entity.GbPlatformChannelRel;
import com.gb28181.domain.mapper.GbCatalogGroupMapper;
import com.gb28181.domain.mapper.GbDeviceChannelMapper;
import com.gb28181.domain.mapper.GbParentPlatformMapper;
import com.gb28181.domain.mapper.GbPlatformChannelRelMapper;
import com.gb28181.sip.config.SipProperties;
import com.gb28181.sip.core.SipServerBootstrap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.sip.ClientTransaction;
import javax.sip.ResponseEvent;
import javax.sip.SipProvider;
import javax.sip.address.Address;
import javax.sip.address.SipURI;
import javax.sip.header.*;
import javax.sip.message.Request;
import javax.sip.message.Response;
import java.nio.charset.Charset;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 向上级国标平台级联客户端 (UAC)：
 * <ul>
 *     <li>向上级 2016/2022 平台发起 REGISTER 注册（MD5/SM3）与 Keepalive 保活</li>
 *     <li>响应上级发来的 DeviceInfo / DeviceStatus / Catalog 目录查询（带编排虚拟目录树分包上报）</li>
 *     <li>支持管理员一键主动向指定上级平台推送编排目录与共享通道 (NOTIFY Catalog)</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CascadeSipClient {

    private static final int CATALOG_BATCH_SIZE = 4;

    private final SipServerBootstrap bootstrap;
    private final SipProperties sipProperties;
    private final GbParentPlatformMapper parentPlatformMapper;
    private final GbPlatformChannelRelMapper platformChannelRelMapper;
    private final GbCatalogGroupMapper catalogGroupMapper;
    private final GbDeviceChannelMapper deviceChannelMapper;

    private final ConcurrentHashMap<String, String> registerCallPlatformMap = new ConcurrentHashMap<>();

    /**
     * 向上级平台发起注册或注销 (expires=0 表示注销)
     */
    public void sendRegister(GbParentPlatform platform, int expires) {
        try {
            String transport = platform.getSipTransport() != null ? platform.getSipTransport() : "UDP";
            SipProvider provider = bootstrap.getProvider(transport);
            CallIdHeader callIdHeader = provider.getNewCallId();
            registerCallPlatformMap.put(callIdHeader.getCallId(), platform.getServerGbId());

            Request register = buildRegisterRequest(platform, callIdHeader, 1L, expires, null);
            ClientTransaction ct = provider.getNewClientTransaction(register);
            ct.sendRequest();
            log.info("向上级级联平台 [{}({})] 发送 REGISTER, expires={}",
                    platform.getPlatformName(), platform.getServerGbId(), expires);
        } catch (Exception e) {
            log.error("向上级级联平台发送 REGISTER 失败: serverGbId={}, err={}",
                    platform.getServerGbId(), e.getMessage());
        }
    }

    /**
     * 处理上级平台返回的 REGISTER 401 / 200 OK 响应
     */
    public void handleRegisterResponse(ResponseEvent event) throws Exception {
        Response response = event.getResponse();
        CallIdHeader callIdHeader = (CallIdHeader) response.getHeader(CallIdHeader.NAME);
        if (callIdHeader == null) {
            return;
        }
        String serverGbId = registerCallPlatformMap.get(callIdHeader.getCallId());
        if (serverGbId == null) {
            return;
        }
        GbParentPlatform platform = parentPlatformMapper.selectOne(new LambdaQueryWrapper<GbParentPlatform>()
                .eq(GbParentPlatform::getServerGbId, serverGbId));
        if (platform == null) {
            return;
        }

        int status = response.getStatusCode();
        if (status == Response.UNAUTHORIZED) {
            WWWAuthenticateHeader wwwAuth = (WWWAuthenticateHeader) response.getHeader(WWWAuthenticateHeader.NAME);
            if (wwwAuth == null) {
                return;
            }
            AuthAlgorithm algo = wwwAuth.getAlgorithm() != null
                    ? AuthAlgorithm.fromString(wwwAuth.getAlgorithm())
                    : AuthAlgorithm.fromString(platform.getAuthAlgorithm());
            String uri = "sip:" + platform.getServerGbId() + "@" + platform.getServerGbDomain();
            String qop = wwwAuth.getQop();
            String cnonce = (qop != null && !qop.isBlank()) ? DigestAuthHelper.generateNonce().substring(0, 16) : null;
            String nc = (qop != null && !qop.isBlank()) ? "00000001" : null;

            String digest = DigestAuthHelper.computeResponse(
                    platform.getDeviceGbId(),
                    wwwAuth.getRealm(),
                    platform.getRegisterPassword(),
                    Request.REGISTER,
                    uri,
                    wwwAuth.getNonce(),
                    nc,
                    cnonce,
                    qop,
                    algo);

            AuthorizationHeader authHeader = bootstrap.getHeaderFactory().createAuthorizationHeader("Digest");
            authHeader.setUsername(platform.getDeviceGbId());
            authHeader.setRealm(wwwAuth.getRealm());
            authHeader.setNonce(wwwAuth.getNonce());
            authHeader.setURI(bootstrap.getAddressFactory().createURI(uri));
            authHeader.setResponse(digest);
            authHeader.setAlgorithm(algo.name());
            if (qop != null && !qop.isBlank()) {
                authHeader.setQop(qop);
                authHeader.setCNonce(cnonce);
                authHeader.setParameter("nc", nc);
            }

            CSeqHeader prevCseq = (CSeqHeader) response.getHeader(CSeqHeader.NAME);
            long nextSeq = prevCseq != null ? prevCseq.getSeqNumber() + 1 : 2L;
            String transport = platform.getSipTransport() != null ? platform.getSipTransport() : "UDP";
            SipProvider provider = bootstrap.getProvider(transport);
            Request authReq = buildRegisterRequest(platform, callIdHeader, nextSeq, platform.getExpires(), authHeader);
            ClientTransaction ct = provider.getNewClientTransaction(authReq);
            ct.sendRequest();
            log.info("向上级平台 [{}] 发送带 {} 鉴权的 REGISTER", serverGbId, algo);
        } else if (status == Response.OK) {
            registerCallPlatformMap.remove(callIdHeader.getCallId());
            ExpiresHeader exp = (ExpiresHeader) response.getHeader(ExpiresHeader.NAME);
            boolean online = exp == null || exp.getExpires() > 0;
            platform.setOnlineStatus(online ? 1 : 0);
            platform.setLastRegisterTime(LocalDateTime.now());
            platform.setUpdateTime(LocalDateTime.now());
            parentPlatformMapper.updateById(platform);
            log.info("上级级联平台 [{}] {} 成功", platform.getPlatformName(), online ? "注册上线" : "注销下线");
        } else if (status >= 400) {
            registerCallPlatformMap.remove(callIdHeader.getCallId());
            platform.setOnlineStatus(0);
            platform.setUpdateTime(LocalDateTime.now());
            parentPlatformMapper.updateById(platform);
            log.warn("上级级联平台 [{}] 注册失败: status={}, reason={}",
                    platform.getPlatformName(), status, response.getReasonPhrase());
        }
    }

    /**
     * 向上级平台发送 Keepalive 心跳
     */
    public void sendKeepalive(GbParentPlatform platform) {
        int sn = nextSn();
        String charsetName = resolveCharset(platform);
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Notify>
                  <CmdType>Keepalive</CmdType>
                  <SN>%d</SN>
                  <DeviceID>%s</DeviceID>
                  <Status>OK</Status>
                </Notify>
                """, charsetName, sn, platform.getDeviceGbId());
        sendMessageToParent(platform, xml, charsetName);
    }

    /**
     * 响应上级级联平台发来的查询指令 (DeviceInfo / DeviceStatus / Catalog)
     */
    public void handleParentQuery(String parentServerGbId, String cmdType, String sn) {
        GbParentPlatform platform = parentPlatformMapper.selectOne(new LambdaQueryWrapper<GbParentPlatform>()
                .eq(GbParentPlatform::getServerGbId, parentServerGbId));
        if (platform == null) {
            log.warn("收到未知上级平台 [{}] 的 {} 查询，已忽略", parentServerGbId, cmdType);
            return;
        }
        String replySn = (sn != null && !sn.isBlank()) ? sn : String.valueOf(nextSn());
        switch (cmdType) {
            case "DeviceInfo" -> sendDeviceInfoResponse(platform, replySn);
            case "DeviceStatus" -> sendDeviceStatusResponse(platform, replySn);
            case "Catalog" -> sendCatalogItems(platform, replySn, false);
            default -> log.debug("暂未处理的上级平台查询类型: serverGbId={}, cmdType={}", parentServerGbId, cmdType);
        }
    }

    /**
     * 主动向上级平台推送已编排的虚拟目录树与共享通道 (NOTIFY Catalog)
     *
     * @return 推送的总条目数（虚拟目录节点 + 共享通道）
     */
    public int pushCatalogToParent(GbParentPlatform platform) {
        return sendCatalogItems(platform, String.valueOf(nextSn()), true);
    }

    private void sendDeviceInfoResponse(GbParentPlatform platform, String sn) {
        Long channelCount = platformChannelRelMapper.selectCount(new LambdaQueryWrapper<GbPlatformChannelRel>()
                .eq(GbPlatformChannelRel::getPlatformId, platform.getId()));
        String charsetName = resolveCharset(platform);
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Response>
                  <CmdType>DeviceInfo</CmdType>
                  <SN>%s</SN>
                  <DeviceID>%s</DeviceID>
                  <Result>OK</Result>
                  <DeviceName>GB28181-Xinchuang-Platform</DeviceName>
                  <Manufacturer>SelfDeveloped</Manufacturer>
                  <Model>GB28181-2016/2022</Model>
                  <Firmware>1.1.0</Firmware>
                  <Channel>%d</Channel>
                </Response>
                """, charsetName, sn, platform.getDeviceGbId(), channelCount != null ? channelCount : 0);
        sendMessageToParent(platform, xml, charsetName);
        log.info("已向上级平台 [{}] 回复 DeviceInfo: sharedChannels={}", platform.getPlatformName(), channelCount);
    }

    private void sendDeviceStatusResponse(GbParentPlatform platform, String sn) {
        String charsetName = resolveCharset(platform);
        String xml = String.format("""
                <?xml version="1.0" encoding="%s"?>
                <Response>
                  <CmdType>DeviceStatus</CmdType>
                  <SN>%s</SN>
                  <DeviceID>%s</DeviceID>
                  <Result>OK</Result>
                  <Online>ONLINE</Online>
                  <Status>OK</Status>
                </Response>
                """, charsetName, sn, platform.getDeviceGbId());
        sendMessageToParent(platform, xml, charsetName);
    }

    /**
     * 将授权给该上级平台的编排目录树与通道分包上报（每包最多 4 条，防止 UDP 超 MTU 分片丢包）
     */
    private int sendCatalogItems(GbParentPlatform platform, String sn, boolean asNotify) {
        List<GbPlatformChannelRel> rels = platformChannelRelMapper.selectList(
                new LambdaQueryWrapper<GbPlatformChannelRel>()
                        .eq(GbPlatformChannelRel::getPlatformId, platform.getId()));

        List<GbCatalogGroup> allGroups = catalogGroupMapper.selectList(
                new LambdaQueryWrapper<GbCatalogGroup>().orderByAsc(GbCatalogGroup::getSortOrder));
        Map<Long, GbCatalogGroup> groupById = new HashMap<>();
        for (GbCatalogGroup g : allGroups) {
            groupById.put(g.getId(), g);
        }

        // 递归收集所有用到的编排目录节点及其祖先节点，确保推送给上级的树结构完整
        LinkedHashMap<Long, GbCatalogGroup> includedGroups = new LinkedHashMap<>();
        for (GbPlatformChannelRel rel : rels) {
            Long gid = rel.getGroupId();
            while (gid != null && gid != 0L && groupById.containsKey(gid)) {
                GbCatalogGroup grp = groupById.get(gid);
                includedGroups.put(grp.getId(), grp);
                gid = grp.getParentId();
            }
        }

        List<String> xmlItems = new ArrayList<>();
        // 1. 先拼装虚拟目录节点 (215 业务分组 / 216 虚拟组织)
        for (GbCatalogGroup g : includedGroups.values()) {
            String parentCode = (g.getParentId() != null && g.getParentId() != 0L && groupById.containsKey(g.getParentId()))
                    ? groupById.get(g.getParentId()).getGroupCode()
                    : platform.getDeviceGbId();
            String bizGroupTag = (g.getBusinessGroupId() != null && !g.getBusinessGroupId().isBlank())
                    ? "<BusinessGroupID>" + escapeXml(g.getBusinessGroupId()) + "</BusinessGroupID>"
                    : "";
            String eventTag = asNotify ? "<Event>UPDATE</Event>" : "";
            xmlItems.add(String.format("""
                    <Item>
                      <DeviceID>%s</DeviceID>
                      <Name>%s</Name>
                      <ParentID>%s</ParentID>
                      %s
                      %s
                    </Item>""",
                    escapeXml(g.getGroupCode()),
                    escapeXml(g.getGroupName()),
                    escapeXml(parentCode),
                    bizGroupTag,
                    eventTag));
        }

        // 2. 再拼装共享物理通道
        for (GbPlatformChannelRel rel : rels) {
            GbDeviceChannel ch = deviceChannelMapper.selectOne(new LambdaQueryWrapper<GbDeviceChannel>()
                    .eq(GbDeviceChannel::getDeviceId, rel.getDeviceId())
                    .eq(GbDeviceChannel::getChannelId, rel.getChannelId()));
            String displayName = (rel.getCustomName() != null && !rel.getCustomName().isBlank())
                    ? rel.getCustomName()
                    : (ch != null && ch.getChannelName() != null ? ch.getChannelName() : rel.getChannelId());
            String parentCode = (rel.getGroupId() != null && groupById.containsKey(rel.getGroupId()))
                    ? groupById.get(rel.getGroupId()).getGroupCode()
                    : platform.getDeviceGbId();
            String status = (ch != null && ch.getOnlineStatus() != null && ch.getOnlineStatus() == 1) ? "ON" : "OFF";
            String manufacturer = (ch != null && ch.getManufacturer() != null) ? ch.getManufacturer() : "SelfDeveloped";
            String model = (ch != null && ch.getModel() != null) ? ch.getModel() : "IPC";
            String civilCode = (ch != null && ch.getCivilCode() != null && !ch.getCivilCode().isBlank())
                    ? ch.getCivilCode()
                    : sipProperties.getDomain().substring(0, Math.min(6, sipProperties.getDomain().length()));
            int ptzType = (ch != null && ch.getPtzType() != null) ? ch.getPtzType() : 3;
            String eventTag = asNotify ? "<Event>UPDATE</Event>" : "";

            xmlItems.add(String.format("""
                    <Item>
                      <DeviceID>%s</DeviceID>
                      <Name>%s</Name>
                      <Manufacturer>%s</Manufacturer>
                      <Model>%s</Model>
                      <Owner>Owner</Owner>
                      <CivilCode>%s</CivilCode>
                      <Address>Address</Address>
                      <Parental>0</Parental>
                      <ParentID>%s</ParentID>
                      <SafetyWay>0</SafetyWay>
                      <RegisterWay>1</RegisterWay>
                      <Secrecy>0</Secrecy>
                      <Status>%s</Status>
                      <Info><PTZType>%d</PTZType></Info>
                      %s
                    </Item>""",
                    escapeXml(rel.getChannelId()),
                    escapeXml(displayName),
                    escapeXml(manufacturer),
                    escapeXml(model),
                    escapeXml(civilCode),
                    escapeXml(parentCode),
                    status,
                    ptzType,
                    eventTag));
        }

        String charsetName = resolveCharset(platform);
        String rootTag = asNotify ? "Notify" : "Response";
        int sumNum = xmlItems.size();
        if (sumNum == 0) {
            String emptyXml = String.format("""
                    <?xml version="1.0" encoding="%s"?>
                    <%s>
                      <CmdType>Catalog</CmdType>
                      <SN>%s</SN>
                      <DeviceID>%s</DeviceID>
                      <SumNum>0</SumNum>
                      <DeviceList Num="0"/>
                    </%s>
                    """, charsetName, rootTag, sn, platform.getDeviceGbId(), rootTag);
            sendMessageToParent(platform, emptyXml, charsetName);
            return 0;
        }

        for (int i = 0; i < sumNum; i += CATALOG_BATCH_SIZE) {
            List<String> slice = xmlItems.subList(i, Math.min(i + CATALOG_BATCH_SIZE, sumNum));
            StringBuilder itemsBuilder = new StringBuilder();
            for (String itemXml : slice) {
                itemsBuilder.append(itemXml).append("\n");
            }
            String xml = String.format("""
                    <?xml version="1.0" encoding="%s"?>
                    <%s>
                      <CmdType>Catalog</CmdType>
                      <SN>%s</SN>
                      <DeviceID>%s</DeviceID>
                      <SumNum>%d</SumNum>
                      <DeviceList Num="%d">
                    %s  </DeviceList>
                    </%s>
                    """, charsetName, rootTag, sn, platform.getDeviceGbId(), sumNum, slice.size(), itemsBuilder, rootTag);
            sendMessageToParent(platform, xml, charsetName);
        }

        log.info("已向上级平台 [{}] {} 编排目录: 总条目={} (虚拟目录={}, 通道={})",
                platform.getPlatformName(), asNotify ? "主动推送" : "回复查询",
                sumNum, includedGroups.size(), rels.size());
        return sumNum;
    }

    private void sendMessageToParent(GbParentPlatform platform, String xml, String charsetName) {
        try {
            String transport = platform.getSipTransport() != null ? platform.getSipTransport() : "UDP";
            SipProvider provider = bootstrap.getProvider(transport);

            SipURI reqUri = bootstrap.getAddressFactory().createSipURI(
                    platform.getServerGbId(), platform.getServerIp() + ":" + platform.getServerPort());
            reqUri.setTransportParam(transport);

            SipURI fromUri = bootstrap.getAddressFactory().createSipURI(
                    platform.getDeviceGbId(), sipProperties.getDomain());
            FromHeader from = bootstrap.getHeaderFactory().createFromHeader(
                    bootstrap.getAddressFactory().createAddress(fromUri), randomTag());

            SipURI toUri = bootstrap.getAddressFactory().createSipURI(
                    platform.getServerGbId(), platform.getServerGbDomain());
            ToHeader to = bootstrap.getHeaderFactory().createToHeader(
                    bootstrap.getAddressFactory().createAddress(toUri), null);

            ViaHeader via = bootstrap.getHeaderFactory().createViaHeader(
                    sipProperties.getPublicIp(), sipProperties.getPort(), transport,
                    "z9hG4bK" + UUID.randomUUID().toString().replace("-", ""));
            CallIdHeader callId = provider.getNewCallId();
            CSeqHeader cseq = bootstrap.getHeaderFactory().createCSeqHeader(1L, Request.MESSAGE);
            MaxForwardsHeader maxForwards = bootstrap.getHeaderFactory().createMaxForwardsHeader(70);

            Request msg = bootstrap.getMessageFactory().createRequest(
                    reqUri, Request.MESSAGE, callId, cseq, from, to,
                    Collections.singletonList(via), maxForwards);
            ContentTypeHeader contentType = bootstrap.getHeaderFactory()
                    .createContentTypeHeader("Application", "MANSCDP+xml");
            Charset charset = Charset.forName(charsetName.toUpperCase().contains("UTF") ? "UTF-8" : "GBK");
            msg.setContent(xml.getBytes(charset), contentType);

            ClientTransaction ct = provider.getNewClientTransaction(msg);
            ct.sendRequest();
        } catch (Exception e) {
            log.warn("向上级平台 [{}] 发送 SIP MESSAGE 异常: {}", platform.getPlatformName(), e.getMessage());
        }
    }

    private Request buildRegisterRequest(GbParentPlatform platform,
                                         CallIdHeader callIdHeader,
                                         long cseqNum,
                                         int expires,
                                         AuthorizationHeader authHeader) throws Exception {
        String transport = platform.getSipTransport() != null ? platform.getSipTransport() : "UDP";
        SipURI reqUri = bootstrap.getAddressFactory().createSipURI(
                platform.getServerGbId(), platform.getServerIp() + ":" + platform.getServerPort());
        reqUri.setTransportParam(transport);

        SipURI fromUri = bootstrap.getAddressFactory().createSipURI(
                platform.getDeviceGbId(), sipProperties.getDomain());
        Address fromAddr = bootstrap.getAddressFactory().createAddress(fromUri);
        FromHeader from = bootstrap.getHeaderFactory().createFromHeader(fromAddr, randomTag());

        SipURI toUri = bootstrap.getAddressFactory().createSipURI(
                platform.getDeviceGbId(), platform.getServerGbDomain());
        ToHeader to = bootstrap.getHeaderFactory().createToHeader(
                bootstrap.getAddressFactory().createAddress(toUri), null);

        ViaHeader via = bootstrap.getHeaderFactory().createViaHeader(
                sipProperties.getPublicIp(), sipProperties.getPort(), transport,
                "z9hG4bK" + UUID.randomUUID().toString().replace("-", ""));
        CSeqHeader cseq = bootstrap.getHeaderFactory().createCSeqHeader(cseqNum, Request.REGISTER);
        MaxForwardsHeader maxForwards = bootstrap.getHeaderFactory().createMaxForwardsHeader(70);

        Request req = bootstrap.getMessageFactory().createRequest(
                reqUri, Request.REGISTER, callIdHeader, cseq, from, to,
                Collections.singletonList(via), maxForwards);

        SipURI contactUri = bootstrap.getAddressFactory().createSipURI(
                platform.getDeviceGbId(), sipProperties.getPublicIp() + ":" + sipProperties.getPort());
        req.addHeader(bootstrap.getHeaderFactory().createContactHeader(
                bootstrap.getAddressFactory().createAddress(contactUri)));
        req.setExpires(bootstrap.getHeaderFactory().createExpiresHeader(expires));

        if (authHeader != null) {
            req.addHeader(authHeader);
        }
        return req;
    }

    private String resolveCharset(GbParentPlatform platform) {
        if (platform.getCharset() != null && !platform.getCharset().isBlank()) {
            return platform.getCharset();
        }
        return "2022".equals(platform.getGbVersion()) ? "UTF-8" : "GB2312";
    }

    private String escapeXml(String input) {
        if (input == null) {
            return "";
        }
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private String randomTag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private int nextSn() {
        return ThreadLocalRandom.current().nextInt(100000, 999999);
    }
}
