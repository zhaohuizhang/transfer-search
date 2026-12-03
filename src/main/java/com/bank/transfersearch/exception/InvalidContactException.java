package com.bank.transfersearch.exception;

/** 请求字段非法（缺失、格式错误、路径与 body 不一致等）。 */
public class InvalidContactException extends RuntimeException {

    public InvalidContactException(String message) {
        super(message);
    }
}
