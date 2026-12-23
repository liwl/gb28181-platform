package com.gb28181.sip.core;

import javax.sip.Dialog;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存中维护活跃 INVITE Dialog 引用，用于精确发送 ACK / BYE / INFO（回放倍速/拖拽）。
 */
@Component
public class SipDialogManager {

    private final ConcurrentHashMap<String, Dialog> activeDialogs = new ConcurrentHashMap<>();

    public void put(String callId, Dialog dialog) {
        if (callId != null && dialog != null) {
            activeDialogs.put(callId, dialog);
        }
    }

    public Dialog get(String callId) {
        return callId == null ? null : activeDialogs.get(callId);
    }

    public Dialog remove(String callId) {
        return callId == null ? null : activeDialogs.remove(callId);
    }
}
