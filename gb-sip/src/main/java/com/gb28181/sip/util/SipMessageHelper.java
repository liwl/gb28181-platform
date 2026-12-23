package com.gb28181.sip.util;

import com.gb28181.common.enums.AuthAlgorithm;
import com.gb28181.sip.config.SipProperties;
import com.gb28181.sip.core.SipServerBootstrap;
import gov.nist.javax.sip.header.ExtensionHeaderImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.sip.RequestEvent;
import javax.sip.ServerTransaction;
import javax.sip.SipProvider;
import javax.sip.address.SipURI;
import javax.sip.header.ContactHeader;
import javax.sip.header.ExpiresHeader;
import javax.sip.header.FromHeader;
import javax.sip.header.ViaHeader;
import javax.sip.header.WWWAuthenticateHeader;
import javax.sip.message.Request;
import javax.sip.message.Response;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * SIP 请求解析与标准应答构造工具
 */
@Component
@RequiredArgsConstructor
public class SipMessageHelper {

    private static final DateTimeFormatter GB_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS");

    private final SipServerBootstrap bootstrap;
    private final SipProperties sipProperties;

    public String extractDeviceId(Request request) {
        FromHeader from = (FromHeader) request.getHeader(FromHeader.NAME);
        if (from != null && from.getAddress().getURI() instanceof SipURI sipUri) {
            return sipUri.getUser();
        }
        return null;
    }

    /**
     * 解析经 NAT 修正的真实设备 IP（优先 Via.received）
     */
    public String extractRemoteIp(Request request) {
        ViaHeader via = (ViaHeader) request.getHeader(ViaHeader.NAME);
        if (via == null) {
            return "127.0.0.1";
        }
        String received = via.getReceived();
        return (received != null && !received.isBlank()) ? received : via.getHost();
    }

    /**
     * 解析经 NAT 修正的真实设备端口（优先 Via.rport）
     */
    public int extractRemotePort(Request request) {
        ViaHeader via = (ViaHeader) request.getHeader(ViaHeader.NAME);
        if (via == null) {
            return 5060;
        }
        int rport = via.getRPort();
        return rport > 0 ? rport : via.getPort();
    }

    public String extractTransport(Request request) {
        ViaHeader via = (ViaHeader) request.getHeader(ViaHeader.NAME);
        return via != null && via.getTransport() != null ? via.getTransport().toUpperCase() : "UDP";
    }

    public int extractExpires(Request request) {
        ExpiresHeader expiresHeader = (ExpiresHeader) request.getHeader(ExpiresHeader.NAME);
        if (expiresHeader != null) {
            return expiresHeader.getExpires();
        }
        ContactHeader contactHeader = (ContactHeader) request.getHeader(ContactHeader.NAME);
        if (contactHeader != null && contactHeader.getExpires() >= 0) {
            return contactHeader.getExpires();
        }
        return 3600;
    }

    public void sendSimpleResponse(RequestEvent event, int statusCode) throws Exception {
        Response response = bootstrap.getMessageFactory().createResponse(statusCode, event.getRequest());
        sendResponse(event, response);
    }

    /**
     * 下发 401 Unauthorized 质询，携带对应国标版本摘要算法 (MD5 / SM3)
     */
    public void send401Unauthorized(RequestEvent event, String nonce, AuthAlgorithm algorithm) throws Exception {
        Response response = bootstrap.getMessageFactory().createResponse(Response.UNAUTHORIZED, event.getRequest());
        WWWAuthenticateHeader wwwAuth = bootstrap.getHeaderFactory().createWWWAuthenticateHeader("Digest");
        wwwAuth.setRealm(sipProperties.getDomain());
        wwwAuth.setNonce(nonce);
        wwwAuth.setAlgorithm(algorithm.name());
        response.addHeader(wwwAuth);
        sendResponse(event, response);
    }

    /**
     * 下发 REGISTER 200 OK，携带国标 ISO-8601 Date 头用于设备自动校时。
     * 直接使用 ExtensionHeaderImpl 构造 Date 头，绕过 JAIN-SIP 默认 RFC 1123 DateParser 对周几(wkday)的强校验。
     */
    public void sendRegisterOk(RequestEvent event, int expires) throws Exception {
        Response response = bootstrap.getMessageFactory().createResponse(Response.OK, event.getRequest());
        ExtensionHeaderImpl dateHeader = new ExtensionHeaderImpl("Date");
        dateHeader.setValue(LocalDateTime.now().format(GB_DATE_FORMAT));
        response.addHeader(dateHeader);
        ExpiresHeader expiresHeader = bootstrap.getHeaderFactory().createExpiresHeader(expires);
        response.setExpires(expiresHeader);
        ContactHeader contact = (ContactHeader) event.getRequest().getHeader(ContactHeader.NAME);
        if (contact != null) {
            response.addHeader(contact);
        }
        sendResponse(event, response);
    }

    private void sendResponse(RequestEvent event, Response response) throws Exception {
        ServerTransaction st = event.getServerTransaction();
        if (st == null) {
            SipProvider provider = (SipProvider) event.getSource();
            st = provider.getNewServerTransaction(event.getRequest());
        }
        st.sendResponse(response);
    }
}
