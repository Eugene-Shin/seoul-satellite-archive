package com.all4land.seoulsatellitearchive.archive;

// 실패 사유로 그대로 남길 메시지. retryable: 출처의 일시적인 오류(502·503·504)라 잠시 뒤 다시 받으면 될 수 있다
class ArchiveDownloadException extends RuntimeException {

    private final boolean retryable;

    ArchiveDownloadException(String message) {
        this(message, false);
    }

    ArchiveDownloadException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    boolean isRetryable() {
        return retryable;
    }
}
