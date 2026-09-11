package com.sxxm.stockknock.common.exception;

/**
 * Spring → FastAPI 내부 호출 실패.
 * 메시지에는 사용자에게 전달 가능한 내용만 담는다.
 */
public class FastApiClientException extends RuntimeException {

    public enum FailureKind {
        TIMEOUT,
        CONNECTION,
        HTTP_CLIENT,
        HTTP_SERVER,
        UNKNOWN
    }

    private final int statusCode;
    private final FailureKind failureKind;

    public FastApiClientException(String message, int statusCode) {
        this(message, statusCode, kindFromStatus(statusCode), null);
    }

    public FastApiClientException(String message, int statusCode, Throwable cause) {
        this(message, statusCode, kindFromStatus(statusCode), cause);
    }

    public FastApiClientException(String message, int statusCode, FailureKind failureKind) {
        this(message, statusCode, failureKind, null);
    }

    public FastApiClientException(String message, int statusCode, FailureKind failureKind, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
        this.failureKind = failureKind != null ? failureKind : kindFromStatus(statusCode);
    }

    public int getStatusCode() {
        return statusCode;
    }

    public FailureKind getFailureKind() {
        return failureKind;
    }

    /**
     * 잘못된 요청/rate limit은 GPT 폴백 없이 그대로 전달한다.
     */
    public boolean shouldFallbackToGpt() {
        return statusCode != 400 && statusCode != 422 && statusCode != 429;
    }

    public String describeForLog() {
        return "cause=" + failureKind + ", status=" + statusCode;
    }

    private static FailureKind kindFromStatus(int statusCode) {
        if (statusCode == 408 || statusCode == 504) {
            return FailureKind.TIMEOUT;
        }
        if (statusCode >= 400 && statusCode < 500) {
            return FailureKind.HTTP_CLIENT;
        }
        if (statusCode >= 500) {
            return FailureKind.HTTP_SERVER;
        }
        return FailureKind.UNKNOWN;
    }
}
