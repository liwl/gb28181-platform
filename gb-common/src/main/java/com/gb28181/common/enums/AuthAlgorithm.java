package com.gb28181.common.enums;

/**
 * 国标 SIP 注册摘要认证算法
 * <ul>
 *     <li>MD5: GB/T 28181-2016 标准默认</li>
 *     <li>SM3: GB/T 28181-2022 国密摘要标准</li>
 * </ul>
 */
public enum AuthAlgorithm {
    MD5,
    SM3;

    public static AuthAlgorithm fromString(String value) {
        if (value == null || value.isBlank()) {
            return MD5;
        }
        if ("SM3".equalsIgnoreCase(value.trim())) {
            return SM3;
        }
        return MD5;
    }
}
