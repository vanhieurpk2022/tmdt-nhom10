package com.nhom10.tmdt.security;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;

/** Lỗi riêng để giao diện phân biệt xưởng bị khóa với việc thiếu quyền thông thường. */
public class FactoryAccountBlockedException extends ResponseStatusException {
    public FactoryAccountBlockedException(String message) {
        super(HttpStatus.FORBIDDEN, message);
    }

    public Map<String, Object> body() {
        return Map.of("status", 403, "error", "FACTORY_ACCESS_BLOCKED", "message", getReason());
    }
}
