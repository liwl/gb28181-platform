package com.gb28181.common.security;

import lombok.Data;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 标准离线 .lic 授权文件封装体。
 * 注意：不包含任何公钥字段，防止客户替换公钥自签伪造授权；验签必须使用服务端内置固化的厂商 SM2 公钥。
 */
@Data
public class LicenseEnvelope {

    public static final String HEADER = "-----BEGIN GB28181 SM2 LICENSE-----";
    public static final String FOOTER = "-----END GB28181 SM2 LICENSE-----";

    private String version = "3.0";
    private String customerName;
    private String machineFingerprint;
    private Integer maxChannels;
    private Integer maxStreams;
    private String enabledModules;
    /**
     * ISO-8601 格式: yyyy-MM-ddTHH:mm:ss
     */
    private String issueTime;
    private String expireTime;
    /**
     * 厂商使用离线 SM2 私钥对 canonicalPayload 生成的 Base64 签名
     */
    private String signature;

    public String canonicalPayload() {
        return String.join("|",
                safe(version),
                safe(customerName),
                safe(machineFingerprint),
                String.valueOf(maxChannels != null ? maxChannels : 0),
                String.valueOf(maxStreams != null ? maxStreams : 0),
                safe(enabledModules),
                safe(issueTime),
                safe(expireTime));
    }

    public static String wrapArmor(String json) {
        String b64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8))
                .encodeToString(json.getBytes(StandardCharsets.UTF_8));
        return HEADER + "\n" + b64 + "\n" + FOOTER + "\n";
    }

    public static String unwrapArmor(String licenseText) {
        if (licenseText == null || licenseText.isBlank()) {
            throw new IllegalArgumentException("授权文件内容为空");
        }
        String trimmed = licenseText.trim();
        if (trimmed.startsWith("{")) {
            return trimmed;
        }
        String cleaned = trimmed
                .replace(HEADER, "")
                .replace(FOOTER, "")
                .replaceAll("\\s+", "");
        byte[] decoded = Base64.getDecoder().decode(cleaned);
        return new String(decoded, StandardCharsets.UTF_8);
    }

    private String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
