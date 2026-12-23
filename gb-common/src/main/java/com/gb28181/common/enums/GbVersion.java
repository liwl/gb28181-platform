package com.gb28181.common.enums;

import lombok.Getter;

/**
 * 支持的国标协议版本（完整覆盖 2011 / 2016 / 2022 三代标准）
 */
@Getter
public enum GbVersion {
    GB2011("2011", "GB/T 28181-2011", "GB2312", StreamMode.UDP),
    GB2016("2016", "GB/T 28181-2016", "GB2312", StreamMode.TCP_PASSIVE),
    GB2022("2022", "GB/T 28181-2022", "UTF-8", StreamMode.TCP_PASSIVE);

    private final String code;
    private final String standardName;
    private final String defaultCharset;
    private final StreamMode defaultStreamMode;

    GbVersion(String code, String standardName, String defaultCharset, StreamMode defaultStreamMode) {
        this.code = code;
        this.standardName = standardName;
        this.defaultCharset = defaultCharset;
        this.defaultStreamMode = defaultStreamMode;
    }

    public static GbVersion fromCode(String code) {
        if (code == null) {
            return GB2016;
        }
        String normalized = code.trim();
        for (GbVersion v : values()) {
            if (v.code.equalsIgnoreCase(normalized)) {
                return v;
            }
        }
        return GB2016;
    }
}
