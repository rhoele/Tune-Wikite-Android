package com.auramusic.wiki.classic;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 后台保活与厂商自启动安全回退单元测试（对齐精简后的 AuditSettings / KeepAliveHelper）。
 */
public class OemBackgroundGuideTest {

    @Test
    public void autoStartFallback_returnsFalseWhenAllCandidatesUnresolvedOrPermissionProtected() {
        List<KeepAliveHelper.AutoStartCandidate> candidates = KeepAliveHelper.autoStartCandidates();
        assertFalse(candidates.isEmpty());
        boolean hasOplusOrColorOs = false;
        for (KeepAliveHelper.AutoStartCandidate c : candidates) {
            if ("com.oplus.battery".equals(c.pkg) || "com.coloros.safecenter".equals(c.pkg)) {
                hasOplusOrColorOs = true;
                break;
            }
        }
        assertTrue(hasOplusOrColorOs);

        List<KeepAliveHelper.AutoStartCandidate> launched = new ArrayList<>();
        boolean ok = KeepAliveHelper.tryAutoStartCandidates(candidates, new KeepAliveHelper.AutoStartLauncher() {
            @Override
            public boolean isLaunchable(KeepAliveHelper.AutoStartCandidate candidate) {
                // 模拟 ColorOS 16/17 签名级权限门控或组件不可解析
                return false;
            }

            @Override
            public boolean launch(KeepAliveHelper.AutoStartCandidate candidate) {
                launched.add(candidate);
                return true;
            }
        });

        assertFalse(ok);
        assertTrue(launched.isEmpty());
        assertFalse(KeepAliveHelper.tryAutoStartCandidates(Collections.emptyList(), new KeepAliveHelper.AutoStartLauncher() {
            @Override
            public boolean isLaunchable(KeepAliveHelper.AutoStartCandidate candidate) {
                return true;
            }

            @Override
            public boolean launch(KeepAliveHelper.AutoStartCandidate candidate) {
                return true;
            }
        }));
    }

    @Test
    public void autoStartCandidateSelection_skipsFailingLaunchAndStopsOnFirstSuccess() {
        KeepAliveHelper.AutoStartCandidate c0 = KeepAliveHelper.AutoStartCandidate.ofComponent("pkg.a", "ClsA");
        KeepAliveHelper.AutoStartCandidate c1 = KeepAliveHelper.AutoStartCandidate.ofComponent("pkg.b", "ClsB");
        KeepAliveHelper.AutoStartCandidate c2 = KeepAliveHelper.AutoStartCandidate.ofAction("action.C");
        KeepAliveHelper.AutoStartCandidate c3 = KeepAliveHelper.AutoStartCandidate.ofComponent("pkg.d", "ClsD");

        List<KeepAliveHelper.AutoStartCandidate> attemptedLaunches = new ArrayList<>();
        boolean ok = KeepAliveHelper.tryAutoStartCandidates(
                Arrays.asList(c0, c1, c2, c3),
                new KeepAliveHelper.AutoStartLauncher() {
                    @Override
                    public boolean isLaunchable(KeepAliveHelper.AutoStartCandidate candidate) {
                        return candidate != c1;
                    }

                    @Override
                    public boolean launch(KeepAliveHelper.AutoStartCandidate candidate) {
                        attemptedLaunches.add(candidate);
                        return candidate == c2;
                    }
                });

        assertTrue(ok);
        assertEquals(Arrays.asList(c0, c2), attemptedLaunches);
    }

    @Test
    public void keepAliveOpeners_withNullActivity_returnFalseSafely() {
        assertFalse(KeepAliveHelper.openNotificationSettings(null));
        assertFalse(KeepAliveHelper.openBatteryOptimizationSettings(null));
        assertFalse(KeepAliveHelper.openExactAlarmSettings(null));
        assertFalse(KeepAliveHelper.openAutoStartSettings(null));
        assertFalse(KeepAliveHelper.openAppDetails(null));
    }
}
