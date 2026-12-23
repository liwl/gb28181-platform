package com.gb28181.licensetool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.gb28181.common.security.LicenseEnvelope;
import com.gb28181.common.security.Sm2LicenseHelper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * 厂商侧独立离线国密 SM2 License 签发与校验 CLI 程序（绝不随业务程序交付给客户）。
 * <p>
 * 使用方式：
 * 1. 生成厂商 SM2 密钥对（公钥烧录进服务端 gb.license.public-key，私钥厂商离线保密）：
 *    java -jar gb-license-tool.jar keygen
 * 2. 为客户签发绑定硬件指纹的 .lic 离线授权文件：
 *    java -jar gb-license-tool.jar issue \
 *      --private-key <HEX> --customer "某省政务" --fingerprint <客户机器指纹> \
 *      --max-channels 2000 --max-streams 500 --days 365 \
 *      --modules "GB2011,GB2016,GB2022,SDK,CASCADE,CLOUD_RECORD,VQD,OPENAPI" \
 *      --out customer.lic
 * 3. 离线校验 .lic 文件：
 *    java -jar gb-license-tool.jar verify --public-key <HEX> --file customer.lic
 */
public class LicenseToolCli {

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            printUsage();
            return;
        }
        String cmd = args[0].toLowerCase();
        Map<String, String> opts = parseArgs(args);

        switch (cmd) {
            case "keygen" -> runKeygen();
            case "issue" -> runIssue(opts);
            case "verify" -> runVerify(opts);
            default -> printUsage();
        }
    }

    private static void runKeygen() {
        String[] kp = Sm2LicenseHelper.generateKeyPairHex();
        System.out.println("========== 国密 SM2 厂商授权密钥对已生成 ==========");
        System.out.println("[公钥 - 固化到服务端 gb.license.public-key]:");
        System.out.println(kp[0]);
        System.out.println();
        System.out.println("[私钥 - 仅厂商离线严格保管，严禁泄露或部署至客户机]:");
        System.out.println(kp[1]);
        System.out.println("===================================================");
    }

    private static void runIssue(Map<String, String> opts) throws Exception {
        String privateKey = requireOpt(opts, "private-key");
        String customer = requireOpt(opts, "customer");
        String fingerprint = requireOpt(opts, "fingerprint");
        int maxChannels = Integer.parseInt(opts.getOrDefault("max-channels", "500"));
        int maxStreams = Integer.parseInt(opts.getOrDefault("max-streams", "100"));
        int days = Integer.parseInt(opts.getOrDefault("days", "365"));
        String modules = opts.getOrDefault("modules", "GB2011,GB2016,GB2022,SDK,CASCADE,CLOUD_RECORD,VQD,OPENAPI");
        String outFile = opts.getOrDefault("out", "license.lic");

        LocalDateTime now = LocalDateTime.now().withNano(0);
        LocalDateTime expire = now.plusDays(days);

        LicenseEnvelope env = new LicenseEnvelope();
        env.setVersion("3.0");
        env.setCustomerName(customer);
        env.setMachineFingerprint(fingerprint.trim().toUpperCase());
        env.setMaxChannels(maxChannels);
        env.setMaxStreams(maxStreams);
        env.setEnabledModules(modules);
        env.setIssueTime(now.format(FMT));
        env.setExpireTime(expire.format(FMT));
        env.setSignature(Sm2LicenseHelper.sign(env.canonicalPayload(), privateKey));

        String armored = LicenseEnvelope.wrapArmor(MAPPER.writeValueAsString(env));
        Path path = Path.of(outFile);
        Files.writeString(path, armored, StandardCharsets.UTF_8);
        System.out.println("签发成功！离线授权文件已写入: " + path.toAbsolutePath());
        System.out.println("授权客户: " + customer + " | 指纹: " + fingerprint + " | 通道上限: " + maxChannels + " | 到期: " + expire);
    }

    private static void runVerify(Map<String, String> opts) throws Exception {
        String publicKey = requireOpt(opts, "public-key");
        String file = requireOpt(opts, "file");
        String content = Files.readString(Path.of(file), StandardCharsets.UTF_8);
        String json = LicenseEnvelope.unwrapArmor(content);
        LicenseEnvelope env = MAPPER.readValue(json, LicenseEnvelope.class);

        boolean sigOk = Sm2LicenseHelper.verify(env.canonicalPayload(), env.getSignature(), publicKey);
        System.out.println("SM2 签名校验结果: " + (sigOk ? "PASS (合法)" : "FAIL (非法或已被篡改)"));
        System.out.println("客户名称: " + env.getCustomerName());
        System.out.println("绑定指纹: " + env.getMachineFingerprint());
        System.out.println("通道上限: " + env.getMaxChannels() + " | 并发流上限: " + env.getMaxStreams());
        System.out.println("授权模块: " + env.getEnabledModules());
        System.out.println("有效期至: " + env.getExpireTime());
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> map = new HashMap<>();
        for (int i = 1; i < args.length; i++) {
            if (args[i].startsWith("--") && i + 1 < args.length) {
                map.put(args[i].substring(2), args[i + 1]);
                i++;
            }
        }
        return map;
    }

    private static String requireOpt(Map<String, String> opts, String key) {
        String v = opts.get(key);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("缺少必需参数: --" + key);
        }
        return v;
    }

    private static void printUsage() {
        System.out.println("GB28181 厂商离线 SM2 License 签发工具");
        System.out.println("命令:");
        System.out.println("  keygen");
        System.out.println("  issue  --private-key <HEX> --customer <客户名> --fingerprint <硬件指纹> [--max-channels 500] [--max-streams 100] [--days 365] [--modules ...] [--out license.lic]");
        System.out.println("  verify --public-key <HEX> --file <license.lic>");
    }
}
