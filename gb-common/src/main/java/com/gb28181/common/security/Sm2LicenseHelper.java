package com.gb28181.common.security;

import org.bouncycastle.asn1.gm.GMNamedCurves;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.generators.ECKeyPairGenerator;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECKeyGenerationParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.signers.SM2Signer;
import org.bouncycastle.math.ec.ECPoint;

import java.math.BigInteger;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Enumeration;
import java.util.TreeSet;

/**
 * 国密 SM2 非对称签名与服务器硬件指纹采集工具（商业 License 防盗版核心）。
 * 基于 BouncyCastle sm2p256v1 标准曲线，纯 Java 全信创架构通用。
 */
public final class Sm2LicenseHelper {

    private static final X9ECParameters SM2_PARAMS = GMNamedCurves.getByName("sm2p256v1");
    private static final ECDomainParameters DOMAIN_PARAMS = new ECDomainParameters(
            SM2_PARAMS.getCurve(), SM2_PARAMS.getG(), SM2_PARAMS.getN(), SM2_PARAMS.getH());

    private Sm2LicenseHelper() {
    }

    /**
     * 采集当前服务器稳定硬件指纹（OS + 架构 + 物理网卡 MAC 集合的 SM3 摘要）
     */
    public static String collectMachineFingerprint() {
        StringBuilder raw = new StringBuilder();
        raw.append(System.getProperty("os.name", "unknown")).append("|");
        raw.append(System.getProperty("os.arch", "unknown")).append("|");
        try {
            raw.append(InetAddress.getLocalHost().getHostName()).append("|");
            TreeSet<String> macs = new TreeSet<>();
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface nif = interfaces.nextElement();
                if (nif.isLoopback() || nif.isVirtual()) {
                    continue;
                }
                byte[] hw = nif.getHardwareAddress();
                if (hw != null && hw.length == 6) {
                    StringBuilder mac = new StringBuilder();
                    for (byte b : hw) {
                        mac.append(String.format("%02X", b));
                    }
                    macs.add(mac.toString());
                }
            }
            raw.append(String.join(",", macs));
        } catch (Exception ignored) {
            raw.append("fallback");
        }
        return DigestAuthHelper.sm3Hex(raw.toString()).substring(0, 32).toUpperCase();
    }

    /**
     * 生成国密 SM2 密钥对 (index 0 = 公钥 Hex, index 1 = 私钥 Hex)
     */
    public static String[] generateKeyPairHex() {
        ECKeyPairGenerator gen = new ECKeyPairGenerator();
        gen.init(new ECKeyGenerationParameters(DOMAIN_PARAMS, new SecureRandom()));
        AsymmetricCipherKeyPair pair = gen.generateKeyPair();
        ECPublicKeyParameters pub = (ECPublicKeyParameters) pair.getPublic();
        ECPrivateKeyParameters pri = (ECPrivateKeyParameters) pair.getPrivate();
        String pubHex = bytesToHex(pub.getQ().getEncoded(false));
        String priHex = pri.getD().toString(16);
        return new String[]{pubHex, priHex};
    }

    /**
     * 使用 SM2 私钥对 License 载荷进行签名，返回 Base64 签名串
     */
    public static String sign(String payload, String privateKeyHex) {
        try {
            ECPrivateKeyParameters priKey = new ECPrivateKeyParameters(new BigInteger(privateKeyHex, 16), DOMAIN_PARAMS);
            SM2Signer signer = new SM2Signer();
            signer.init(true, priKey);
            byte[] data = payload.getBytes(StandardCharsets.UTF_8);
            signer.update(data, 0, data.length);
            return Base64.getEncoder().encodeToString(signer.generateSignature());
        } catch (Exception e) {
            throw new IllegalStateException("SM2 签发 License 失败: " + e.getMessage(), e);
        }
    }

    /**
     * 使用 SM2 公钥验证 License 签名是否合法防篡改
     */
    public static boolean verify(String payload, String signatureBase64, String publicKeyHex) {
        if (payload == null || signatureBase64 == null || publicKeyHex == null) {
            return false;
        }
        try {
            ECPoint q = SM2_PARAMS.getCurve().decodePoint(hexToBytes(publicKeyHex));
            ECPublicKeyParameters pubKey = new ECPublicKeyParameters(q, DOMAIN_PARAMS);
            SM2Signer signer = new SM2Signer();
            signer.init(false, pubKey);
            byte[] data = payload.getBytes(StandardCharsets.UTF_8);
            signer.update(data, 0, data.length);
            return signer.verifySignature(Base64.getDecoder().decode(signatureBase64.trim()));
        } catch (Exception e) {
            return false;
        }
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static byte[] hexToBytes(String hex) {
        String s = hex.trim();
        int len = s.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            out[i / 2] = (byte) Integer.parseInt(s.substring(i, i + 2), 16);
        }
        return out;
    }
}
