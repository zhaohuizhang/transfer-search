package com.bank.transfersearch.exception;

/** 联系人不存在，或存在但不属于请求方 —— 两者统一按不存在处理，避免跨租户探测。 */
public class ContactNotFoundException extends RuntimeException {

    public ContactNotFoundException(Long contactId) {
        super("Contact " + contactId + " not found");
    }
}
