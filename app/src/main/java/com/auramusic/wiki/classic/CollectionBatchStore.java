package com.auramusic.wiki.classic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 批量收藏队列与执行记录的持久化存储（双 UI 共享）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>原子写入应用私有目录 {@code filesDir/collection_batches_v1.json}（写 {@code .tmp} 后替换），
 *       避免写入途中进程被杀导致文件半截损坏；</li>
 *   <li>按账号 {@code userId} 隔离查询与清理，退出登录 / 切号时随 {@link SessionManager#clearAccountData} 清空；</li>
 *   <li>进程冷启动首次读取时，将遗留的 {@code RUNNING / PENDING} 批次自动归一化为
 *       {@code INTERRUPTED}（待继续）并落盘，绝不静默发起网络写入；</li>
 *   <li>最多保留 {@value #MAX_BATCHES} 条批次（按 {@code updatedAt} 倒序，超限时优先淘汰最旧已完成批次）；</li>
 *   <li>绝不保存任何 Cookie / Token / 凭据字段。</li>
 * </ul>
 */
public final class CollectionBatchStore {

    private static final String TAG = "CollectionBatchStore";

    public static final String FILE_NAME = "collection_batches_v1.json";
    public static final int MAX_BATCHES = 30;
    public static final int SCHEMA_VERSION = 1;

    public enum BatchStatus {
        PENDING,
        RUNNING,
        INTERRUPTED,
        COMPLETED,
        PARTIAL_FAILED,
        FAILED;

        @NonNull
        static BatchStatus fromName(@Nullable String raw) {
            if (raw == null || raw.trim().isEmpty()) {
                return FAILED;
            }
            try {
                return BatchStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return FAILED;
            }
        }
    }

    public enum ItemStatus {
        PENDING,
        ADDED,
        DUPLICATE,
        FAILED;

        @NonNull
        static ItemStatus fromName(@Nullable String raw) {
            if (raw == null || raw.trim().isEmpty()) {
                return PENDING;
            }
            try {
                return ItemStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return PENDING;
            }
        }
    }

    public static final class PlaylistRef {
        public final long id;
        @NonNull
        public final String name;

        public PlaylistRef(long id, @Nullable String name) {
            this.id = Math.max(0L, id);
            this.name = name == null ? "" : name.trim();
        }

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", id);
                obj.put("name", name);
            } catch (Exception ignored) {
                // 基础类型与非空字符串不会抛错
            }
            return obj;
        }

        @Nullable
        static PlaylistRef fromJson(@Nullable JSONObject obj) {
            if (obj == null) {
                return null;
            }
            long id = obj.optLong("id", 0L);
            if (id <= 0L) {
                return null;
            }
            return new PlaylistRef(id, obj.optString("name", ""));
        }
    }

    public static final class CollectionItem {
        public final long playlistId;
        @NonNull
        public final String playlistName;
        public final long trackId;
        @NonNull
        public final String trackName;
        @NonNull
        public final ItemStatus status;
        @NonNull
        public final String errorReason;
        public final int attemptCount;
        public final long updatedAt;

        public CollectionItem(long playlistId,
                              @Nullable String playlistName,
                              long trackId,
                              @Nullable String trackName,
                              @Nullable ItemStatus status,
                              @Nullable String errorReason,
                              int attemptCount,
                              long updatedAt) {
            this.playlistId = Math.max(0L, playlistId);
            this.playlistName = playlistName == null ? "" : playlistName.trim();
            this.trackId = Math.max(0L, trackId);
            this.trackName = trackName == null ? "" : trackName.trim();
            this.status = status == null ? ItemStatus.PENDING : status;
            this.errorReason = errorReason == null ? "" : errorReason.trim();
            this.attemptCount = Math.max(0, attemptCount);
            this.updatedAt = Math.max(0L, updatedAt);
        }

        public boolean isRetryable() {
            return status == ItemStatus.FAILED || status == ItemStatus.PENDING;
        }

        @NonNull
        public CollectionItem withOutcome(@NonNull ItemStatus nextStatus,
                                          @Nullable String nextErrorReason,
                                          int nextAttemptCount,
                                          long nextUpdatedAt) {
            return new CollectionItem(
                    playlistId,
                    playlistName,
                    trackId,
                    trackName,
                    nextStatus,
                    nextErrorReason,
                    nextAttemptCount,
                    nextUpdatedAt
            );
        }

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("playlistId", playlistId);
                obj.put("playlistName", playlistName);
                obj.put("trackId", trackId);
                obj.put("trackName", trackName);
                obj.put("status", status.name());
                obj.put("errorReason", errorReason);
                obj.put("attemptCount", attemptCount);
                obj.put("updatedAt", updatedAt);
            } catch (Exception ignored) {
                // 基础类型与非空字符串不会抛错
            }
            return obj;
        }

        @Nullable
        static CollectionItem fromJson(@Nullable JSONObject obj) {
            if (obj == null) {
                return null;
            }
            long playlistId = obj.optLong("playlistId", 0L);
            long trackId = obj.optLong("trackId", 0L);
            if (playlistId <= 0L || trackId <= 0L) {
                return null;
            }
            return new CollectionItem(
                    playlistId,
                    obj.optString("playlistName", ""),
                    trackId,
                    obj.optString("trackName", ""),
                    ItemStatus.fromName(obj.optString("status", ItemStatus.PENDING.name())),
                    obj.optString("errorReason", ""),
                    obj.optInt("attemptCount", 0),
                    obj.optLong("updatedAt", 0L)
            );
        }
    }

    public static final class CollectionBatch {
        @NonNull
        public final String batchId;
        public final long userId;
        @NonNull
        public final String targetName;
        public final long createdAt;
        public final long updatedAt;
        @NonNull
        public final BatchStatus status;
        @NonNull
        public final List<PlaylistRef> targets;
        @NonNull
        public final List<CollectionItem> items;

        public CollectionBatch(@Nullable String batchId,
                               long userId,
                               @Nullable String targetName,
                               long createdAt,
                               long updatedAt,
                               @Nullable BatchStatus status,
                               @Nullable List<PlaylistRef> targets,
                               @Nullable List<CollectionItem> items) {
            String cleanId = batchId == null ? "" : batchId.trim();
            this.batchId = cleanId.isEmpty() ? UUID.randomUUID().toString() : cleanId;
            this.userId = Math.max(0L, userId);
            this.targetName = targetName == null ? "" : targetName.trim();
            this.createdAt = Math.max(0L, createdAt);
            this.updatedAt = Math.max(0L, updatedAt);
            this.status = status == null ? BatchStatus.PENDING : status;
            this.targets = targets == null
                    ? Collections.<PlaylistRef>emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(targets));
            this.items = items == null
                    ? Collections.<CollectionItem>emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(items));
        }

        public int totalCount() {
            return items.size();
        }

        public int addedCount() {
            int count = 0;
            for (CollectionItem item : items) {
                if (item.status == ItemStatus.ADDED) {
                    count++;
                }
            }
            return count;
        }

        public int duplicateCount() {
            int count = 0;
            for (CollectionItem item : items) {
                if (item.status == ItemStatus.DUPLICATE) {
                    count++;
                }
            }
            return count;
        }

        public int failedCount() {
            int count = 0;
            for (CollectionItem item : items) {
                if (item.status == ItemStatus.FAILED) {
                    count++;
                }
            }
            return count;
        }

        public int pendingCount() {
            int count = 0;
            for (CollectionItem item : items) {
                if (item.status == ItemStatus.PENDING) {
                    count++;
                }
            }
            return count;
        }

        public int doneCount() {
            return addedCount() + duplicateCount();
        }

        public boolean isResumable() {
            return status == BatchStatus.INTERRUPTED
                    || status == BatchStatus.PARTIAL_FAILED
                    || status == BatchStatus.FAILED;
        }

        @NonNull
        public CollectionBatch withStatusAndItems(@NonNull BatchStatus nextStatus,
                                                  @NonNull List<CollectionItem> nextItems,
                                                  long nextUpdatedAt) {
            return new CollectionBatch(
                    batchId,
                    userId,
                    targetName,
                    createdAt,
                    Math.max(updatedAt, nextUpdatedAt),
                    nextStatus,
                    targets,
                    nextItems
            );
        }

        @NonNull
        public CollectionBatch withStatus(@NonNull BatchStatus nextStatus, long nextUpdatedAt) {
            return new CollectionBatch(
                    batchId,
                    userId,
                    targetName,
                    createdAt,
                    nextUpdatedAt,
                    nextStatus,
                    targets,
                    items
            );
        }

        @NonNull
        public static BatchStatus computeTerminalStatus(@Nullable List<CollectionItem> items) {
            if (items == null || items.isEmpty()) {
                return BatchStatus.COMPLETED;
            }
            int added = 0;
            int duplicate = 0;
            int failed = 0;
            int pending = 0;
            for (CollectionItem item : items) {
                if (item == null) {
                    continue;
                }
                switch (item.status) {
                    case ADDED:
                        added++;
                        break;
                    case DUPLICATE:
                        duplicate++;
                        break;
                    case FAILED:
                        failed++;
                        break;
                    case PENDING:
                    default:
                        pending++;
                        break;
                }
            }
            if (pending > 0) {
                return BatchStatus.INTERRUPTED;
            }
            if (failed == 0) {
                return BatchStatus.COMPLETED;
            }
            if (added > 0 || duplicate > 0) {
                return BatchStatus.PARTIAL_FAILED;
            }
            return BatchStatus.FAILED;
        }

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("batchId", batchId);
                obj.put("userId", userId);
                obj.put("targetName", targetName);
                obj.put("createdAt", createdAt);
                obj.put("updatedAt", updatedAt);
                obj.put("status", status.name());
                JSONArray targetArr = new JSONArray();
                for (PlaylistRef ref : targets) {
                    targetArr.put(ref.toJson());
                }
                obj.put("targets", targetArr);
                JSONArray itemArr = new JSONArray();
                for (CollectionItem item : items) {
                    itemArr.put(item.toJson());
                }
                obj.put("items", itemArr);
            } catch (Exception ignored) {
                // 基础类型与非空字符串不会抛错
            }
            return obj;
        }

        @Nullable
        static CollectionBatch fromJson(@Nullable JSONObject obj) {
            if (obj == null) {
                return null;
            }
            String batchId = obj.optString("batchId", "").trim();
            if (batchId.isEmpty()) {
                return null;
            }
            List<PlaylistRef> targets = new ArrayList<>();
            JSONArray targetArr = obj.optJSONArray("targets");
            if (targetArr != null) {
                for (int i = 0; i < targetArr.length(); i++) {
                    PlaylistRef ref = PlaylistRef.fromJson(targetArr.optJSONObject(i));
                    if (ref != null) {
                        targets.add(ref);
                    }
                }
            }
            List<CollectionItem> items = new ArrayList<>();
            JSONArray itemArr = obj.optJSONArray("items");
            if (itemArr != null) {
                for (int i = 0; i < itemArr.length(); i++) {
                    CollectionItem item = CollectionItem.fromJson(itemArr.optJSONObject(i));
                    if (item != null) {
                        items.add(item);
                    }
                }
            }
            return new CollectionBatch(
                    batchId,
                    obj.optLong("userId", 0L),
                    obj.optString("targetName", ""),
                    obj.optLong("createdAt", 0L),
                    obj.optLong("updatedAt", 0L),
                    BatchStatus.fromName(obj.optString("status", BatchStatus.FAILED.name())),
                    targets,
                    items
            );
        }
    }

    /** 批次列表变化监听（主线程回调，供设置页摘要与队列抽屉即时刷新）。 */
    public interface Listener {
        void onBatchesChanged();
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    @Nullable
    private static volatile Handler mainHandler;

    @Nullable
    private static CollectionBatchStore defaultStore;

    private static final Comparator<CollectionBatch> NEWEST_FIRST = (a, b) -> {
        int cmp = Long.compare(b.updatedAt, a.updatedAt);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Long.compare(b.createdAt, a.createdAt);
        if (cmp != 0) {
            return cmp;
        }
        return b.batchId.compareTo(a.batchId);
    };

    private final File storageFile;
    private final boolean notifyGlobalListeners;
    private boolean loaded;
    private final List<CollectionBatch> cache = new ArrayList<>();

    /** 纯 File 构造器（供纯 JVM 单测与自定义路径测试使用，不依赖 Android Context）。 */
    public CollectionBatchStore(@NonNull File storageFile) {
        this(storageFile, false);
    }

    private CollectionBatchStore(@NonNull File storageFile, boolean notifyGlobalListeners) {
        this.storageFile = storageFile;
        this.notifyGlobalListeners = notifyGlobalListeners;
    }

    // ------------------------------------------------------------------
    // 静态入口（双 UI 与 PlaylistManager / SessionManager 共用）
    // ------------------------------------------------------------------

    public static void addListener(@Nullable Listener listener) {
        if (listener != null && !LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(@Nullable Listener listener) {
        LISTENERS.remove(listener);
    }

    @NonNull
    private static synchronized CollectionBatchStore forContext(@NonNull Context context) {
        Context app = context.getApplicationContext();
        File target = new File(app.getFilesDir(), FILE_NAME);
        if (defaultStore == null || !defaultStore.storageFile.equals(target)) {
            defaultStore = new CollectionBatchStore(target, true);
        }
        return defaultStore;
    }

    @NonNull
    public static List<CollectionBatch> listBatches(@NonNull Context context) {
        return listBatches(context, SessionManager.userId(context));
    }

    @NonNull
    public static List<CollectionBatch> listBatches(@NonNull Context context, long userId) {
        return forContext(context).listBatches(userId);
    }

    @Nullable
    public static CollectionBatch getBatch(@NonNull Context context, @Nullable String batchId) {
        return getBatch(context, batchId, SessionManager.userId(context));
    }

    @Nullable
    public static CollectionBatch getBatch(@NonNull Context context,
                                           @Nullable String batchId,
                                           long userId) {
        return forContext(context).getBatch(batchId, userId);
    }

    /** 统计当前账号下待继续或失败的批次数量（INTERRUPTED / PARTIAL_FAILED / FAILED）。 */
    public static int countActionableBatches(@NonNull Context context) {
        return countActionableBatches(context, SessionManager.userId(context));
    }

    public static int countActionableBatches(@NonNull Context context, long userId) {
        return forContext(context).countActionableBatches(userId);
    }

    public static void saveBatch(@NonNull Context context, @NonNull CollectionBatch batch) {
        forContext(context).upsertBatch(batch);
    }

    public static boolean deleteBatch(@NonNull Context context, @Nullable String batchId) {
        return forContext(context).deleteBatch(batchId);
    }

    public static int clearCompleted(@NonNull Context context) {
        return clearCompleted(context, SessionManager.userId(context));
    }

    public static int clearCompleted(@NonNull Context context, long userId) {
        return forContext(context).clearCompleted(userId);
    }

    /** 清空持久化文件与内存缓存并通知监听者（退出登录 / 切换账号调用）。 */
    public static void clearAll(@NonNull Context context) {
        forContext(context).clearAll();
    }

    // ------------------------------------------------------------------
    // 实例方法（纯 JVM 友好，所有持久化与状态机逻辑集中于此）
    // ------------------------------------------------------------------

    @NonNull
    public synchronized List<CollectionBatch> listBatches(long userId) {
        ensureLoadedLocked();
        long targetUid = Math.max(0L, userId);
        List<CollectionBatch> out = new ArrayList<>();
        for (CollectionBatch batch : cache) {
            if (batch.userId == targetUid) {
                out.add(batch);
            }
        }
        return Collections.unmodifiableList(out);
    }

    @NonNull
    public synchronized List<CollectionBatch> listAllBatches() {
        ensureLoadedLocked();
        return Collections.unmodifiableList(new ArrayList<>(cache));
    }

    @Nullable
    public synchronized CollectionBatch getBatch(@Nullable String batchId) {
        if (batchId == null || batchId.trim().isEmpty()) {
            return null;
        }
        ensureLoadedLocked();
        String key = batchId.trim();
        for (CollectionBatch batch : cache) {
            if (key.equals(batch.batchId)) {
                return batch;
            }
        }
        return null;
    }

    @Nullable
    public synchronized CollectionBatch getBatch(@Nullable String batchId, long userId) {
        CollectionBatch found = getBatch(batchId);
        if (found == null) {
            return null;
        }
        return found.userId == Math.max(0L, userId) ? found : null;
    }

    public synchronized int countActionableBatches(long userId) {
        ensureLoadedLocked();
        long targetUid = Math.max(0L, userId);
        int count = 0;
        for (CollectionBatch batch : cache) {
            if (batch.userId == targetUid && batch.isResumable()) {
                count++;
            }
        }
        return count;
    }

    public synchronized void upsertBatch(@NonNull CollectionBatch batch) {
        ensureLoadedLocked();
        for (int i = cache.size() - 1; i >= 0; i--) {
            if (batch.batchId.equals(cache.get(i).batchId)) {
                cache.remove(i);
            }
        }
        cache.add(0, batch);
        sortAndTrimLocked();
        persistLocked();
        dispatchChanged();
    }

    public synchronized boolean deleteBatch(@Nullable String batchId) {
        if (batchId == null || batchId.trim().isEmpty()) {
            return false;
        }
        ensureLoadedLocked();
        String key = batchId.trim();
        boolean removed = false;
        for (int i = cache.size() - 1; i >= 0; i--) {
            if (key.equals(cache.get(i).batchId)) {
                cache.remove(i);
                removed = true;
            }
        }
        if (removed) {
            persistLocked();
            dispatchChanged();
        }
        return removed;
    }

    public synchronized int clearCompleted(long userId) {
        ensureLoadedLocked();
        long targetUid = Math.max(0L, userId);
        int removed = 0;
        for (int i = cache.size() - 1; i >= 0; i--) {
            CollectionBatch batch = cache.get(i);
            if (batch.userId == targetUid && batch.status == BatchStatus.COMPLETED) {
                cache.remove(i);
                removed++;
            }
        }
        if (removed > 0) {
            persistLocked();
            dispatchChanged();
        }
        return removed;
    }

    public synchronized void clearAll() {
        cache.clear();
        loaded = true;
        deleteQuietly(storageFile);
        deleteQuietly(tempFile());
        dispatchChanged();
    }

    // ------------------------------------------------------------------
    // 内部加载、冷启动归一化、上限裁剪与原子持久化
    // ------------------------------------------------------------------

    private void ensureLoadedLocked() {
        if (loaded) {
            return;
        }
        loaded = true;
        cache.clear();
        if (!storageFile.exists() || !storageFile.isFile()) {
            return;
        }
        boolean mutated = false;
        try {
            String raw = readUtf8(storageFile);
            if (raw.trim().isEmpty()) {
                return;
            }
            JSONObject root = new JSONObject(raw);
            JSONArray array = root.optJSONArray("batches");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    CollectionBatch batch = CollectionBatch.fromJson(array.optJSONObject(i));
                    if (batch == null) {
                        mutated = true;
                        continue;
                    }
                    // 进程被杀恢复：冷启动首次读取时，遗留的 RUNNING / PENDING 一律归一化为 INTERRUPTED，
                    // 严禁在重启后静默发起网络写入。
                    if (batch.status == BatchStatus.RUNNING || batch.status == BatchStatus.PENDING) {
                        batch = batch.withStatus(BatchStatus.INTERRUPTED, batch.updatedAt);
                        mutated = true;
                    }
                    cache.add(batch);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "批量收藏记录读取失败，按空记录兜底：" + e.getMessage());
            cache.clear();
            return;
        }
        int beforeTrim = cache.size();
        sortAndTrimLocked();
        if (cache.size() != beforeTrim) {
            mutated = true;
        }
        if (mutated) {
            persistLocked();
        }
    }

    private void sortAndTrimLocked() {
        Collections.sort(cache, NEWEST_FIRST);
        while (cache.size() > MAX_BATCHES) {
            int evictIndex = -1;
            for (int i = cache.size() - 1; i >= 0; i--) {
                if (cache.get(i).status == BatchStatus.COMPLETED) {
                    evictIndex = i;
                    break;
                }
            }
            if (evictIndex >= 0) {
                cache.remove(evictIndex);
            } else {
                cache.remove(cache.size() - 1);
            }
        }
    }

    private void persistLocked() {
        JSONObject root = new JSONObject();
        JSONArray array = new JSONArray();
        for (CollectionBatch batch : cache) {
            array.put(batch.toJson());
        }
        try {
            root.put("schemaVersion", SCHEMA_VERSION);
            root.put("batches", array);
        } catch (Exception ignored) {
            return;
        }
        byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
        File parent = storageFile.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        File tmp = tempFile();
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(tmp, false);
            fos.write(bytes);
            fos.flush();
            try {
                fos.getFD().sync();
            } catch (IOException ignored) {
                // 部分文件系统不支持 fsync，忽略即可
            }
            fos.close();
            fos = null;
            atomicReplace(tmp, storageFile);
        } catch (IOException e) {
            Log.w(TAG, "批量收藏记录持久化失败：" + e.getMessage());
            deleteQuietly(tmp);
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private File tempFile() {
        File parent = storageFile.getParentFile();
        String tmpName = storageFile.getName() + ".tmp";
        return parent == null ? new File(tmpName) : new File(parent, tmpName);
    }

    private static void atomicReplace(@NonNull File tmp, @NonNull File target) throws IOException {
        try {
            Files.move(tmp.toPath(), target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            return;
        } catch (IOException ignored) {
            // 跨挂载点或文件系统不支持 ATOMIC_MOVE 时退回 REPLACE_EXISTING
        }
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return;
        } catch (IOException ignored) {
            // 退回 File.renameTo
        }
        if (target.exists() && !target.delete()) {
            throw new IOException("无法替换目标文件：" + target.getName());
        }
        if (!tmp.renameTo(target)) {
            throw new IOException("无法重命名临时文件：" + tmp.getName());
        }
    }

    @NonNull
    private static String readUtf8(@NonNull File file) throws IOException {
        FileInputStream fis = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            try {
                fis.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void deleteQuietly(@Nullable File file) {
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    private void dispatchChanged() {
        if (!notifyGlobalListeners || LISTENERS.isEmpty()) {
            return;
        }
        Runnable task = () -> {
            for (Listener listener : LISTENERS) {
                try {
                    listener.onBatchesChanged();
                } catch (Exception ignored) {
                    // 单个页面刷新异常不影响其它监听者
                }
            }
        };
        Looper mainLooper = Looper.getMainLooper();
        if (mainLooper == null) {
            task.run();
            return;
        }
        if (Looper.myLooper() == mainLooper) {
            task.run();
            return;
        }
        Handler handler = mainHandler;
        if (handler == null) {
            handler = new Handler(mainLooper);
            mainHandler = handler;
        }
        handler.post(task);
    }
}
