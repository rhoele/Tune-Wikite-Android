package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** DateInputParser 纯数字日期解析、闰年校验与实时格式化单测。 */
public class DateInputParserTest {

    @Test
    public void formatsDigitsWithoutManualHyphen() {
        assertEquals("", DateInputParser.normalizeInput(""));
        assertEquals("2026", DateInputParser.normalizeInput("2026"));
        assertEquals("2026-12", DateInputParser.normalizeInput("202612"));
        assertEquals("2026-12-13", DateInputParser.normalizeInput("20261213"));
        assertEquals("2026-12-13", DateInputParser.normalizeInput("20261213999"));
        assertEquals("2026-05-09", DateInputParser.normalizeInput("2026/5/9"));
        assertEquals("2026-05-09", DateInputParser.normalizeInput("2026.5.9"));
        assertEquals("20260509", DateInputParser.digitsOnly("2026/5/9"));
        assertEquals("20261213", DateInputParser.digitsOnly("2026-12-13"));
        assertEquals("20261213", DateInputParser.digitsOnly("20261213999"));
    }

    @Test
    public void parsesDigitsAndValidatesLeapYear() {
        DateInputParser.ParsedDate p = DateInputParser.parse("20261213");
        assertNotNull(p);
        assertEquals(2026, p.year);
        assertEquals(12, p.month);
        assertEquals(13, p.day);
        assertEquals("2026-12-13", p.formatted());

        // 2024 是闰年，2 月 29 日合法
        DateInputParser.ParsedDate leap = DateInputParser.parse("20240229");
        assertNotNull(leap);
        assertEquals("2024-02-29", leap.formatted());

        // 2026 是平年，2 月 29 日非法
        assertNull(DateInputParser.parse("20260229"));
        assertNull(DateInputParser.parse("20260431"));
        assertNull(DateInputParser.parse("18991231"));
    }

    @Test
    public void doesNotFlagIncompleteValidPrefixAsError() {
        assertFalse(DateInputParser.isDefinitelyInvalid(""));
        assertFalse(DateInputParser.isDefinitelyInvalid("2026"));
        assertFalse(DateInputParser.isDefinitelyInvalid("2026-12"));
        assertFalse(DateInputParser.isDefinitelyInvalid("2026-12-1"));
        assertFalse(DateInputParser.isDefinitelyInvalid("2026-12-13"));

        assertTrue(DateInputParser.isDefinitelyInvalid("2026-13"));
        assertTrue(DateInputParser.isDefinitelyInvalid("2026-02-29"));
        assertTrue(DateInputParser.isDefinitelyInvalid("1800-01-01"));
    }
}
