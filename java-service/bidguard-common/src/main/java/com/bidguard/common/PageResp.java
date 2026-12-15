package com.bidguard.common;

import lombok.Data;

import java.util.List;

@Data
public class PageResp<T> {

    private List<T> records;
    private long total;
    private long page;
    private long size;

    public static <T> PageResp<T> of(List<T> records, long total, long page, long size) {
        PageResp<T> r = new PageResp<>();
        r.records = records;
        r.total = total;
        r.page = page;
        r.size = size;
        return r;
    }
}
