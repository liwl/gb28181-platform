package com.gb28181.sdk.util;

import com.gb28181.common.enums.AuthAlgorithm;
import com.gb28181.common.exception.BizException;
import com.gb28181.common.security.DigestAuthHelper;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 轻量级纯 Java HTTP Digest/Basic 认证客户端（基于 JDK 17 HttpClient），
 * 统一服务海康 ISAPI、大华 HTTP CGI 以及后续宇视/天地伟业/ONVIF 驱动。
 */
public final class DigestHttpClientHelper {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    private static final Pattern PARAM_PATTERN =
            Pattern.compile("([a-zA-Z0-9_-]+)\\s*=\\s*(?:\"([^\"]*)\"|([^,\\s]*))");

    private DigestHttpClientHelper() {
    }

    public static boolean isTcpPortReachable(String host, int port, int timeoutMs) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static String urlEncodeCredential(String value) {
        if (value == null) {
            return "";
        }
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public static HttpResponse<byte[]> sendWithAuth(String method,
                                                    String url,
                                                    String username,
                                                    String password,
                                                    String contentType,
                                                    byte[] body) {
        try {
            HttpRequest firstReq = buildRequest(method, url, contentType, body, null);
            HttpResponse<byte[]> firstResp = CLIENT.send(firstReq, HttpResponse.BodyHandlers.ofByteArray());
            if (firstResp.statusCode() != 401 || username == null || username.isBlank()) {
                return firstResp;
            }
            String wwwAuth = firstResp.headers().firstValue("WWW-Authenticate").orElse("");
            String authHeader;
            if (wwwAuth.toLowerCase().startsWith("digest")) {
                authHeader = buildDigestHeader(method, url, username, password != null ? password : "", wwwAuth);
            } else {
                String raw = username + ":" + (password != null ? password : "");
                authHeader = "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
            }
            HttpRequest authedReq = buildRequest(method, url, contentType, body, authHeader);
            return CLIENT.send(authedReq, HttpResponse.BodyHandlers.ofByteArray());
        } catch (Exception e) {
            throw new BizException(502, "调用设备 HTTP 接口失败: " + e.getMessage(), e);
        }
    }

    private static HttpRequest buildRequest(String method,
                                            String url,
                                            String contentType,
                                            byte[] body,
                                            String authorization) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(6));
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        if (contentType != null && !contentType.isBlank()) {
            builder.header("Content-Type", contentType);
        }
        HttpRequest.BodyPublisher publisher = (body != null && body.length > 0)
                ? HttpRequest.BodyPublishers.ofByteArray(body)
                : HttpRequest.BodyPublishers.noBody();
        return builder.method(method.toUpperCase(), publisher).build();
    }

    private static String buildDigestHeader(String method, String fullUrl, String username, String password, String wwwAuth) {
        Map<String, String> params = new HashMap<>();
        Matcher matcher = PARAM_PATTERN.matcher(wwwAuth.substring(6));
        while (matcher.find()) {
            String key = matcher.group(1).toLowerCase();
            String val = matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
            params.put(key, val);
        }
        URI uri = URI.create(fullUrl);
        String reqUri = uri.getRawPath() + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "");
        String realm = params.getOrDefault("realm", "");
        String nonce = params.getOrDefault("nonce", "");
        String qopRaw = params.getOrDefault("qop", "");
        String qop = qopRaw.contains("auth") ? "auth" : null;
        String nc = qop != null ? "00000001" : null;
        String cnonce = qop != null ? DigestAuthHelper.generateNonce().substring(0, 16) : null;
        AuthAlgorithm algo = "SM3".equalsIgnoreCase(params.get("algorithm")) ? AuthAlgorithm.SM3 : AuthAlgorithm.MD5;

        String response = DigestAuthHelper.computeResponse(
                username, realm, password, method.toUpperCase(), reqUri, nonce, nc, cnonce, qop, algo);

        StringBuilder sb = new StringBuilder("Digest ");
        sb.append("username=\"").append(username).append("\", ");
        sb.append("realm=\"").append(realm).append("\", ");
        sb.append("nonce=\"").append(nonce).append("\", ");
        sb.append("uri=\"").append(reqUri).append("\", ");
        sb.append("algorithm=").append(algo.name()).append(", ");
        if (qop != null) {
            sb.append("qop=").append(qop).append(", ");
            sb.append("nc=").append(nc).append(", ");
            sb.append("cnonce=\"").append(cnonce).append("\", ");
        }
        sb.append("response=\"").append(response).append("\"");
        return sb.toString();
    }
}
