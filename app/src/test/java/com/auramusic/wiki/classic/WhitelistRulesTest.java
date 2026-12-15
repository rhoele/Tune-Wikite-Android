package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 白名单门槛换算：累计与连续月份分开、不推断资格。 */
public class WhitelistRulesTest {

    @Test
    public void officialThresholds() {
        assertEquals(1000, WhitelistRules.LYRIC_TOTAL);
        assertEquals(300, WhitelistRules.LYRIC_MONTHLY);
        assertEquals(300, WhitelistRules.TRANSLATION_TOTAL);
        assertEquals(100, WhitelistRules.TRANSLATION_MONTHLY);
    }

    @Test
    public void remainingNeverNegative() {
        assertEquals(1000, WhitelistRules.remaining(0, WhitelistRules.LYRIC_TOTAL));
        assertEquals(0, WhitelistRules.remaining(1000, WhitelistRules.LYRIC_TOTAL));
        assertEquals(0, WhitelistRules.remaining(1500, WhitelistRules.LYRIC_TOTAL));
        assertEquals(1000, WhitelistRules.remaining(-5, WhitelistRules.LYRIC_TOTAL));
    }

    @Test
    public void reachedUsesInclusiveThreshold() {
        assertFalse(WhitelistRules.reached(299, WhitelistRules.TRANSLATION_TOTAL));
        assertTrue(WhitelistRules.reached(300, WhitelistRules.TRANSLATION_TOTAL));
    }

    @Test
    public void percentClampsToHundred() {
        assertEquals(50, WhitelistRules.percent(150, 300));
        assertEquals(100, WhitelistRules.percent(999, 300));
        assertEquals(0, WhitelistRules.percent(10, 0));
    }

    @Test
    public void recentMonthsAreOldestFirstAndContainCurrent() {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.set(2026, java.util.Calendar.NOVEMBER, 2, 12, 0, 0);
        calendar.set(java.util.Calendar.MILLISECOND, 0);
        String[] months = WhitelistRules.recentMonths(3, calendar.getTimeInMillis());
        assertEquals(3, months.length);
        assertEquals("2026-09", months[0]);
        assertEquals("2026-10", months[1]);
        assertEquals("2026-11", months[2]);
    }

    @Test
    public void monthKeyUsesLocalCalendar() {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.set(2026, java.util.Calendar.JANUARY, 31, 23, 59, 0);
        calendar.set(java.util.Calendar.MILLISECOND, 0);
        assertEquals("2026-01", WhitelistRules.monthKey(calendar.getTimeInMillis()));
    }

    @Test
    public void consecutiveRequiresEveryMonth() {
        assertTrue(WhitelistRules.allReached(new int[]{300, 310, 305}, 300));
        assertFalse(WhitelistRules.allReached(new int[]{300, 299, 305}, 300));
        assertFalse(WhitelistRules.allReached(new int[]{}, 300));
        assertFalse(WhitelistRules.allReached(null, 300));
    }
}
