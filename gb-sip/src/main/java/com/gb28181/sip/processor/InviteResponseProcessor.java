package com.gb28181.sip.processor;

import com.gb28181.sip.core.SipDialogManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.sip.Dialog;
import javax.sip.ResponseEvent;
import javax.sip.header.CSeqHeader;
import javax.sip.message.Request;
import javax.sip.message.Response;

/**
 * 处理平台发起 INVITE 后的设备响应（200 OK -> 发送 ACK 并缓存 Dialog）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InviteResponseProcessor {

    private final SipDialogManager dialogManager;

    public void handle(ResponseEvent event) throws Exception {
        Response response = event.getResponse();
        int statusCode = response.getStatusCode();
        if (statusCode == Response.TRYING || statusCode == Response.RINGING) {
            return;
        }
        if (statusCode == Response.OK) {
            Dialog dialog = event.getDialog();
            CSeqHeader cseq = (CSeqHeader) response.getHeader(CSeqHeader.NAME);
            if (dialog != null && cseq != null) {
                Request ack = dialog.createAck(cseq.getSeqNumber());
                dialog.sendAck(ack);
                String callId = dialog.getCallId().getCallId();
                dialogManager.put(callId, dialog);
                log.info("收到 INVITE 200 OK 并已回复 ACK，等待设备推流: callId={}", callId);
            }
            return;
        }
        if (statusCode >= 400) {
            log.warn("INVITE 点播被设备拒绝: status={}, reason={}", statusCode, response.getReasonPhrase());
        }
    }
}
