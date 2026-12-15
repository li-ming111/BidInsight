package com.bidguard.ai;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HmacSignerTest {

    private final HmacSigner signer = new HmacSigner("bidguard-internal-secret");

    @Test
    void sign_matches_python_reference() {
        byte[] body = "{\"taskId\":1}".getBytes(StandardCharsets.UTF_8);
        assertEquals("ef59f964497869ecd64e1b041dcdc744766aef0d5cd2b8a7f849b59ab68f4d58",
            signer.sign(body, 1700000000L));
    }

    @Test
    void verify_accepts_fresh_token() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        String token = signer.sign(body, 1700000000L);
        assertTrue(signer.verify(token, body, 1700000000L, 1700000100L, 300));
    }

    @Test
    void verify_rejects_expired_timestamp() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        String token = signer.sign(body, 1700000000L);
        assertFalse(signer.verify(token, body, 1700000000L, 1700000401L, 300));
    }

    @Test
    void verify_rejects_tampered_body() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        String token = signer.sign(body, 1700000000L);
        assertFalse(signer.verify(token, "{\"x\":1}".getBytes(StandardCharsets.UTF_8), 1700000000L, 1700000000L, 300));
    }
}
