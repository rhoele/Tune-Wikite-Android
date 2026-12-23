package com.auramusic.wiki.classic;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 审核通知及时性与双 UI 去重/状态跃迁回归测试。
 */
public class AuditNotificationSyncTest {

    @Test
    public void computeNextWaitDeductsElapsedAndRetriesFastOnFailure() {
        long fifteenMin = 15 * 60_000L;
        assertEquals(fifteenMin - 4_200L,
                AuditPollingService.computeNextWaitMs(10_000L, 14_200L, fifteenMin, true));
        // 耗时超过周期时保底 5 秒，避免紧循环打爆接口
        assertEquals(5_000L,
                AuditPollingService.computeNextWaitMs(10_000L, 10_000L + fifteenMin + 5_000L, fifteenMin, true));
        // 失败时 30 秒快速重试
        assertEquals(30_000L,
                AuditPollingService.computeNextWaitMs(10_000L, 12_000L, fifteenMin, false));
    }

    @Test
    public void shouldNotifyResultCoversFirstRunAndSecondaryStatusTransition() {
        Set<String> known = new HashSet<>();
        Set<String> updated = new HashSet<>();
        Map<String, Integer> snapshot = new HashMap<>();

        // 1. 首启轮询仅播种，不弹窗
        assertFalse(AuditPollingService.shouldNotifyResult(
                known, snapshot, "1001|2", Contribution.STATUS_APPROVED,
                true, Collections.emptySet(), "SongA|1", updated));
        assertTrue(updated.contains(AuditPollingService.doneStatusKey("1001|2", Contribution.STATUS_APPROVED)));

        // 2. 新条目首次出「部分通过」结果 -> 应推送
        known.clear();
        updated.clear();
        assertTrue(AuditPollingService.shouldNotifyResult(
                known, snapshot, "2002|2", Contribution.STATUS_PARTIAL,
                false, Collections.emptySet(), "SongB|3", updated));
        assertTrue(updated.contains(AuditPollingService.doneStatusKey("2002|2", Contribution.STATUS_PARTIAL)));

        // 3. 同一条目维持「部分通过」 -> 不重复推送
        known = new HashSet<>(updated);
        assertFalse(AuditPollingService.shouldNotifyResult(
                known, snapshot, "2002|2", Contribution.STATUS_PARTIAL,
                false, Collections.emptySet(), "SongB|3", updated));

        // 4. 同一条目从「部分通过」升级为「审核通过」 -> 二次结果变动，必须再次推送！
        assertTrue(AuditPollingService.shouldNotifyResult(
                known, snapshot, "2002|2", Contribution.STATUS_APPROVED,
                false, Collections.emptySet(), "SongB|1", updated));
        assertTrue(updated.contains(AuditPollingService.doneStatusKey("2002|2", Contribution.STATUS_APPROVED)));
    }

    @Test
    public void legacyBareKeyMigratesSilentlyWithoutNotificationStorm() {
        Set<String> known = new HashSet<>();
        known.add("3003|2"); // 旧版本仅存储裸 stableKey
        Set<String> updated = new HashSet<>(known);

        // 旧快照缺失或同状态：静默迁移为带状态新键，绝不重复轰炸老用户
        Map<String, Integer> sameSnapshot = new HashMap<>();
        sameSnapshot.put("3003|2", Contribution.STATUS_APPROVED);
        assertFalse(AuditPollingService.shouldNotifyResult(
                known, sameSnapshot, "3003|2", Contribution.STATUS_APPROVED,
                false, Collections.emptySet(), "OldSong|1", updated));
        assertFalse(updated.contains("3003|2"));
        assertTrue(updated.contains(AuditPollingService.doneStatusKey("3003|2", Contribution.STATUS_APPROVED)));

        // 若旧快照记录的是不同状态（如 PARTIAL -> APPROVED），即使旧集合只有裸键也应补推新结果
        Set<String> updatedChanged = new HashSet<>(known);
        Map<String, Integer> changedSnapshot = new HashMap<>();
        changedSnapshot.put("3003|2", Contribution.STATUS_PARTIAL);
        assertTrue(AuditPollingService.shouldNotifyResult(
                known, changedSnapshot, "3003|2", Contribution.STATUS_APPROVED,
                false, Collections.emptySet(), "OldSong|1", updatedChanged));
        assertTrue(updatedChanged.contains(AuditPollingService.doneStatusKey("3003|2", Contribution.STATUS_APPROVED)));
    }

    @Test
    public void deliveredPushFingerprintPreventsDuplicateSystemNotification() {
        Set<String> known = new HashSet<>();
        Set<String> updated = new HashSet<>();
        Set<String> delivered = Collections.singleton("SongC|1");

        assertFalse(AuditPollingService.shouldNotifyResult(
                known, Collections.emptyMap(), "4004|2", Contribution.STATUS_APPROVED,
                false, delivered, "SongC|1", updated));
        // 仍需写入去重集合，防止已读清空后下轮重弹
        assertTrue(updated.contains(AuditPollingService.doneStatusKey("4004|2", Contribution.STATUS_APPROVED)));
    }
}
