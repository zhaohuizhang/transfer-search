package com.bank.transfersearch.util;

/**
 * 敏感信息脱敏工具。银行卡号只允许以掩码形式出现在接口响应中。
 */
public final class MaskUtil {

    private MaskUtil() {
    }

    /**
     * 卡号脱敏，保留后四位：{@code 6222021001112222 -> ****2222}。
     *
     * @return 空值或空串返回 {@code null}；长度不足 4 位时返回 {@code ****}
     */
    public static String maskAccountNo(String accountNo) {
        if (accountNo == null) {
            return null;
        }
        String trimmed = accountNo.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() <= 4) {
            return "****";
        }
        return "****" + trimmed.substring(trimmed.length() - 4);
    }
}
