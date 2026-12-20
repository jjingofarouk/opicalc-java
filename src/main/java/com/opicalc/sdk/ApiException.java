package com.opicalc.sdk;

public final class ApiException extends RuntimeException {
    private final int status;
    private final String apiCode;
    private final String requestId;
    private final String retryAfter;

    ApiException(int status, String message, String apiCode, String requestId, String retryAfter) {
        super(message);
        this.status = status;
        this.apiCode = apiCode;
        this.requestId = requestId;
        this.retryAfter = retryAfter;
    }

    public int getStatus() { return status; }
    public String getApiCode() { return apiCode; }
    public String getRequestId() { return requestId; }
    public String getRetryAfter() { return retryAfter; }
}
