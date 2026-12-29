package com.auramusic.wiki.classic;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * M2 批量收藏核心层纯 JVM 单元测试：
 * <ul>
 *   <li>{@link MusicApiClient#normalizeCreatePlaylistName} 与 {@link MusicApiClient#parseCreatedPlaylist}</li>
 *   <li>{@link CollectionBatchStore} 原子持久化、损坏兜底、冷启动 {@code RUNNING/PENDING -> INTERRUPTED} 归一化、
 *       多账号隔离、30 条上限裁剪（优先淘汰已完成）</li>
 *   <li>{@link PlaylistManager} 去重、分片失败自动降级逐曲隔离、{@code NO_CREDENTIAL/CANCELLED} 立即中止、
 *       整批重试与单曲重试幂等状态流转</li>
 * </ul>
 */
public class M2BatchCollectionTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    // ------------------------------------------------------------------
    // 1. createPlaylist 校验与解析
    // ------------------------------------------------------------------

    @Test
    public void normalizeCreatePlaylistName_trimsAndValidatesLength() throws Exception {
        assertEquals("我的新歌单", MusicApiClient.normalizeCreatePlaylistName("  我的新歌单 \t\n"));

        StringBuilder exact40 = new StringBuilder();
        for (int i = 0; i < MusicApiClient.MAX_PLAYLIST_NAME_LENGTH; i++) {
            exact40.append('a');
        }
        assertEquals(40, MusicApiClient.normalizeCreatePlaylistName(exact40.toString()).length());

        for (String invalid : new String[]{null, "", "   ", "\t\n"}) {
            try {
                MusicApiClient.normalizeCreatePlaylistName(invalid);
                fail("空白名称应抛出 WikiException");
            } catch (WikiException expected) {
                assertEquals(WikiException.Kind.EMPTY, expected.getKind());
            }
        }

        exact40.append('x');
        try {
            MusicApiClient.normalizeCreatePlaylistName(exact40.toString());
            fail("超过 40 字应抛出 WikiException");
        } catch (WikiException expected) {
            assertEquals(WikiException.Kind.EMPTY, expected.getKind());
            assertTrue(expected.getMessage().contains("40"));
        }
    }

    @Test
    public void parseCreatedPlaylist_parsesFullPlaylistObject() throws Exception {
        JSONObject root = new JSONObject("{"
                + "\"code\":200,"
                + "\"id\":998877,"
                + "\"playlist\":{"
                + "  \"id\":998877,"
                + "  \"name\":\"深夜听歌\","
                + "  \"trackCount\":0,"
                + "  \"coverImgUrl\":\"http://p1.music.126.net/abc/cover.jpg\","
                + "  \"createTime\":1735200000000,"
                + "  \"updateTime\":1735200000500,"
                + "  \"trackUpdateTime\":1735200000100,"
                + "  \"subscribed\":false,"
                + "  \"specialType\":0,"
                + "  \"creator\":{\"userId\":42001,\"nickname\":\"曲库共建者\"}"
                + "}"
                + "}");

        MusicApiClient.Playlist playlist =
                MusicApiClient.parseCreatedPlaylist(root, "兜底名称", 42001L);
        assertEquals(998877L, playlist.id);
        assertEquals("深夜听歌", playlist.name);
        assertEquals(0, playlist.trackCount);
        assertEquals("https://p1.music.126.net/abc/cover.jpg", playlist.coverUrl);
        assertEquals(42001L, playlist.creatorUserId);
        assertEquals("曲库共建者", playlist.creatorName);
        assertTrue(MusicApiClient.isWritablePlaylist(playlist, 42001L));
    }

    @Test
    public void parseCreatedPlaylist_fallsBackToTopLevelIdAndFallbackName() throws Exception {
        JSONObject root = new JSONObject("{\"code\":200,\"id\":556677}");
        MusicApiClient.Playlist playlist =
                MusicApiClient.parseCreatedPlaylist(root, "仅ID响应歌单", 888L);
        assertEquals(556677L, playlist.id);
        assertEquals("仅ID响应歌单", playlist.name);
        assertEquals(888L, playlist.creatorUserId);
        assertTrue(MusicApiClient.isWritablePlaylist(playlist, 888L));
    }

    @Test
    public void parseCreatedPlaylist_rejectsErrorsAndMissingId() throws Exception {
        try {
            MusicApiClient.parseCreatedPlaylist(
                    new JSONObject("{\"code\":301,\"message\":\"需要登录\"}"), "A", 1L);
            fail("301 应抛 NO_CREDENTIAL");
        } catch (WikiException expected) {
            assertEquals(WikiException.Kind.NO_CREDENTIAL, expected.getKind());
        }

        try {
            MusicApiClient.parseCreatedPlaylist(
                    new JSONObject("{\"code\":400,\"message\":\"歌单名称包含敏感词\"}"), "A", 1L);
            fail("400 应抛业务异常");
        } catch (WikiException expected) {
            assertEquals(WikiException.Kind.EMPTY, expected.getKind());
            assertTrue(expected.getMessage().contains("敏感词"));
        }

        try {
            MusicApiClient.parseCreatedPlaylist(new JSONObject("{\"code\":200}"), "A", 1L);
            fail("缺少 id 应抛 BAD_JSON");
        } catch (WikiException expected) {
            assertEquals(WikiException.Kind.BAD_JSON, expected.getKind());
        }
    }

    // ------------------------------------------------------------------
    // 2. CollectionBatchStore 原子持久化 / 崩溃恢复 / 隔离 / 上限裁剪
    // ------------------------------------------------------------------

    @Test
    public void batchStore_atomicPersistReloadAndNoTmpLeftover() throws Exception {
        File storageFile = new File(tempFolder.getRoot(), CollectionBatchStore.FILE_NAME);
        CollectionBatchStore store = new CollectionBatchStore(storageFile);

        List<CollectionBatchStore.PlaylistRef> targets = Arrays.asList(
                new CollectionBatchStore.PlaylistRef(10L, "最爱摇滚"),
                new CollectionBatchStore.PlaylistRef(20L, "深夜纯音")
        );
        List<CollectionBatchStore.CollectionItem> items = Arrays.asList(
                new CollectionBatchStore.CollectionItem(10L, "最爱摇滚", 1001L, "Song A",
                        CollectionBatchStore.ItemStatus.ADDED, "", 1, 1000L),
                new CollectionBatchStore.CollectionItem(10L, "最爱摇滚", 1002L, "Song B",
                        CollectionBatchStore.ItemStatus.DUPLICATE, "", 1, 1001L),
                new CollectionBatchStore.CollectionItem(20L, "深夜纯音", 1001L, "Song A",
                        CollectionBatchStore.ItemStatus.FAILED, "服务繁忙", 1, 1002L)
        );
        CollectionBatchStore.CollectionBatch batch = new CollectionBatchStore.CollectionBatch(
                "batch-1", 7001L, "示例专辑", 900L, 1002L,
                CollectionBatchStore.BatchStatus.PARTIAL_FAILED, targets, items);

        store.upsertBatch(batch);

        assertTrue(storageFile.exists());
        File tmpFile = new File(tempFolder.getRoot(), CollectionBatchStore.FILE_NAME + ".tmp");
        assertFalse("原子替换后不应遗留 .tmp 文件", tmpFile.exists());

        // 确认落盘文本不含任何凭据字段
        String rawJson = new String(Files.readAllBytes(storageFile.toPath()), StandardCharsets.UTF_8);
        assertFalse(rawJson.contains("MUSIC_U"));
        assertFalse(rawJson.contains("cookie"));

        // 模拟重新加载
        CollectionBatchStore reloaded = new CollectionBatchStore(storageFile);
        List<CollectionBatchStore.CollectionBatch> list = reloaded.listBatches(7001L);
        assertEquals(1, list.size());
        CollectionBatchStore.CollectionBatch loaded = list.get(0);
        assertEquals("batch-1", loaded.batchId);
        assertEquals("示例专辑", loaded.targetName);
        assertEquals(CollectionBatchStore.BatchStatus.PARTIAL_FAILED, loaded.status);
        assertEquals(1, loaded.addedCount());
        assertEquals(1, loaded.duplicateCount());
        assertEquals(1, loaded.failedCount());
        assertEquals(0, loaded.pendingCount());
        assertTrue(loaded.isResumable());
        assertEquals(2, loaded.targets.size());
        assertEquals("服务繁忙", loaded.items.get(2).errorReason);
    }

    @Test
    public void batchStore_crashRecoveryNormalizesRunningAndPendingToInterrupted() throws Exception {
        File storageFile = new File(tempFolder.getRoot(), CollectionBatchStore.FILE_NAME);
        CollectionBatchStore firstProcess = new CollectionBatchStore(storageFile);

        firstProcess.upsertBatch(sampleBatch("b-running", 500L, 1000L,
                CollectionBatchStore.BatchStatus.RUNNING));
        firstProcess.upsertBatch(sampleBatch("b-pending", 500L, 1100L,
                CollectionBatchStore.BatchStatus.PENDING));
        firstProcess.upsertBatch(sampleBatch("b-completed", 500L, 1200L,
                CollectionBatchStore.BatchStatus.COMPLETED));
        firstProcess.upsertBatch(sampleBatch("b-failed", 500L, 1300L,
                CollectionBatchStore.BatchStatus.FAILED));

        // 新建实例模拟进程被杀后重启首次加载
        CollectionBatchStore restartedProcess = new CollectionBatchStore(storageFile);
        assertEquals(CollectionBatchStore.BatchStatus.INTERRUPTED,
                restartedProcess.getBatch("b-running", 500L).status);
        assertEquals(CollectionBatchStore.BatchStatus.INTERRUPTED,
                restartedProcess.getBatch("b-pending", 500L).status);
        assertEquals(CollectionBatchStore.BatchStatus.COMPLETED,
                restartedProcess.getBatch("b-completed", 500L).status);
        assertEquals(CollectionBatchStore.BatchStatus.FAILED,
                restartedProcess.getBatch("b-failed", 500L).status);
        assertEquals(3, restartedProcess.countActionableBatches(500L));

        // 确认归一化结果已落盘
        String persisted = new String(Files.readAllBytes(storageFile.toPath()), StandardCharsets.UTF_8);
        assertFalse(persisted.contains("\"RUNNING\""));
        assertTrue(persisted.contains("\"INTERRUPTED\""));
    }

    @Test
    public void batchStore_corruptedFileFallsBackSafelyAndRecoversOnWrite() throws Exception {
        File storageFile = new File(tempFolder.getRoot(), CollectionBatchStore.FILE_NAME);
        try (FileOutputStream fos = new FileOutputStream(storageFile)) {
            fos.write("{corrupted json [[[".getBytes(StandardCharsets.UTF_8));
        }

        CollectionBatchStore store = new CollectionBatchStore(storageFile);
        assertTrue(store.listBatches(100L).isEmpty());
        assertEquals(0, store.countActionableBatches(100L));

        store.upsertBatch(sampleBatch("recovered", 100L, 2000L,
                CollectionBatchStore.BatchStatus.COMPLETED));
        CollectionBatchStore reloaded = new CollectionBatchStore(storageFile);
        assertEquals(1, reloaded.listBatches(100L).size());
        assertEquals("recovered", reloaded.listBatches(100L).get(0).batchId);
    }

    @Test
    public void batchStore_isolatesAccountsAndClearsAll() throws Exception {
        File storageFile = new File(tempFolder.getRoot(), CollectionBatchStore.FILE_NAME);
        CollectionBatchStore store = new CollectionBatchStore(storageFile);

        store.upsertBatch(sampleBatch("u1-done", 1001L, 1000L,
                CollectionBatchStore.BatchStatus.COMPLETED));
        store.upsertBatch(sampleBatch("u1-fail", 1001L, 1100L,
                CollectionBatchStore.BatchStatus.FAILED));
        store.upsertBatch(sampleBatch("u2-interrupted", 2002L, 1200L,
                CollectionBatchStore.BatchStatus.INTERRUPTED));
        store.upsertBatch(sampleBatch("u0-unknown", 0L, 1300L,
                CollectionBatchStore.BatchStatus.PARTIAL_FAILED));

        assertEquals(2, store.listBatches(1001L).size());
        assertEquals(1, store.countActionableBatches(1001L));
        assertNull(store.getBatch("u2-interrupted", 1001L));

        assertEquals(1, store.listBatches(2002L).size());
        assertEquals(1, store.countActionableBatches(2002L));

        assertEquals(1, store.listBatches(0L).size());
        assertEquals(1, store.countActionableBatches(0L));

        // clearCompleted 仅清理指定账号的 COMPLETED 批次
        assertEquals(1, store.clearCompleted(1001L));
        assertEquals(1, store.listBatches(1001L).size());
        assertEquals("u1-fail", store.listBatches(1001L).get(0).batchId);
        assertEquals(1, store.listBatches(2002L).size());

        // clearAll 清空全部并删除文件
        store.clearAll();
        assertTrue(store.listAllBatches().isEmpty());
        assertFalse(storageFile.exists());
    }

    @Test
    public void batchStore_capsAt30AndEvictsOldestCompletedFirst() throws Exception {
        File storageFile = new File(tempFolder.getRoot(), CollectionBatchStore.FILE_NAME);
        CollectionBatchStore store = new CollectionBatchStore(storageFile);

        // 先写入 2 条很旧的未完成批次（应当被保留，优先淘汰较旧的已完成批次）
        store.upsertBatch(sampleBatch("old-interrupted", 1L, 10L,
                CollectionBatchStore.BatchStatus.INTERRUPTED));
        store.upsertBatch(sampleBatch("old-failed", 1L, 20L,
                CollectionBatchStore.BatchStatus.FAILED));

        // 再写入 33 条已完成批次
        for (int i = 0; i < 33; i++) {
            store.upsertBatch(sampleBatch("done-" + i, 1L, 100L + i,
                    CollectionBatchStore.BatchStatus.COMPLETED));
        }

        List<CollectionBatchStore.CollectionBatch> retained = store.listBatches(1L);
        assertEquals(CollectionBatchStore.MAX_BATCHES, retained.size());
        assertEquals("done-32", retained.get(0).batchId); // 最新在前
        assertNotNull("旧的 INTERRUPTED 批次应优先保留", store.getBatch("old-interrupted", 1L));
        assertNotNull("旧的 FAILED 批次应优先保留", store.getBatch("old-failed", 1L));
        assertNull("最旧的 COMPLETED 批次应被淘汰", store.getBatch("done-0", 1L));
        assertNull("较旧的 COMPLETED 批次应被淘汰", store.getBatch("done-4", 1L));
        assertNotNull("较新的 COMPLETED 批次应保留", store.getBatch("done-5", 1L));
    }

    // ------------------------------------------------------------------
    // 3. PlaylistManager 分片失败降级逐曲隔离 / 中止 / 重试幂等
    // ------------------------------------------------------------------

    @Test
    public void executeBatch_chunkFailureFallsBackToPerTrackIsolation() {
        List<CollectionBatchStore.PlaylistRef> targets = Collections.singletonList(
                new CollectionBatchStore.PlaylistRef(100L, "测试歌单"));
        Map<Long, String> names = new HashMap<>();
        names.put(1L, "已存在曲目");
        names.put(2L, "成功曲目");
        names.put(3L, "重复502曲目");
        names.put(4L, "无版权曲目");
        CollectionBatchStore.CollectionBatch initial = PlaylistManager.createInitialBatch(
                42L, "测试专辑", targets, Arrays.asList(1L, 2L, 3L, 4L), names, 1000L);

        List<List<Long>> calls = new ArrayList<>();
        PlaylistManager.WriteGateway gateway = new PlaylistManager.WriteGateway() {
            @Override
            public Set<Long> fetchExistingTrackIds(long playlistId, Http.CancelToken token) {
                return new HashSet<>(Collections.singletonList(1L));
            }

            @Override
            public MusicApiClient.AddTracksResult addTracks(long playlistId,
                                                            List<Long> trackIds,
                                                            Http.CancelToken token)
                    throws WikiException {
                calls.add(new ArrayList<>(trackIds));
                if (trackIds.size() > 1) {
                    throw new WikiException(WikiException.Kind.EMPTY, "分片批量提交失败");
                }
                long id = trackIds.get(0);
                if (id == 2L) {
                    return new MusicApiClient.AddTracksResult(1, 0);
                }
                if (id == 3L) {
                    return new MusicApiClient.AddTracksResult(0, 1);
                }
                throw new WikiException(WikiException.Kind.EMPTY, "曲目无版权限制");
            }

            @Override
            public void onTracksAdded(long playlistId, List<Long> trackIds) {
            }

            @Override
            public String describeError(WikiException error) {
                return error == null ? "error" : error.getMessage();
            }
        };

        List<CollectionBatchStore.BatchStatus> observedStatuses = new ArrayList<>();
        PlaylistManager.ExecutionResult result = PlaylistManager.executeBatch(
                initial, null, null, false, 10, gateway, new Http.CancelToken(), null,
                b -> observedStatuses.add(b.status));

        // 应先尝试 [2,3,4] 分片，失败后降级逐曲 [2], [3], [4]
        assertEquals(4, calls.size());
        assertEquals(Arrays.asList(2L, 3L, 4L), calls.get(0));
        assertEquals(Collections.singletonList(2L), calls.get(1));
        assertEquals(Collections.singletonList(3L), calls.get(2));
        assertEquals(Collections.singletonList(4L), calls.get(3));

        assertEquals(CollectionBatchStore.BatchStatus.PARTIAL_FAILED, result.batch.status);
        assertEquals(1, result.newlyAdded);
        assertEquals(2, result.newlyDuplicate); // track 1 去重跳过 + track 3 服务端 502
        assertEquals(1, result.newlyFailed);
        assertFalse(result.aborted);
        assertEquals("曲目无版权限制", result.firstError);
        assertEquals(CollectionBatchStore.BatchStatus.RUNNING, observedStatuses.get(0));
        assertEquals(CollectionBatchStore.BatchStatus.PARTIAL_FAILED,
                observedStatuses.get(observedStatuses.size() - 1));

        Map<Long, CollectionBatchStore.CollectionItem> byTrack = byTrackId(result.batch.items);
        assertEquals(CollectionBatchStore.ItemStatus.DUPLICATE, byTrack.get(1L).status);
        assertEquals(CollectionBatchStore.ItemStatus.ADDED, byTrack.get(2L).status);
        assertEquals(CollectionBatchStore.ItemStatus.DUPLICATE, byTrack.get(3L).status);
        assertEquals(CollectionBatchStore.ItemStatus.FAILED, byTrack.get(4L).status);
        assertEquals("曲目无版权限制", byTrack.get(4L).errorReason);
        assertEquals("无版权曲目", byTrack.get(4L).trackName);
    }

    @Test
    public void executeBatch_noCredentialOnChunkAbortsWithoutPerTrackFallback() {
        List<CollectionBatchStore.PlaylistRef> targets = Collections.singletonList(
                new CollectionBatchStore.PlaylistRef(100L, "测试歌单"));
        CollectionBatchStore.CollectionBatch initial = PlaylistManager.createInitialBatch(
                42L, "登录过期测试", targets, Arrays.asList(1L, 2L, 3L, 4L), null, 1000L);

        AtomicInteger addCalls = new AtomicInteger(0);
        PlaylistManager.WriteGateway gateway = new PlaylistManager.WriteGateway() {
            @Override
            public Set<Long> fetchExistingTrackIds(long playlistId, Http.CancelToken token) {
                return Collections.emptySet();
            }

            @Override
            public MusicApiClient.AddTracksResult addTracks(long playlistId,
                                                            List<Long> trackIds,
                                                            Http.CancelToken token)
                    throws WikiException {
                addCalls.incrementAndGet();
                throw new WikiException(WikiException.Kind.NO_CREDENTIAL, "登录态已失效");
            }

            @Override
            public void onTracksAdded(long playlistId, List<Long> trackIds) {
            }

            @Override
            public String describeError(WikiException error) {
                return error == null ? "error" : error.getMessage();
            }
        };

        // chunkSize=2 => 2 个分片；第一分片遇到 NO_CREDENTIAL 时绝不降级逐曲且立刻中止第二分片
        PlaylistManager.ExecutionResult result = PlaylistManager.executeBatch(
                initial, null, null, false, 2, gateway, new Http.CancelToken(), null, null);

        assertEquals("遇到 NO_CREDENTIAL 只允许调用 1 次，不得逐曲刷屏或继续后续分片",
                1, addCalls.get());
        assertTrue(result.aborted);
        assertEquals(2, result.newlyFailed);
        assertEquals(2, result.newlyAbortedPending);
        assertEquals(CollectionBatchStore.BatchStatus.INTERRUPTED, result.batch.status);
        assertTrue(result.batch.isResumable());
        Map<Long, CollectionBatchStore.CollectionItem> byTrack = byTrackId(result.batch.items);
        assertEquals(CollectionBatchStore.ItemStatus.FAILED, byTrack.get(1L).status);
        assertEquals(CollectionBatchStore.ItemStatus.FAILED, byTrack.get(2L).status);
        assertEquals(CollectionBatchStore.ItemStatus.PENDING, byTrack.get(3L).status);
        assertEquals(CollectionBatchStore.ItemStatus.PENDING, byTrack.get(4L).status);
    }

    @Test
    public void executeBatch_noCredentialDuringPerTrackFallbackAbortsImmediately() {
        List<CollectionBatchStore.PlaylistRef> targets = Collections.singletonList(
                new CollectionBatchStore.PlaylistRef(100L, "测试歌单"));
        CollectionBatchStore.CollectionBatch initial = PlaylistManager.createInitialBatch(
                42L, "降级途中过期", targets, Arrays.asList(1L, 2L, 3L, 4L), null, 1000L);

        List<List<Long>> calls = new ArrayList<>();
        PlaylistManager.WriteGateway gateway = new PlaylistManager.WriteGateway() {
            @Override
            public Set<Long> fetchExistingTrackIds(long playlistId, Http.CancelToken token) {
                return Collections.emptySet();
            }

            @Override
            public MusicApiClient.AddTracksResult addTracks(long playlistId,
                                                            List<Long> trackIds,
                                                            Http.CancelToken token)
                    throws WikiException {
                calls.add(new ArrayList<>(trackIds));
                if (trackIds.size() > 1) {
                    throw new WikiException(WikiException.Kind.EMPTY, "批量报错触发降级");
                }
                long id = trackIds.get(0);
                if (id == 1L) {
                    return new MusicApiClient.AddTracksResult(1, 0);
                }
                throw new WikiException(WikiException.Kind.NO_CREDENTIAL, "Cookie 失效");
            }

            @Override
            public void onTracksAdded(long playlistId, List<Long> trackIds) {
            }

            @Override
            public String describeError(WikiException error) {
                return error == null ? "error" : error.getMessage();
            }
        };

        PlaylistManager.ExecutionResult result = PlaylistManager.executeBatch(
                initial, null, null, false, 10, gateway, new Http.CancelToken(), null, null);

        // 调用顺序：[1,2,3,4] -> [1] 成功 -> [2] NO_CREDENTIAL 中止；[3] 与 [4] 不得发起请求
        assertEquals(3, calls.size());
        assertTrue(result.aborted);
        assertEquals(CollectionBatchStore.BatchStatus.INTERRUPTED, result.batch.status);
        Map<Long, CollectionBatchStore.CollectionItem> byTrack = byTrackId(result.batch.items);
        assertEquals(CollectionBatchStore.ItemStatus.ADDED, byTrack.get(1L).status);
        assertEquals(CollectionBatchStore.ItemStatus.FAILED, byTrack.get(2L).status);
        assertEquals(CollectionBatchStore.ItemStatus.PENDING, byTrack.get(3L).status);
        assertEquals(CollectionBatchStore.ItemStatus.PENDING, byTrack.get(4L).status);
        assertEquals(0, byTrack.get(3L).attemptCount);
        assertEquals(0, byTrack.get(4L).attemptCount);
    }

    @Test
    public void retryItemAndBatch_dedupsBeforeRetryAndIsIdempotentOnCompletedItems() {
        List<CollectionBatchStore.PlaylistRef> targets = Collections.singletonList(
                new CollectionBatchStore.PlaylistRef(200L, "重试歌单"));
        List<CollectionBatchStore.CollectionItem> items = Arrays.asList(
                new CollectionBatchStore.CollectionItem(200L, "重试歌单", 11L, "Track 11",
                        CollectionBatchStore.ItemStatus.ADDED, "", 1, 1000L),
                new CollectionBatchStore.CollectionItem(200L, "重试歌单", 12L, "Track 12",
                        CollectionBatchStore.ItemStatus.FAILED, "超时", 1, 1001L),
                new CollectionBatchStore.CollectionItem(200L, "重试歌单", 13L, "Track 13",
                        CollectionBatchStore.ItemStatus.PENDING, "", 0, 1002L)
        );
        CollectionBatchStore.CollectionBatch batch = new CollectionBatchStore.CollectionBatch(
                "retry-batch", 99L, "重试测试", 900L, 1002L,
                CollectionBatchStore.BatchStatus.INTERRUPTED, targets, items);

        AtomicInteger dedupCalls = new AtomicInteger(0);
        List<List<Long>> addCalls = new ArrayList<>();
        PlaylistManager.WriteGateway gateway = new PlaylistManager.WriteGateway() {
            @Override
            public Set<Long> fetchExistingTrackIds(long playlistId, Http.CancelToken token) {
                dedupCalls.incrementAndGet();
                // 假设服务端上 Track 12 实际已入库，Track 13 尚未入库
                return new HashSet<>(Arrays.asList(11L, 12L));
            }

            @Override
            public MusicApiClient.AddTracksResult addTracks(long playlistId,
                                                            List<Long> trackIds,
                                                            Http.CancelToken token) {
                addCalls.add(new ArrayList<>(trackIds));
                return new MusicApiClient.AddTracksResult(trackIds.size(), 0);
            }

            @Override
            public void onTracksAdded(long playlistId, List<Long> trackIds) {
            }

            @Override
            public String describeError(WikiException error) {
                return error == null ? "error" : error.getMessage();
            }
        };

        // 1) 幂等校验：对已 ADDED 的 Track 11 调用单曲重试，不发起任何网络请求
        PlaylistManager.ExecutionResult noop = PlaylistManager.executeBatch(
                batch, 200L, 11L, true, 10, gateway, new Http.CancelToken(), null, null);
        assertEquals(0, dedupCalls.get());
        assertTrue(addCalls.isEmpty());
        assertEquals(CollectionBatchStore.BatchStatus.INTERRUPTED, noop.batch.status);

        // 2) 单曲重试 Track 12：重试前强制去重命中 -> 直接标 DUPLICATE，不调用 addTracks
        PlaylistManager.ExecutionResult singleRetry = PlaylistManager.executeBatch(
                batch, 200L, 12L, true, 10, gateway, new Http.CancelToken(), null, null);
        assertEquals(1, dedupCalls.get());
        assertTrue(addCalls.isEmpty());
        Map<Long, CollectionBatchStore.CollectionItem> afterSingle =
                byTrackId(singleRetry.batch.items);
        assertEquals(CollectionBatchStore.ItemStatus.DUPLICATE, afterSingle.get(12L).status);
        assertEquals("", afterSingle.get(12L).errorReason);
        assertEquals(2, afterSingle.get(12L).attemptCount);
        assertEquals(CollectionBatchStore.BatchStatus.INTERRUPTED, singleRetry.batch.status);

        // 3) 整批继续：仅处理剩余 PENDING 的 Track 13 -> ADDED，整批流转为 COMPLETED
        PlaylistManager.ExecutionResult batchRetry = PlaylistManager.executeBatch(
                singleRetry.batch, null, null, true, 10, gateway, new Http.CancelToken(), null, null);
        assertEquals(2, dedupCalls.get());
        assertEquals(1, addCalls.size());
        assertEquals(Collections.singletonList(13L), addCalls.get(0));
        assertEquals(CollectionBatchStore.BatchStatus.COMPLETED, batchRetry.batch.status);
        assertFalse(batchRetry.batch.isResumable());
        Map<Long, CollectionBatchStore.CollectionItem> afterFull =
                byTrackId(batchRetry.batch.items);
        assertEquals(CollectionBatchStore.ItemStatus.ADDED, afterFull.get(13L).status);
        assertEquals(1, afterFull.get(13L).attemptCount);

        // 4) 再次整批重试已 COMPLETED 批次：完全幂等，0 次网络请求
        PlaylistManager.ExecutionResult doneNoop = PlaylistManager.executeBatch(
                batchRetry.batch, null, null, true, 10, gateway, new Http.CancelToken(), null, null);
        assertEquals(2, dedupCalls.get());
        assertEquals(1, addCalls.size());
        assertEquals(CollectionBatchStore.BatchStatus.COMPLETED, doneNoop.batch.status);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static CollectionBatchStore.CollectionBatch sampleBatch(
            String id, long userId, long updatedAt, CollectionBatchStore.BatchStatus status) {
        CollectionBatchStore.ItemStatus itemStatus;
        if (status == CollectionBatchStore.BatchStatus.COMPLETED) {
            itemStatus = CollectionBatchStore.ItemStatus.ADDED;
        } else if (status == CollectionBatchStore.BatchStatus.FAILED
                || status == CollectionBatchStore.BatchStatus.PARTIAL_FAILED) {
            itemStatus = CollectionBatchStore.ItemStatus.FAILED;
        } else {
            itemStatus = CollectionBatchStore.ItemStatus.PENDING;
        }
        return new CollectionBatchStore.CollectionBatch(
                id,
                userId,
                "目标-" + id,
                updatedAt - 10L,
                updatedAt,
                status,
                Collections.singletonList(new CollectionBatchStore.PlaylistRef(1L, "歌单")),
                Collections.singletonList(new CollectionBatchStore.CollectionItem(
                        1L, "歌单", 100L, "曲目 #100", itemStatus,
                        itemStatus == CollectionBatchStore.ItemStatus.FAILED ? "测试错误" : "",
                        1, updatedAt))
        );
    }

    private static Map<Long, CollectionBatchStore.CollectionItem> byTrackId(
            List<CollectionBatchStore.CollectionItem> items) {
        Map<Long, CollectionBatchStore.CollectionItem> map = new HashMap<>();
        for (CollectionBatchStore.CollectionItem item : items) {
            map.put(item.trackId, item);
        }
        return map;
    }
}
