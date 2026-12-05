package com.example.template.common.http;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Test-only API envelope used by the HTTP client tests. Lives in the common
 * module so the utility tests don't depend on the application module.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TestApiResponse<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    private int code;
    private String message;
    private T data;
    private long timestamp;

    public static <T> TestApiResponse<T> ok(T data) {
        return TestApiResponse.<T>builder()
                .code(0)
                .message("success")
                .data(data)
                .timestamp(System.currentTimeMillis())
                .build();
    }
}