package com.tushen.avatr.autosign.hook;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.Cipher;

/** 仅用于 refreshToken -> loginToken 的续期请求签名（x-avatr-*）。 */
public final class AvatrSigner {
    public static final String PUBLIC_KEY =
            "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQCZrdn8zDrN2wk0ey3fOy9Arisr5RbqT6bAda3rwtf8dz1XdjGpCp6BXtJIhgKR1Xj7/0gQwB/nykcR5Dycn5C/agXgxJoiBbYlaiYF70H748nPMzPAPt9vKC4y7lB3oQgst/MOmzdhzWSmH5elU89vzdleULyTvsQAHaS8vG7KLQIDAQAB";

    private AvatrSigner() {}

    public static String uuidHex() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public static String rsaEncryptBase64(String plaintext, String publicKeyBase64) throws Exception {
        byte[] der = Base64.getDecoder().decode(publicKeyBase64);
        PublicKey pk = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        c.init(Cipher.ENCRYPT_MODE, pk);
        return Base64.getEncoder().encodeToString(c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)));
    }

    public static String sha256Hex(String data) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    /** JSON 字符串转义，不转义 '/'（与 Python json.dumps 一致）。 */
    public static String quote(String s) {
        StringBuilder sb = new StringBuilder();
        sb.append('"');
        if (s != null) {
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                switch (ch) {
                    case '"': sb.append("\\\""); break;
                    case '\\': sb.append("\\\\"); break;
                    case '\n': sb.append("\\n"); break;
                    case '\r': sb.append("\\r"); break;
                    case '\t': sb.append("\\t"); break;
                    case '\b': sb.append("\\b"); break;
                    case '\f': sb.append("\\f"); break;
                    default:
                        if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch));
                        else sb.append(ch);
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    /** 返回 {expire, secret, sign} */
    public static String[] signHeaders(String body, String contentType) throws Exception {
        long expire = System.currentTimeMillis() / 1000L;
        String salt = uuidHex();
        String secret = rsaEncryptBase64(salt, PUBLIC_KEY);
        String json = "{\"expire\":" + expire
                + ",\"params\":[],\"request\":{\"body\":" + quote(body == null ? "" : body)
                + ",\"content-type\":" + quote(contentType == null ? "" : contentType)
                + "},\"salt\":" + quote(salt) + "}";
        return new String[]{String.valueOf(expire), secret, sha256Hex(json)};
    }
}
