package com.bank.transfersearch.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/** 统一错误响应：{"code":"CONTACT_NOT_FOUND","message":"..."}。 */
@Data
@AllArgsConstructor
public class ApiErrorDTO {

    private String code;

    private String message;
}
