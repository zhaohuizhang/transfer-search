package com.bank.transfersearch.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MaskUtilTest {

    @Test
    void masksAccountKeepingLastFourDigits() {
        assertEquals("****2222", MaskUtil.maskAccountNo("6222021001112222"));
        assertEquals("****2222", MaskUtil.maskAccountNo(" 6222021001112222 "));
    }

    @Test
    void returnsNullForBlankInput() {
        assertNull(MaskUtil.maskAccountNo(null));
        assertNull(MaskUtil.maskAccountNo(""));
        assertNull(MaskUtil.maskAccountNo("   "));
    }

    @Test
    void masksShortAccountCompletely() {
        assertEquals("****", MaskUtil.maskAccountNo("6222"));
        assertEquals("****", MaskUtil.maskAccountNo("123"));
    }
}
