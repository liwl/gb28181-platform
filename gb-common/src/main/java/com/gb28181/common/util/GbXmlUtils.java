package com.gb28181.common.util;

import com.gb28181.common.exception.BizException;
import org.dom4j.Document;
import org.dom4j.Element;
import org.dom4j.io.SAXReader;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 国标 MANSCDP XML 解析工具，自动兼容 GB/T 28181-2016 (GB2312/GBK) 与 GB/T 28181-2022 (UTF-8)。
 * 同时禁用外部实体解析以防 XXE 注入漏洞。
 */
public final class GbXmlUtils {

    private static final Pattern ENCODING_PATTERN =
            Pattern.compile("encoding\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);

    private GbXmlUtils() {
    }

    public static Document parse(byte[] rawContent, String fallbackCharset) {
        if (rawContent == null || rawContent.length == 0) {
            throw new BizException(400, "SIP XML 消息体为空");
        }
        Charset charset = detectCharset(rawContent, fallbackCharset);
        String xmlText = new String(rawContent, charset).trim();
        // 统一转为 UTF-8 流并修正声明中的编码，防止部分厂商声明 UTF-8 实际发 GBK 或反之导致解析异常
        String normalized = xmlText.replaceFirst("(?i)encoding\\s*=\\s*[\"'][^\"']+[\"']", "encoding=\"UTF-8\"");
        try {
            SAXReader reader = new SAXReader();
            reader.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            reader.setFeature("http://xml.org/sax/features/external-general-entities", false);
            reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            return reader.read(new ByteArrayInputStream(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new BizException(400, "解析国标 XML 失败: " + e.getMessage(), e);
        }
    }

    public static String getText(Element parent, String childName) {
        if (parent == null) {
            return null;
        }
        Element child = parent.element(childName);
        return child == null ? null : child.getTextTrim();
    }

    public static Integer getInt(Element parent, String childName, Integer defaultVal) {
        String text = getText(parent, childName);
        if (text == null || text.isBlank()) {
            return defaultVal;
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    private static Charset detectCharset(byte[] rawContent, String fallbackCharset) {
        int headerLen = Math.min(rawContent.length, 160);
        String header = new String(rawContent, 0, headerLen, StandardCharsets.ISO_8859_1);
        Matcher matcher = ENCODING_PATTERN.matcher(header);
        if (matcher.find()) {
            String declared = matcher.group(1).trim().toUpperCase(Locale.ROOT);
            if (declared.contains("GB")) {
                return Charset.forName("GBK");
            }
            if (declared.contains("UTF-8") || declared.contains("UTF8")) {
                return StandardCharsets.UTF_8;
            }
        }
        if (fallbackCharset != null && !fallbackCharset.isBlank()) {
            try {
                return Charset.forName(fallbackCharset);
            } catch (Exception ignored) {
                // fallback below
            }
        }
        return Charset.forName("GBK");
    }
}
