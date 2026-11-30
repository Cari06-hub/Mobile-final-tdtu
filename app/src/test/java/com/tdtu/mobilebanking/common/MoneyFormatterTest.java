package com.tdtu.mobilebanking.common;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MoneyFormatterTest {

    @Test
    public void format_formatsVndWithDotGrouping() {
        assertEquals("0 ₫", MoneyFormatter.format(0));
        assertEquals("1.234.567 ₫", MoneyFormatter.format(1_234_567L));
        assertEquals("10.000.000 ₫", MoneyFormatter.format(10_000_000L));
    }

    @Test
    public void formatPlain_omitsCurrencySymbol() {
        assertEquals("500.000", MoneyFormatter.formatPlain(500_000L));
    }

    @Test
    public void parse_handlesGroupedAndRawInputs() {
        assertEquals(1_000_000L, MoneyFormatter.parse("1.000.000"));
        assertEquals(1_000_000L, MoneyFormatter.parse("1000000"));
        assertEquals(1_000_000L, MoneyFormatter.parse("1,000,000 đ"));
        assertEquals(0L, MoneyFormatter.parse("0"));
    }

    @Test
    public void parse_returnsMinusOneOnInvalidOrOverflow() {
        assertEquals(-1L, MoneyFormatter.parse(null));
        assertEquals(-1L, MoneyFormatter.parse(""));
        assertEquals(-1L, MoneyFormatter.parse("abc"));
        assertEquals(-1L, MoneyFormatter.parse("1234567890123456")); // 16 digits
    }

    @Test
    public void formatRate_formatsVietnameseTwoDecimals() {
        assertEquals("4,50%", MoneyFormatter.formatRate(4.5));
        assertEquals("7,80%", MoneyFormatter.formatRate(7.8));
    }
}
