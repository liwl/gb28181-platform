package com.gb28181.common.security;

import com.gb28181.common.enums.AuthAlgorithm;
import org.bouncycastle.crypto.digests.SM3Digest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/**
 * SIP Digest 摘要认证工具，同时支持 GB/T 28181-2016 (MD5) 与 GB/T 28181-2022 (SM3)。
 * 预留扩展点，后续可无缝切换至硬件密码机 (SDF) 实现。
 */
public final class DigestAuthHelper {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();

    private DigestAuthHelper() {
    }

    /**
     * 生成 32 位十六进制随机 Nonce
     */
    public static String generateNonce() {
        byte[] bytes = new byte[16];
        SECURE_RANDOM.nextBytes(bytes);
        return toHex(bytes);
    }

    /**
     * 校验 RFC 2617 Digest Response（支持 MD5 与国密 SM3，支持 qop=auth 与无 qop 模式）
     */
    public static boolean verify(String username,
                                 String realm,
                                 String password,
                                 String method,
                                 String uri,
                                 String nonce,
                                 String nc,
                                 String cnonce,
                                 String qop,
                                 String clientResponse,
                                 AuthAlgorithm algorithm) {
        if (clientResponse == null || nonce == null || password == null) {
            return false;
        }
        String expected = computeResponse(username, realm, password, method, uri, nonce, nc, cnonce, qop, algorithm);
        return MessageDigest.isEqual(
                expected.toLowerCase().getBytes(StandardCharsets.UTF_8),
                clientResponse.trim().toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
    }

    public static String computeResponse(String username,
                                         String realm,
                                         String password,
                                         String method,
                                         String uri,
                                         String nonce,
                                         String nc,
                                         String cnonce,
                                         String qop,
                                         AuthAlgorithm algorithm) {
        String ha1 = hash(username + ":" + realm + ":" + password, algorithm);
        String ha2 = hash(method + ":" + uri, algorithm);
        if (qop != null && !qop.isBlank() && nc != null && !nc.isBlank() && cnonce != null && !cnonce.isBlank()) {
            return hash(ha1 + ":" + nonce + ":" + nc + ":" + cnonce + ":" + qop + ":" + ha2, algorithm);
        }
        return hash(ha1 + ":" + nonce + ":" + ha2, algorithm);
    }

    /**
     * 计算 SM3 摘要（可用于流防盗链签名、审计日志完整性校验等）
     */
    public static String sm3Hex(String input) {
        byte[] data = input.getBytes(StandardCharsets.UTF_8);
        SM3Digest digest = new SM3Digest();
        digest.update(data, 0, data.length);
        byte[] out = new byte[digest.getDigestSize()];
        digest.doFinal(out, 0);
        return toHex(out);
    }

    public static String md5Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            return toHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 algorithm not available", e);
        }
    }

    private static String hash(String input, AuthAlgorithm algorithm) {
        return algorithm == AuthAlgorithm.SM3 ? sm3Hex(input) : md5Hex(input);
    }

    private static String toHex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            out[i * 2] = HEX_CHARS[v >>> 4];
            out[i * 2 + 1] = HEX_CHARS[v & 0x0F];
        }
        return new String(out);
    }
}
