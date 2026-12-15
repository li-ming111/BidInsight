package com.bidguard.common;

import java.util.List;

public record PageResp<T>(long total, long page, long size, List<T> records) {
}
