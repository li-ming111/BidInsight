package com.bidguard.ai;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

public class HmacSigner {

    private static final String ALGORITHM = "HmacSHA256";

    private final String secret;

    public HmacSigner(String secret) {
        this.secret = secret;
    }

    public String sign(byte[] body, long timestamp) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            mac.update(body);
            mac.update(String.valueOf(timestamp).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (Exception e) {
            throw new IllegalStateException("HMAC 计算失败", e);
        }
    }

    public boolean verify(String token, byte[] body, long timestamp, long now, long maxSkewSeconds) {
        if (token == null || Math.abs(now - timestamp) > maxSkewSeconds) {
            return false;
        }
        return MessageDigest.isEqual(
            sign(body, timestamp).getBytes(StandardCharsets.UTF_8),
            token.getBytes(StandardCharsets.UTF_8));
    }
}
