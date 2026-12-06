package com.uie.manager.web;

import java.util.List;
import java.util.Map;

/** 统一错误响应。 */
public class ApiException extends RuntimeException {

    private final int status;
    private final String code;

    public ApiException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int getStatus() { return status; }
    public String getCode() { return code; }

    public static ApiException notFound(String what) {
        return new ApiException(404, "not_found", what + " 不存在");
    }

    public static ApiException badRequest(String msg) {
        return new ApiException(400, "bad_request", msg);
    }

    public static Map<String, Object> body(String code, String message) {
        return Map.of("error", code, "message", message == null ? "" : message);
    }

    public static List<Map<String, Object>> emptyList() {
        return List.of();
    }
}
