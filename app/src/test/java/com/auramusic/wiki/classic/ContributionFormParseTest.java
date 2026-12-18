package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/** 贡献表单字段解析：歌词正文、逐字段提交内容与审核状态。 */
public class ContributionFormParseTest {

    @Test
    public void parsesLyricContent() throws Exception {
        JSONObject o = new JSONObject("{\"bizId\":123,\"name\":\"Song\",\"status\":5,"
                + "\"type\":0,\"lyricContent\":\"[00:01.00]第一句\\n[00:02.00]第二句\","
                + "\"yunbeiNum\":50}");
        Contribution c = Contribution.fromJson(o);
        assertEquals("[00:01.00]第一句\n[00:02.00]第二句", c.lyricContent);
        assertEquals(50, c.yunbeiNum);
    }

    @Test
    public void parsesDetailRowsWithAuditStates() throws Exception {
        JSONObject o = new JSONObject("{\"bizId\":123,\"name\":\"Song\",\"status\":4,"
                + "\"detailRowResults\":[{"
                + "\"fixTypeName\":\"歌手名\","
                + "\"approveItems\":[{\"content\":\"A,B\"}],"
                + "\"rejectItems\":[{\"content\":\"C\"}],"
                + "\"auditItems\":[{\"content\":\"D\"}]}]}");
        Contribution c = Contribution.fromJson(o);
        assertEquals(1, c.detailRows.size());
        Contribution.DetailRow row = c.detailRows.get(0);
        assertEquals("歌手名", row.fieldName);
        assertEquals(java.util.Collections.singletonList("A,B"), row.approved);
        assertEquals(java.util.Collections.singletonList("C"), row.rejected);
        assertEquals(java.util.Collections.singletonList("D"), row.auditing);
    }

    @Test
    public void nullFieldsAreSafe() throws Exception {
        Contribution c = Contribution.fromJson(new JSONObject(
                "{\"bizId\":1,\"lyricContent\":null,\"rejectReason\":null,"
                        + "\"detailRowResults\":null}"));
        assertEquals("", c.lyricContent);
        assertEquals("", c.rejectReason);
        assertTrue(c.detailRows.isEmpty());
    }

    @Test
    public void emptyContentItemsAreSkipped() throws Exception {
        Contribution c = Contribution.fromJson(new JSONObject("{\"detailRowResults\":[{"
                + "\"fixTypeName\":\"专辑名\",\"approveItems\":[{\"content\":\"\"},"
                + "{\"content\":\"X\"}]}]}"));
        assertEquals(1, c.detailRows.get(0).approved.size());
        assertEquals("X", c.detailRows.get(0).approved.get(0));
    }

    @Test
    public void mapsArtistTypeAndAreaEnumCodes() {
        assertEquals("男歌手", ContributionFormSheet.mapFieldEnumIfNeeded("类型", "1"));
        assertEquals("女歌手", ContributionFormSheet.mapFieldEnumIfNeeded("艺人类型", "2"));
        assertEquals("乐队/组合", ContributionFormSheet.mapFieldEnumIfNeeded("类型", "3"));
        assertEquals("华语", ContributionFormSheet.mapFieldEnumIfNeeded("地区", "7"));
        assertEquals("欧美", ContributionFormSheet.mapFieldEnumIfNeeded("艺人地区", "96"));
        assertEquals("日本", ContributionFormSheet.mapFieldEnumIfNeeded("地区", "8"));
        assertEquals("韩国", ContributionFormSheet.mapFieldEnumIfNeeded("地区", "16"));
        assertEquals("其他", ContributionFormSheet.mapFieldEnumIfNeeded("地区", "0"));
        // 专辑类型不应被艺人数字码误映射
        assertEquals("1", ContributionFormSheet.mapFieldEnumIfNeeded("专辑类型", "1"));
    }
}
