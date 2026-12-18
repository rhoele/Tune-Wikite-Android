package com.auramusic.wiki.classic;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 网易云评论区云端表情字典、NOS 图链签名、经典小黄脸映射、内联分词、原子退格与
 * {@code richContent} {@code <c0m_cvt>} 编码单测。
 */
public class CommentEmojiRegistryTest {

    private static final String SAMPLE_RESPONSE = "{"
            + "\"code\":200,"
            + "\"data\":{\"emojis\":["
            + "{\"emojiId\":109951173254278883,\"emojiName\":\"认可\",\"name\":\"认可\",\"picId\":109951173254278883,\"format\":\"jpg\",\"width\":700,\"height\":700,\"vip\":-1},"
            + "{\"emojiId\":109951173244080531,\"emojiName\":\"装可爱\",\"name\":\"装可爱\",\"picId\":109951173244080531,\"format\":\"jpg\",\"width\":700,\"height\":700,\"vip\":-1},"
            + "{\"emojiId\":109951171993670409,\"emojiName\":\"伤心\",\"name\":\"伤心\",\"picId\":109951171993670409,\"format\":\"jpg\",\"width\":700,\"height\":700,\"vip\":-1},"
            + "{\"emojiId\":109951171259975480,\"emojiName\":\"伤心\",\"name\":\"伤心\",\"picId\":109951171259975480,\"format\":\"jpg\",\"width\":479,\"height\":150,\"vip\":-1},"
            + "{\"emojiId\":109951173244000001,\"emojiName\":\"仅副名\",\"name\":\"\",\"picId\":0,\"width\":0,\"height\":0,\"vip\":-1},"
            + "{\"emojiId\":109951171998346111,\"emojiName\":\"微笑\",\"name\":\"微笑\",\"picId\":109951171998346111,\"format\":\"jpg\",\"width\":700,\"height\":700,\"vip\":-1},"
            + "{\"emojiId\":109951168144639261,\"emojiName\":\"越来越好\",\"name\":\"越来越好\",\"picId\":109951168144639261,\"format\":\"jpg\",\"width\":717,\"height\":150,\"vip\":100}"
            + "]}}";

    @Test
    public void formatEmojiTagMatchesOfficialNetEasePayloadByteForByte() throws Exception {
        Map<String, CommentEmojiRegistry.EmojiEntry> catalog =
                CommentEmojiRegistry.parseEmojiList(new JSONObject(SAMPLE_RESPONSE));
        assertEquals(6, catalog.size());

        CommentEmojiRegistry.EmojiEntry approve = catalog.get("认可");
        assertNotNull(approve);
        assertEquals(109951173254278883L, approve.picId);
        assertEquals(700, approve.width);
        assertEquals(700, approve.height);

        // 与官方客户端 9.6.36 实测捕获的 commentContentTV 原文逐字节一致
        String expectedTag = "<c0m_cvt j=\"%7B%22text%22%3A%22%5B%E8%AE%A4%E5%8F%AF%5D%22%2C%22type%22%3A%22emoji%22%2C%22width%22%3A700%2C%22height%22%3A700%2C%22pid%22%3A109951173254278883%7D\"/>";
        assertEquals(expectedTag, CommentEmojiRegistry.formatEmojiTag(approve));
        assertEquals("好听" + expectedTag,
                CommentEmojiRegistry.buildRichContent("好听[认可]", catalog));
    }

    @Test
    public void parseEmojiListKeepsFirstEntryForDuplicateNamesAndHandlesFallbacks() throws Exception {
        Map<String, CommentEmojiRegistry.EmojiEntry> catalog =
                CommentEmojiRegistry.parseEmojiList(new JSONObject(SAMPLE_RESPONSE));

        // 同名表情保留服务端顺序首项（新版主包）
        CommentEmojiRegistry.EmojiEntry sad = catalog.get("伤心");
        assertNotNull(sad);
        assertEquals(109951171993670409L, sad.picId);
        assertEquals(700, sad.width);

        // name 为空回退 emojiName，picId<=0 回退 emojiId，宽高<=0 回退 700
        CommentEmojiRegistry.EmojiEntry fallback = catalog.get("仅副名");
        assertNotNull(fallback);
        assertEquals(109951173244000001L, fallback.picId);
        assertEquals(700, fallback.width);
        assertEquals(700, fallback.height);
    }

    @Test
    public void buildRichContentPreservesClassicEmojisAndReturnsNullWhenNothingMatches() throws Exception {
        Map<String, CommentEmojiRegistry.EmojiEntry> catalog =
                CommentEmojiRegistry.parseEmojiList(new JSONObject(SAMPLE_RESPONSE));

        // 混合场景：老版小黄脸 [大笑] 与普通括号 [Remix] 保持原样，仅云端表情被替换
        String mixed = CommentEmojiRegistry.buildRichContent("[大笑] 好听 [Remix][认可][装可爱]", catalog);
        assertNotNull(mixed);
        assertTrue(mixed.startsWith("[大笑] 好听 [Remix]<c0m_cvt j=\""));
        assertTrue(mixed.contains("109951173254278883"));
        assertTrue(mixed.contains("109951173244080531"));

        // 无匹配或无括号时返回 null，避免改动纯文本与老版小黄脸发评通道
        assertNull(CommentEmojiRegistry.buildRichContent("好听[大笑][爱心]", catalog));
        assertNull(CommentEmojiRegistry.buildRichContent("纯文本评论", catalog));
        assertFalse(CommentEmojiRegistry.containsBracketCandidate("纯文本评论"));
        assertFalse(CommentEmojiRegistry.containsBracketCandidate("空括号[]"));
        assertTrue(CommentEmojiRegistry.containsBracketCandidate("好听[认可]"));
    }

    @Test
    public void compactDiskCacheRoundTripsV2AndReadsLegacyV1() throws Exception {
        Map<String, CommentEmojiRegistry.EmojiEntry> catalog =
                CommentEmojiRegistry.parseEmojiList(new JSONObject(SAMPLE_RESPONSE));
        String serialized = CommentEmojiRegistry.serializeCatalog(catalog);
        Map<String, CommentEmojiRegistry.EmojiEntry> restored =
                CommentEmojiRegistry.deserializeCatalog(serialized);

        assertEquals(catalog.size(), restored.size());
        CommentEmojiRegistry.EmojiEntry approve = restored.get("认可");
        assertNotNull(approve);
        assertEquals(109951173254278883L, approve.picId);
        assertFalse(approve.isVip());

        CommentEmojiRegistry.EmojiEntry vipSticker = restored.get("越来越好");
        assertNotNull(vipSticker);
        assertTrue(vipSticker.isVip());
        assertTrue(vipSticker.imageUrl.contains("?param="));

        // 兼容 v1 缓存（无 f / v 字段）
        String legacyV1 = "[{\"n\":\"认可\",\"p\":109951173254278883,\"w\":700,\"h\":700}]";
        Map<String, CommentEmojiRegistry.EmojiEntry> restoredV1 =
                CommentEmojiRegistry.deserializeCatalog(legacyV1);
        assertEquals(1, restoredV1.size());
        assertNotNull(restoredV1.get("认可"));
        assertEquals("jpg", restoredV1.get("认可").format);
    }

    @Test
    public void nosPicUrlEncryptionAndClassicCatalogMatchOfficialEndpoints() {
        // 已在真实 CDN 实测返回 HTTP 200 的猫猫 [认可] 签名
        assertEquals("m63famMkRf2mfuc4pdyqkA==",
                CommentEmojiRegistry.encryptPicId(109951173254278883L));
        assertEquals("https://p1.music.126.net/m63famMkRf2mfuc4pdyqkA==/109951173254278883.jpg",
                CommentEmojiRegistry.cloudPicUrl(109951173254278883L, 700, 700, "jpg"));

        // 宽幅贴纸自动附带等比缩放参数避免被压成正方形
        String wideUrl = CommentEmojiRegistry.cloudPicUrl(109951168144639261L, 717, 150, "jpg");
        assertTrue(wideUrl.startsWith("https://p1.music.126.net/"));
        assertTrue(wideUrl.endsWith("?param=480y128"));

        // 60 枚经典内置表情严格使用官方原图链接，不以系统 Emoji 替代避免与官方评论区外观不一致
        assertEquals(60, CommentEmojiRegistry.classicEmojis().size());
        for (CommentEmojiRegistry.EmojiEntry entry : CommentEmojiRegistry.classicEmojis()) {
            assertTrue("classic flag missing for " + entry.name, entry.isClassic());
            assertFalse("classic must not use system emoji glyph for " + entry.name, entry.isVectorGlyph());
            assertTrue("classic url missing for " + entry.name,
                    entry.imageUrl.startsWith("https://s1.music.126.net/style/web2/emt/emoji_"));
        }
        CommentEmojiRegistry.EmojiEntry laugh = CommentEmojiRegistry.classicEmojiMap().get("大笑");
        assertNotNull(laugh);
        assertFalse(laugh.cloud);
        assertEquals("", laugh.glyph);
        assertEquals("https://s1.music.126.net/style/web2/emt/emoji_86.png", laugh.imageUrl);
    }

    @Test
    public void pickerGroupsSplitYellowCloudClassicAndVipCleanly() throws Exception {
        Map<String, CommentEmojiRegistry.EmojiEntry> catalog =
                CommentEmojiRegistry.parseEmojiList(new JSONObject(SAMPLE_RESPONSE));
        List<CommentEmojiRegistry.EmojiGroup> groups = CommentEmojiRegistry.buildPickerGroups(catalog);
        assertEquals(4, groups.size());
        assertEquals("cloud_yellow", groups.get(0).id);
        assertEquals("小黄脸", groups.get(0).title);
        assertEquals(4, groups.get(0).items.size());
        assertEquals("cloud_pack", groups.get(1).id);
        assertEquals("云朵", groups.get(1).title);
        assertEquals(1, groups.get(1).items.size());
        assertEquals("classic", groups.get(2).id);
        assertEquals("经典", groups.get(2).title);
        assertEquals(60, groups.get(2).items.size());
        assertEquals("cloud_vip", groups.get(3).id);
        assertTrue(groups.get(3).vipHint);
        assertEquals(1, groups.get(3).items.size());

        // 离线空云端字典时仍保留经典分组
        List<CommentEmojiRegistry.EmojiGroup> offlineGroups =
                CommentEmojiRegistry.buildPickerGroups(null);
        assertEquals(1, offlineGroups.size());
        assertEquals("classic", offlineGroups.get(0).id);
    }

    @Test
    public void inlineTokenizerStrictlyMatchesOfficialCommentRenderingRules() throws Exception {
        Map<String, CommentEmojiRegistry.EmojiEntry> catalog =
                CommentEmojiRegistry.parseEmojiList(new JSONObject(SAMPLE_RESPONSE));
        String rich = "好听" + CommentEmojiRegistry.formatEmojiTag(catalog.get("认可"))
                + "[大笑][Remix]";
        List<CommentEmojiRegistry.TextSegment> segs =
                CommentEmojiRegistry.parseInlineSegments(rich, "好听[认可][大笑][Remix]", catalog);
        assertEquals(4, segs.size());
        assertFalse(segs.get(0).isEmoji);
        assertEquals("好听", segs.get(0).text);
        assertTrue(segs.get(1).isEmoji);
        assertFalse(segs.get(1).isClassic);
        assertEquals("[认可]", segs.get(1).text);
        assertTrue(segs.get(1).imageUrl.contains("109951173254278883"));
        assertTrue(segs.get(2).isEmoji);
        assertTrue(segs.get(2).isClassic);
        assertEquals("[大笑]", segs.get(2).text);
        assertEquals("https://s1.music.126.net/style/web2/emt/emoji_86.png", segs.get(2).imageUrl);
        assertFalse(segs.get(3).isEmoji);
        assertEquals("[Remix]", segs.get(3).text);

        // 严格对齐官方行为：无 <c0m_cvt> 的纯文本 [认可] 绝不渲染成云端表情，仅渲染经典 [大笑]
        List<CommentEmojiRegistry.TextSegment> plainCloudOnly =
                CommentEmojiRegistry.parseInlineSegments("", "好听[认可]", catalog);
        assertEquals(1, plainCloudOnly.size());
        assertFalse(plainCloudOnly.get(0).isEmoji);
        assertEquals("好听[认可]", plainCloudOnly.get(0).text);

        List<CommentEmojiRegistry.TextSegment> plainMixed =
                CommentEmojiRegistry.parseInlineSegments("好听[认可][大笑]", "好听[认可][大笑]", catalog);
        assertEquals(2, plainMixed.size());
        assertFalse(plainMixed.get(0).isEmoji);
        assertEquals("好听[认可]", plainMixed.get(0).text);
        assertTrue(plainMixed.get(1).isEmoji);
        assertTrue(plainMixed.get(1).isClassic);
        assertEquals("[大笑]", plainMixed.get(1).text);

        // 输入框内联匹配同时覆盖云端与经典短码（发评时会把云端短码编码为 <c0m_cvt>）
        List<CommentEmojiRegistry.TokenMatch> matches =
                CommentEmojiRegistry.findTokenMatches("已上传✓[认可][大笑][Remix][认可]", catalog);
        assertEquals(3, matches.size());
        assertEquals("认可", matches.get(0).entry.name);
        assertFalse(matches.get(0).entry.isClassic());
        assertEquals("大笑", matches.get(1).entry.name);
        assertTrue(matches.get(1).entry.isClassic());
        assertEquals("认可", matches.get(2).entry.name);

        List<CommentEmojiRegistry.EmojiEntry> uniqueCloud =
                CommentEmojiRegistry.extractUniqueCloudEmojis("已上传✓[认可][大笑][认可]", catalog);
        assertEquals(1, uniqueCloud.size());
        assertEquals("认可", uniqueCloud.get(0).name);
        assertTrue(CommentEmojiRegistry.extractUniqueCloudEmojis("已上传✓[大笑]", catalog).isEmpty());
    }

    @Test
    public void cursorInsertAtomicBackspaceAndImeEditGuardHandleEmojiTokens() throws Exception {
        Map<String, CommentEmojiRegistry.EmojiEntry> catalog =
                CommentEmojiRegistry.parseEmojiList(new JSONObject(SAMPLE_RESPONSE));
        CommentEmojiRegistry.EditResult ins =
                CommentEmojiRegistry.insertEmojiToken("好听", 2, 2, "认可");
        assertEquals("好听[认可]", ins.text);
        assertEquals(6, ins.cursor);

        // 面板退格键：光标紧跟 [认可] 时整枚删除
        CommentEmojiRegistry.EditResult del1 =
                CommentEmojiRegistry.deleteLastTokenOrChar(ins.text, ins.cursor, catalog);
        assertEquals("好听", del1.text);
        assertEquals(2, del1.cursor);

        // 带字典校验时，普通 [Remix] 仅删 1 字符不误整段删除
        CommentEmojiRegistry.EditResult remixDel =
                CommentEmojiRegistry.deleteLastTokenOrChar("好听[Remix]", 9, catalog);
        assertEquals("好听[Remix", remixDel.text);
        assertEquals(8, remixDel.cursor);

        // 系统输入法按退格删掉 [认可] 的 ']' -> 自动整枚原子删除
        CommentEmojiRegistry.EditResult imeDelCloud =
                CommentEmojiRegistry.resolveAtomicTextEdit("好听[认可]呀", 6, 6, "好听[认可呀", 5, 5, catalog);
        assertNotNull(imeDelCloud);
        assertEquals("好听呀", imeDelCloud.text);
        assertEquals(2, imeDelCloud.cursor);

        // 系统输入法按退格删掉经典 [大笑] 的 ']' -> 自动整枚原子删除
        CommentEmojiRegistry.EditResult imeDelClassic =
                CommentEmojiRegistry.resolveAtomicTextEdit("好听[大笑]", 6, 6, "好听[大笑", 5, 5, catalog);
        assertNotNull(imeDelClassic);
        assertEquals("好听", imeDelClassic.text);
        assertEquals(2, imeDelClassic.cursor);

        // 系统输入法删普通文字或 [Remix] 不拦截
        assertNull(CommentEmojiRegistry.resolveAtomicTextEdit("好听[Remix]", 9, 9, "好听[Remix", 8, 8, catalog));
        assertNull(CommentEmojiRegistry.resolveAtomicTextEdit("好听[认可]呀", 7, 7, "好听[认可]", 6, 6, catalog));

        // 光标落入 [认可] 内部时自动吸附到较近边界
        CommentEmojiRegistry.EditResult snappedLeft =
                CommentEmojiRegistry.resolveAtomicTextEdit("好听[认可]", 6, 6, "好听[认可]", 3, 3, catalog);
        assertNotNull(snappedLeft);
        assertEquals(2, snappedLeft.cursor);
        CommentEmojiRegistry.EditResult snappedRight =
                CommentEmojiRegistry.resolveAtomicTextEdit("好听[认可]", 2, 2, "好听[认可]", 5, 5, catalog);
        assertNotNull(snappedRight);
        assertEquals(6, snappedRight.cursor);
    }
}
