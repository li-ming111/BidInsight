package com.bidguard.common;

public class BizException extends RuntimeException {
    private final int httpStatus;
    private final int code;

    public BizException(int httpStatus, int code, String message) {
        super(message);
        this.httpStatus = httpStatus;
        this.code = code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public int getCode() {
        return code;
    }

    public static BizException badRequest(String msg) {
        return new BizException(400, 400, msg);
    }

    public static BizException unauthorized(String msg) {
        return new BizException(401, 401, msg);
    }

    public static BizException forbidden(String msg) {
        return new BizException(403, 403, msg);
    }

    public static BizException notFound(String msg) {
        return new BizException(404, 404, msg);
    }

    public static BizException conflict(String msg) {
        return new BizException(409, 409, msg);
    }

    public static BizException tooManyRequests(String msg) {
        return new BizException(429, 429, msg);
    }

    public static BizException internal(String msg) {
        return new BizException(500, 500, msg);
    }
}
