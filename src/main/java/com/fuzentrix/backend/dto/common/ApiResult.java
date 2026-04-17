package com.fuzentrix.backend.dto.common;

import lombok.*;

@Getter
@Setter
@Builder(toBuilder = true)   // MUST be toBuilder = true — controllers call .toBuilder() to attach requestToken
public class ApiResult<T> {
    private boolean success;
    private int statusCode;
    private String message;
    private T data;
    private String requestToken;

    public static <T> ApiResult<T> ok(T data) {
        return ApiResult.<T>builder()
                .success(true).statusCode(200).message("OK").data(data).build();
    }

    public static <T> ApiResult<T> created(T data) {
        return ApiResult.<T>builder()
                .success(true).statusCode(201).message("Created").data(data).build();
    }

    public static <T> ApiResult<T> error(int statusCode, String message) {
        return ApiResult.<T>builder()
                .success(false).statusCode(statusCode).message(message).data(null).build();
    }
}
