package org.example.onlinechat.common.exception;

import lombok.Getter;

@Getter
public class ExternalServiceException extends RuntimeException {

    private final ErrorCode errorCode;

    public ExternalServiceException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }
}
