package com.auramusic.wiki.classic;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Phase 1 (F-06) 跨 UI 切换数据安全与事务回滚专项单元测试。
 */
public class UiSwitchSafetyTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private static final class FakeBackend implements UiSwitchCoordinator.TransactionBackend {
        String uiStyle = AppearanceManager.UI_STYLE_CLASSIC;
        UiSwitchCoordinator.PendingSwitch pending;
        UiSwitchDraftStore.WorkspaceDraft savedDraft;
        boolean failSaveDraft;
        boolean failLaunchTarget;
        int launchCount;
        String lastLaunchedStyle;
        String lastLaunchedTxId;
        String lastLaunchedTab;
        int clearDraftCount;

        @Override
        public String getUiStyle() {
            return uiStyle;
        }

        @Override
        public void setUiStyle(String style) {
            uiStyle = UiSwitchCoordinator.normalizeStyle(style);
        }

        @Override
        public UiSwitchCoordinator.PendingSwitch getPendingSwitch() {
            return pending;
        }

        @Override
        public void savePendingSwitch(UiSwitchCoordinator.PendingSwitch pending) {
            this.pending = pending;
        }

        @Override
        public boolean saveDraft(UiSwitchDraftStore.WorkspaceDraft draft) {
            if (failSaveDraft) {
                return false;
            }
            this.savedDraft = draft;
            return true;
        }

        @Override
        public void clearDraft() {
            this.savedDraft = null;
            clearDraftCount++;
        }

        @Override
        public boolean startTargetUi(String targetStyle, String txId, String logicalTab) {
            launchCount++;
            lastLaunchedStyle = targetStyle;
            lastLaunchedTxId = txId;
            lastLaunchedTab = logicalTab;
            return !failLaunchTarget;
        }
    }

    private UiSwitchDraftStore.WorkspaceDraft sampleWorkspaceDraft(File coverFile, File audioFile) {
        UiSwitchDraftStore.WorkspaceDraft draft = new UiSwitchDraftStore.WorkspaceDraft();
        draft.logicalTab = UiSwitchCoordinator.TAB_UPLOAD;
        draft.savedAt = 1798000000000L;

        UiSwitchDraftStore.AlbumFormDraft album = new UiSwitchDraftStore.AlbumFormDraft();
        album.targetArtist = new AlbumDraft.Artist(1001L, "Test Artist", "https://example.com/a.jpg");
        album.albumArtists.add(album.targetArtist);
        album.removedAlbumArtists.add(new AlbumDraft.Artist(1002L, "Removed Artist", ""));
        album.albumName = "Synthetic Album";
        album.subtitle = "Deluxe";
        album.transName = "合成专辑";
        album.albumType = "EP";
        album.company = "Synthetic Records";
        album.publishTime = 1700000000000L;
        album.languages.add("英语");
        album.tags.add(new AlbumDraft.Tag("tag1", "电子"));
        album.source = "https://soundcloud.com/test/sets/demo";
        album.intro = "Synthetic intro text";
        album.agreement = true;
        album.coverRawPath = coverFile.getAbsolutePath();
        album.coverSquarePath = coverFile.getAbsolutePath();
        album.coverSquareNos = new NosUploader.NosFile(
                "cover.jpg", 2048L, "image/jpeg", "yyimgs", "obj_cover", "doc1", "res1", "md5cover");

        UiSwitchDraftStore.SongDraft song = new UiSwitchDraftStore.SongDraft();
        song.name = "Track One";
        song.subtitle = "Mix";
        song.transName = "第一首";
        song.nameEdited = true;
        song.disc = 1;
        song.track = 1;
        song.filePath = audioFile.getAbsolutePath();
        song.mime = "audio/wav";
        song.artists.add(album.targetArtist);
        song.language = "英语";
        song.tags.add(new AlbumDraft.Tag("tag1", "电子"));
        song.nosFile = new NosUploader.NosFile(
                "t1.wav", 4096L, "audio/wav", "ymusic", "obj_song", "doc2", "res2", "md5song");
        album.songs.add(song);
        draft.album = album;

        UiSwitchDraftStore.SoundCloudFormDraft sc = new UiSwitchDraftStore.SoundCloudFormDraft();
        sc.query = "https://soundcloud.com/test/sets/demo";
        sc.resolvedUrl = sc.query;
        sc.format = "flac";
        sc.convertToWav = true;
        sc.trackListExpanded = true;
        sc.wantAudio = true;
        sc.wantCover = true;
        sc.wantSource = true;
        sc.wantAlbumTitle = true;
        sc.wantReleaseDate = true;
        sc.wantDescription = false;
        sc.selectedTrackUrls.add("https://soundcloud.com/test/t1");
        SoundCloudSetClient.Track tr = new SoundCloudSetClient.Track(
                "Track One", "Test Artist", "https://soundcloud.com/test/t1",
                185000L, 9001L, "https://img.example/1.jpg", "Electronic", "2026-01-01",
                "Main Test Artist", "Track description");
        sc.playlist = new SoundCloudSetClient.Set(
                "Demo Set", "Test Artist", "https://img.example/set.jpg", sc.query,
                Collections.singletonList(tr), 1, 0, "2026-01-01", "Electronic", "Set desc");
        sc.coverFilePath = coverFile.getAbsolutePath();
        sc.coverWidth = 1000;
        sc.coverHeight = 1000;
        UiSwitchDraftStore.DownloadedDraft dd = new UiSwitchDraftStore.DownloadedDraft();
        dd.filePath = audioFile.getAbsolutePath();
        dd.title = "Track One";
        dd.artist = "Test Artist";
        dd.trackNo = 1;
        dd.trackUrl = tr.url;
        dd.trackId = tr.id;
        sc.downloaded.add(dd);
        draft.soundCloud = sc;
        return draft;
    }

    @Test
    public void draftStore_atomicRoundTrip_preservesAlbumAndSoundCloud_andNoSecrets() throws Exception {
        File cover = tmp.newFile("cover.jpg");
        File audio = tmp.newFile("track.wav");
        File draftFile = new File(tmp.getRoot(), "draft.json");

        UiSwitchDraftStore.WorkspaceDraft original = sampleWorkspaceDraft(cover, audio);
        assertTrue(UiSwitchDraftStore.saveToFile(draftFile, original));
        assertTrue(draftFile.isFile());
        assertFalse(new File(tmp.getRoot(), "draft.json.tmp").exists());

        String raw = new String(java.nio.file.Files.readAllBytes(draftFile.toPath()), StandardCharsets.UTF_8);
        assertFalse(raw.contains("MUSIC_U"));
        assertFalse(raw.contains("cookie"));
        assertFalse(raw.contains("accessToken"));
        assertFalse(raw.contains("sessionId"));

        UiSwitchDraftStore.LoadResult loaded = UiSwitchDraftStore.loadFromFile(draftFile);
        assertFalse(loaded.parseFailed);
        assertNotNull(loaded.draft);
        assertEquals(UiSwitchDraftStore.SCHEMA_VERSION, loaded.draft.schemaVersion);
        assertEquals(UiSwitchCoordinator.TAB_UPLOAD, loaded.draft.logicalTab);

        assertNotNull(loaded.draft.album);
        assertEquals("Synthetic Album", loaded.draft.album.albumName);
        assertEquals("EP", loaded.draft.album.albumType);
        assertEquals(Long.valueOf(1700000000000L), loaded.draft.album.publishTime);
        assertEquals(1, loaded.draft.album.songs.size());
        assertNotNull(loaded.draft.album.coverSquareNos);
        assertEquals("yyimgs/obj_cover", loaded.draft.album.coverSquareNos.nosKey());
        assertNotNull(loaded.draft.album.songs.get(0).nosFile);
        assertEquals("ymusic/obj_song", loaded.draft.album.songs.get(0).nosFile.nosKey());

        assertNotNull(loaded.draft.soundCloud);
        assertEquals("flac", loaded.draft.soundCloud.format);
        assertTrue(loaded.draft.soundCloud.convertToWav);
        assertTrue(loaded.draft.soundCloud.trackListExpanded);
        assertEquals(Collections.singletonList("https://soundcloud.com/test/t1"),
                loaded.draft.soundCloud.selectedTrackUrls);
        assertNotNull(loaded.draft.soundCloud.playlist);
        assertEquals(1, loaded.draft.soundCloud.playlist.tracks.size());
        assertEquals(1, loaded.draft.soundCloud.downloaded.size());
    }

    @Test
    public void draftStore_corruptedOrFutureVersion_failsSafelyAndKeepsOriginalFile() throws Exception {
        File corrupted = new File(tmp.getRoot(), "corrupt.json");
        try (FileOutputStream fos = new FileOutputStream(corrupted)) {
            fos.write("{bad-json".getBytes(StandardCharsets.UTF_8));
        }
        UiSwitchDraftStore.LoadResult r1 = UiSwitchDraftStore.loadFromFile(corrupted);
        assertTrue(r1.parseFailed);
        assertNull(r1.draft);
        assertTrue("损坏快照不得被默默删除", corrupted.isFile());

        File future = new File(tmp.getRoot(), "future.json");
        JSONObject obj = new JSONObject().put("schemaVersion", UiSwitchDraftStore.SCHEMA_VERSION + 99);
        try (FileOutputStream fos = new FileOutputStream(future)) {
            fos.write(obj.toString().getBytes(StandardCharsets.UTF_8));
        }
        UiSwitchDraftStore.LoadResult r2 = UiSwitchDraftStore.loadFromFile(future);
        assertTrue(r2.parseFailed);
        assertNull(r2.draft);
        assertTrue("未知版本快照不得被删除", future.isFile());
    }

    @Test
    public void switch_withoutUnsavedData_switchesDirectlyAndPreservesLogicalTab() {
        FakeBackend backend = new FakeBackend();
        backend.uiStyle = AppearanceManager.UI_STYLE_CLASSIC;

        UiSwitchCoordinator.SwitchOutcome out = UiSwitchCoordinator.executeSwitch(
                backend, AppearanceManager.UI_STYLE_COUI, UiSwitchCoordinator.TAB_CONTRIBUTE, null, false);

        assertEquals(UiSwitchCoordinator.SwitchOutcome.STARTED, out);
        assertEquals(AppearanceManager.UI_STYLE_COUI, backend.uiStyle);
        assertEquals(1, backend.launchCount);
        assertEquals(UiSwitchCoordinator.TAB_CONTRIBUTE, backend.lastLaunchedTab);
        assertNotNull(backend.pending);
        assertFalse(backend.pending.hasDraft);
    }

    @Test
    public void switch_withDraft_saveFailureAbortsSwitchAndPreservesOriginalUi() throws Exception {
        FakeBackend backend = new FakeBackend();
        backend.uiStyle = AppearanceManager.UI_STYLE_CLASSIC;
        backend.failSaveDraft = true;
        UiSwitchDraftStore.WorkspaceDraft draft = sampleWorkspaceDraft(tmp.newFile("c.jpg"), tmp.newFile("a.wav"));

        UiSwitchCoordinator.SwitchOutcome out = UiSwitchCoordinator.executeSwitch(
                backend, AppearanceManager.UI_STYLE_COUI, UiSwitchCoordinator.TAB_UPLOAD, draft, false);

        assertEquals(UiSwitchCoordinator.SwitchOutcome.FAILED_SAVE_DRAFT, out);
        assertEquals(AppearanceManager.UI_STYLE_CLASSIC, backend.uiStyle);
        assertEquals(0, backend.launchCount);
        assertNull(backend.pending);
    }

    @Test
    public void switch_targetLaunchFailure_rollsBackUiStyleAndKeepsSavedDraft() throws Exception {
        FakeBackend backend = new FakeBackend();
        backend.uiStyle = AppearanceManager.UI_STYLE_COUI;
        backend.failLaunchTarget = true;
        UiSwitchDraftStore.WorkspaceDraft draft = sampleWorkspaceDraft(tmp.newFile("c2.jpg"), tmp.newFile("a2.wav"));

        UiSwitchCoordinator.SwitchOutcome out = UiSwitchCoordinator.executeSwitch(
                backend, AppearanceManager.UI_STYLE_CLASSIC, UiSwitchCoordinator.TAB_DOWNLOAD, draft, false);

        assertEquals(UiSwitchCoordinator.SwitchOutcome.FAILED_LAUNCH_TARGET, out);
        assertEquals(AppearanceManager.UI_STYLE_COUI, backend.uiStyle);
        assertNull(backend.pending);
        assertNotNull("回滚后草稿必须仍然保留", backend.savedDraft);
    }

    @Test
    public void switch_processKilledMidSwitch_recoversOriginalStyleAndKeepsDraft() throws Exception {
        FakeBackend backend = new FakeBackend();
        backend.uiStyle = AppearanceManager.UI_STYLE_CLASSIC;
        UiSwitchDraftStore.WorkspaceDraft draft = sampleWorkspaceDraft(tmp.newFile("c3.jpg"), tmp.newFile("a3.wav"));

        UiSwitchCoordinator.SwitchOutcome out = UiSwitchCoordinator.executeSwitch(
                backend, AppearanceManager.UI_STYLE_COUI, UiSwitchCoordinator.TAB_UPLOAD, draft, false);
        assertEquals(UiSwitchCoordinator.SwitchOutcome.STARTED, out);
        assertEquals(AppearanceManager.UI_STYLE_COUI, backend.uiStyle);
        assertNotNull(backend.pending);

        // 模拟目标 UI 未提交前进程被杀，下次普通冷启动（无 txId）自动回滚
        boolean recovered = UiSwitchCoordinator.recoverIncompleteSwitch(backend, null);
        assertTrue(recovered);
        assertEquals(AppearanceManager.UI_STYLE_CLASSIC, backend.uiStyle);
        assertNull(backend.pending);
        assertNotNull(backend.savedDraft);
    }

    @Test
    public void switch_discardOption_clearsDraftAndSwitches() {
        FakeBackend backend = new FakeBackend();
        backend.uiStyle = AppearanceManager.UI_STYLE_COUI;
        backend.savedDraft = new UiSwitchDraftStore.WorkspaceDraft();

        UiSwitchCoordinator.SwitchOutcome out = UiSwitchCoordinator.executeSwitch(
                backend, AppearanceManager.UI_STYLE_CLASSIC, UiSwitchCoordinator.TAB_WIKI, null, true);

        assertEquals(UiSwitchCoordinator.SwitchOutcome.STARTED, out);
        assertEquals(1, backend.clearDraftCount);
        assertNull(backend.savedDraft);
        assertEquals(AppearanceManager.UI_STYLE_CLASSIC, backend.uiStyle);
    }

    @Test
    public void switch_roundTripBackToOriginalUi_preservesDraftAndTab() throws Exception {
        FakeBackend backend = new FakeBackend();
        backend.uiStyle = AppearanceManager.UI_STYLE_CLASSIC;
        UiSwitchDraftStore.WorkspaceDraft draft = sampleWorkspaceDraft(tmp.newFile("c4.jpg"), tmp.newFile("a4.wav"));

        // Classic -> COUI
        assertEquals(UiSwitchCoordinator.SwitchOutcome.STARTED,
                UiSwitchCoordinator.executeSwitch(backend, AppearanceManager.UI_STYLE_COUI,
                        UiSwitchCoordinator.TAB_UPLOAD, draft, false));
        backend.savePendingSwitch(null); // 模拟目标 COUI 已 commit

        // COUI -> Classic
        assertEquals(UiSwitchCoordinator.SwitchOutcome.STARTED,
                UiSwitchCoordinator.executeSwitch(backend, AppearanceManager.UI_STYLE_CLASSIC,
                        UiSwitchCoordinator.TAB_UPLOAD, draft, false));
        assertEquals(AppearanceManager.UI_STYLE_CLASSIC, backend.uiStyle);
        assertEquals(UiSwitchCoordinator.TAB_UPLOAD, backend.lastLaunchedTab);
        assertNotNull(backend.savedDraft);
    }

    @Test
    public void normalizeTab_unknownOrCorrupted_fallsBackToWiki() {
        assertEquals(UiSwitchCoordinator.TAB_WIKI, UiSwitchCoordinator.normalizeTab(null));
        assertEquals(UiSwitchCoordinator.TAB_WIKI, UiSwitchCoordinator.normalizeTab(""));
        assertEquals(UiSwitchCoordinator.TAB_WIKI, UiSwitchCoordinator.normalizeTab("legacy_tab_99"));
        assertEquals(UiSwitchCoordinator.TAB_CONTRIBUTE, UiSwitchCoordinator.normalizeTab("contribute"));
        assertEquals(UiSwitchCoordinator.TAB_DOWNLOAD, UiSwitchCoordinator.normalizeTab("download"));
        assertEquals(UiSwitchCoordinator.TAB_UPLOAD, UiSwitchCoordinator.normalizeTab("upload"));
    }

    @Test
    public void commitSwitch_finishesOnlyOldShell_neverNewTargetShell() {
        int[] oldFinished = {0};
        int[] newFinished = {0};
        UiSwitchCoordinator.LiveShell oldShell = new UiSwitchCoordinator.LiveShell() {
            @Override
            public UiSwitchCoordinator.DirtySummary inspectDirty() {
                return new UiSwitchCoordinator.DirtySummary(true, false, false, false, UiSwitchCoordinator.TAB_UPLOAD);
            }

            @Override
            public UiSwitchDraftStore.WorkspaceDraft captureDraft() {
                return new UiSwitchDraftStore.WorkspaceDraft();
            }

            @Override
            public void discardUnsavedDrafts() {
            }

            @Override
            public void finishAfterSwitchCommitted() {
                oldFinished[0]++;
            }
        };
        UiSwitchCoordinator.LiveShell newShell = new UiSwitchCoordinator.LiveShell() {
            @Override
            public UiSwitchCoordinator.DirtySummary inspectDirty() {
                return new UiSwitchCoordinator.DirtySummary(true, false, false, false, UiSwitchCoordinator.TAB_UPLOAD);
            }

            @Override
            public UiSwitchDraftStore.WorkspaceDraft captureDraft() {
                return new UiSwitchDraftStore.WorkspaceDraft();
            }

            @Override
            public void discardUnsavedDrafts() {
            }

            @Override
            public void finishAfterSwitchCommitted() {
                newFinished[0]++;
            }
        };

        try {
            // 1. 旧壳（如 COUI）存活并被标记为待关闭
            UiSwitchCoordinator.registerLiveShell(oldShell);
            UiSwitchCoordinator.markPendingCloseShellForTest(oldShell);

            // 2. 新目标壳（如 Classic）在 onCreate 注册为最新 activeShell，随后提交事务
            UiSwitchCoordinator.registerLiveShell(newShell);
            UiSwitchCoordinator.closeOldUiAfterCommit();

            assertEquals("旧主壳必须被精确关闭 1 次", 1, oldFinished[0]);
            assertEquals("新目标主壳绝不能被误关", 0, newFinished[0]);
        } finally {
            UiSwitchCoordinator.unregisterLiveShell(oldShell);
            UiSwitchCoordinator.unregisterLiveShell(newShell);
        }
    }
}
