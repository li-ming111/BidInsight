package com.bidguard.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ResultTest {

    @Test
    void ok_wraps_data() {
        Result<String> r = Result.ok("hi");
        assertEquals(200, r.getCode());
        assertEquals("hi", r.getData());
    }

    @Test
    void fail_carries_code() {
        Result<Void> r = Result.fail(401, "未登录");
        assertEquals(401, r.getCode());
        assertNull(r.getData());
    }
}
