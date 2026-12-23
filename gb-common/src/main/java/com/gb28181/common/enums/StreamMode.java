package com.gb28181.common.enums;

/**
 * RTP 媒体流传输模式
 */
public enum StreamMode {
    UDP,
    TCP_PASSIVE,
    TCP_ACTIVE;

    public static StreamMode fromString(String value) {
        if (value == null || value.isBlank()) {
            return TCP_PASSIVE;
        }
        String normalized = value.trim().toUpperCase().replace("-", "_");
        for (StreamMode mode : values()) {
            if (mode.name().equals(normalized)) {
                return mode;
            }
        }
        return TCP_PASSIVE;
    }
}
