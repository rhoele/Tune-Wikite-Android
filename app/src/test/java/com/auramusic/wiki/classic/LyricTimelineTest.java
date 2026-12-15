package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 时间轴处理：只动行首时间标签，保留正文、换行与无时间轴文本。 */
public class LyricTimelineTest {

    @Test
    public void detectsTimeline() {
        assertTrue(LyricTimeline.hasTimeline("[00:12.34]hello"));
        assertTrue(LyricTimeline.hasTimeline("[1:02]hi\n[02:03.1]there"));
        assertFalse(LyricTimeline.hasTimeline("普通歌词\n第二行"));
        assertFalse(LyricTimeline.hasTimeline(""));
    }

    @Test
    public void stripsLeadingTagsAndKeepsText() {
        String src = "[00:12.34]第一句\n[00:15.00]第二句";
        assertEquals("第一句\n第二句", LyricTimeline.stripTimeline(src));
    }

    @Test
    public void stripsMultipleTagsOnSameLine() {
        String src = "[00:01.00][00:31.00]副歌";
        assertEquals("副歌", LyricTimeline.stripTimeline(src));
    }

    @Test
    public void keepsInlineBracketsThatAreNotLeadingTags() {
        String src = "[00:01.00]他说 [00:02] 是错的";
        assertEquals("他说 [00:02] 是错的", LyricTimeline.stripTimeline(src));
    }

    @Test
    public void dropsMetadataLinesOnlyWhenStripping() {
        String src = "[ti:标题]\n[ar:歌手]\n[00:01.00]正文";
        assertEquals("正文", LyricTimeline.stripTimeline(src));
        // 元数据行本身不应作为正文残留
        assertFalse(LyricTimeline.stripTimeline(src).contains("ti:"));
    }

    @Test
    public void textWithoutTimelineIsPreserved() {
        String src = "没有时间轴的歌词\n第二段 [chorus]";
        assertEquals(src, LyricTimeline.stripTimeline(src));
    }

    @Test
    public void emptyAndNullAreSafe() {
        assertEquals("", LyricTimeline.stripTimeline(null));
        assertEquals("", LyricTimeline.stripTimeline(""));
    }

    @Test
    public void translationStyleTimelineStripped() {
        String src = "[00:01.00]It's a long way\n[00:05.50]back home";
        assertEquals("It's a long way\nback home", LyricTimeline.stripTimeline(src));
    }
}
