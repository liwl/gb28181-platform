package com.gb28181.sip.core;

import com.gb28181.sip.config.SipProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.sip.ListeningPoint;
import javax.sip.SipFactory;
import javax.sip.SipProvider;
import javax.sip.SipStack;
import javax.sip.address.AddressFactory;
import javax.sip.header.HeaderFactory;
import javax.sip.message.MessageFactory;
import java.util.Properties;

/**
 * JAIN-SIP 协议栈启动与生命周期管理（同时监听 UDP + TCP 5060）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SipServerBootstrap {

    private final SipProperties sipProperties;
    private final SipEventRouter sipEventRouter;

    @Getter
    private SipStack sipStack;
    @Getter
    private SipProvider udpProvider;
    @Getter
    private SipProvider tcpProvider;
    @Getter
    private AddressFactory addressFactory;
    @Getter
    private HeaderFactory headerFactory;
    @Getter
    private MessageFactory messageFactory;

    @PostConstruct
    public void start() {
        try {
            SipFactory sipFactory = SipFactory.getInstance();
            sipFactory.setPathName("gov.nist");

            Properties props = new Properties();
            props.setProperty("javax.sip.STACK_NAME", "GB28181-SIP-STACK");
            // 自动处理对话内重传，防止并发下异常堆积
            props.setProperty("javax.sip.AUTOMATIC_DIALOG_SUPPORT", "on");
            props.setProperty("gov.nist.javax.sip.THREAD_POOL_SIZE", "64");
            props.setProperty("gov.nist.javax.sip.REENTRANT_LISTENER", "true");
            props.setProperty("gov.nist.javax.sip.DELIVER_UNSOLICITED_NOTIFY", "true");
            // 0 表示关闭底层冗余调试日志，兼顾所有 JAIN-SIP 版本兼容性与高并发吞吐
            props.setProperty("gov.nist.javax.sip.TRACE_LEVEL", "0");

            this.sipStack = sipFactory.createSipStack(props);
            this.addressFactory = sipFactory.createAddressFactory();
            this.headerFactory = sipFactory.createHeaderFactory();
            this.messageFactory = sipFactory.createMessageFactory();

            ListeningPoint udpLp = sipStack.createListeningPoint(
                    sipProperties.getListenIp(), sipProperties.getPort(), ListeningPoint.UDP);
            this.udpProvider = sipStack.createSipProvider(udpLp);
            this.udpProvider.addSipListener(sipEventRouter);

            ListeningPoint tcpLp = sipStack.createListeningPoint(
                    sipProperties.getListenIp(), sipProperties.getPort(), ListeningPoint.TCP);
            this.tcpProvider = sipStack.createSipProvider(tcpLp);
            this.tcpProvider.addSipListener(sipEventRouter);

            log.info("GB/T 28181 SIP 服务端启动成功: serverId={}, domain={}, listen={}:{} (UDP+TCP), publicIp={}",
                    sipProperties.getServerId(), sipProperties.getDomain(),
                    sipProperties.getListenIp(), sipProperties.getPort(), sipProperties.getPublicIp());
        } catch (Exception e) {
            Throwable root = e.getCause() != null ? e.getCause() : e;
            log.error("启动 JAIN-SIP 协议栈失败，根因: {}", root.getMessage(), root);
            throw new IllegalStateException("启动 JAIN-SIP 协议栈失败: " + e.getMessage(), root);
        }
    }

    public SipProvider getProvider(String transport) {
        if ("TCP".equalsIgnoreCase(transport)) {
            return tcpProvider;
        }
        return udpProvider;
    }

    @PreDestroy
    public void stop() {
        if (sipStack != null) {
            sipStack.stop();
            log.info("GB/T 28181 SIP 协议栈已优雅关闭");
        }
    }
}
