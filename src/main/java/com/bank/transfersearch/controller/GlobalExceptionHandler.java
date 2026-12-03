package com.bank.transfersearch.controller;

import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import com.bank.transfersearch.dto.ApiErrorDTO;
import com.bank.transfersearch.exception.ContactNotFoundException;
import com.bank.transfersearch.exception.InvalidContactException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.stream.Collectors;

/**
 * 最小错误响应约定：所有失败都以 {"code","message"} 返回，不出现 500 白页。
 * 仅在本次新增的 404/400/503 语义上收敛，不做完整全局异常治理（属 P0 另一任务）。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ContactNotFoundException.class)
    public ResponseEntity<ApiErrorDTO> handleNotFound(ContactNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, "CONTACT_NOT_FOUND", ex.getMessage());
    }

    @ExceptionHandler(InvalidContactException.class)
    public ResponseEntity<ApiErrorDTO> handleInvalid(InvalidContactException ex) {
        return build(HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorDTO> handleBeanValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return build(HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT",
                message.isEmpty() ? "Invalid request body" : message);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiErrorDTO> handleMalformedRequest(Exception ex) {
        return build(HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", "Malformed request: " + ex.getMessage());
    }

    @ExceptionHandler({ElasticsearchException.class, DataAccessResourceFailureException.class})
    public ResponseEntity<ApiErrorDTO> handleSearchUnavailable(Exception ex) {
        log.error("Search backend unavailable", ex);
        return build(HttpStatus.SERVICE_UNAVAILABLE, "SEARCH_UNAVAILABLE",
                "Search service is temporarily unavailable, please retry later");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorDTO> handleUnexpected(Exception ex) {
        // 框架自身的 4xx（404 静态资源、405 方法不支持、415 媒体类型）保持原状态码，
        // 其余异常统一收敛成结构化 500，避免覆盖成错误状态。
        if (ex instanceof ErrorResponse errorResponse) {
            HttpStatus status = HttpStatus.resolve(errorResponse.getStatusCode().value());
            if (status != null && status.is4xxClientError()) {
                return build(status, "INVALID_ARGUMENT", ex.getMessage());
            }
        }
        log.error("Unexpected error", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Unexpected server error");
    }

    private ResponseEntity<ApiErrorDTO> build(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ApiErrorDTO(code, message));
    }
}
