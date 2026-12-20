package com.tushen.avatr.autosign.hook;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** 仅实现 refreshToken -> loginToken 续期接口。 */
public final class AvatrApi {
    private static final String BASE = "https://appserver-view.avatr.com";
    private static final String REFRESH_PATH = "/v6/base-view/auth/getNewToken";

    private AvatrApi() {}

    /** 返回原始 JSON 响应；失败抛异常。 */
    public static String refreshToken(String refreshToken, String deviceId, Map<String, String> headers) throws Exception {
        String body = "{\"refreshToken\":" + AvatrSigner.quote(refreshToken)
                + ",\"deviceId\":" + AvatrSigner.quote(deviceId) + "}";
        String[] sh = AvatrSigner.signHeaders(body, "application/json");

        HttpURLConnection conn = (HttpURLConnection) new URL(BASE + REFRESH_PATH).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("Accept-Encoding", "identity");
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
        }
        conn.setRequestProperty("x-avatr-expire", sh[0]);
        conn.setRequestProperty("x-avatr-secret", sh[1]);
        conn.setRequestProperty("x-avatr-sign", sh[2]);
        conn.setDoOutput(true);
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(data.length);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(data);
        }
        int code = conn.getResponseCode();
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String resp = readAll(is);
        conn.disconnect();
        return resp;
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream input = in; ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = input.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
