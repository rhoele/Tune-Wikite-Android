package com.auramusic.wiki.classic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 专辑贡献目标解析器（双 UI 共用）。
 *
 * <p>解决网易云「补充专辑（101）」在刚审核通过或部分通过时，列表接口的 {@code bizId}
 * 仍滞留为艺人 ID（尚未回填新建专辑 ID）导致音频预览失败、外链与 App 跳转仍落到艺人页的问题：
 * <ol>
 *   <li>优先读取内存缓存与条目已解析的 {@link Contribution#resolvedAlbumId}；</li>
 *   <li>当 {@code bizId} 与 {@link Contribution#artistId} 不同时，先直连验证 {@code /api/v1/album/{id}}；</li>
 *   <li>若 {@code bizId} 实为艺人 ID 或专辑接口未命中，自动检索该艺人近期专辑列表
 *       （{@code /api/artist/albums/{artistId}}）按专辑名精准匹配；</li>
 *   <li>仍未命中时回落专辑搜索（{@code /api/cloudsearch/pc} type=10）按「专辑名 + 艺人名」严格校验；</li>
 *   <li>匹配成功后立即缓存并回写到 {@link Contribution#resolvedAlbumId}，后续试听、加歌单、
 *       评论、复制链接与跳转网易云 App 全部零延迟直达真实专辑。</li>
 * </ol>
 */
final class AlbumTargetResolver {

    interface AlbumIdCallback {
        void onResult(long albumId);
    }

    private static final Map<String, Long> CACHE = new ConcurrentHashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "album-target-resolve");
        thread.setDaemon(true);
        return thread;
    });

    private AlbumTargetResolver() {
    }

    /** 仅用于单元测试清理静态缓存。 */
    static void clearCacheForTest() {
        CACHE.clear();
    }

    /** 写入一条已确认的专辑 ID 缓存。 */
    static void remember(@Nullable Contribution item, long albumId) {
        if (item == null || albumId <= 0L) {
            return;
        }
        item.resolvedAlbumId = albumId;
        String key = item.stableKey();
        if (key != null && !key.isEmpty()) {
            CACHE.put(key, albumId);
        }
    }

    /**
     * 同步读取条目当前已知的真实专辑 ID；未确认（例如刚通过的补充专辑 bizId 仍等于艺人 ID）返回 0。
     */
    static long cachedAlbumId(@Nullable Contribution item) {
        if (item == null) {
            return 0L;
        }
        if (item.resolvedAlbumId > 0L) {
            return item.resolvedAlbumId;
        }
        String key = item.stableKey();
        if (key != null && !key.isEmpty()) {
            Long cached = CACHE.get(key);
            if (cached != null && cached > 0L) {
                item.resolvedAlbumId = cached;
                return cached;
            }
        }
        long bizId = WikiIdParser.parse(item.targetId);
        if (bizId <= 0L) {
            return 0L;
        }
        int route = item.routeType();
        if (route == NetEaseWikiClient.TYPE_ALBUM) {
            return bizId;
        }
        if (route == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT && isResolvableSupplementStatus(item.status)) {
            if (item.artistId > 0L && bizId == item.artistId) {
                return 0L;
            }
            return bizId;
        }
        return 0L;
    }

    /** 补充专辑是否处于可尝试定位真实专辑的审核态（审核通过或部分通过）。 */
    static boolean isResolvableSupplementStatus(int status) {
        return status == Contribution.STATUS_APPROVED || status == Contribution.STATUS_PARTIAL;
    }

    /**
     * 该条目在跳转外链 / App 或复制链接前，是否需要异步核验并补全真实专辑 ID。
     */
    static boolean needsAsyncAlbumLookup(@Nullable Contribution item) {
        if (item == null) {
            return false;
        }
        if (item.routeType() != NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT) {
            return false;
        }
        if (!isResolvableSupplementStatus(item.status)) {
            return false;
        }
        if (item.resolvedAlbumId > 0L) {
            return false;
        }
        String key = item.stableKey();
        if (key != null && CACHE.containsKey(key)) {
            return false;
        }
        long bizId = WikiIdParser.parse(item.targetId);
        // 1) bizId 直接等于 artistId，或 2) 无 artistId 可比对时，刚通过的补充专辑都可能仍挂着艺人 ID
        return bizId <= 0L || item.artistId <= 0L || bizId == item.artistId;
    }

    /** 后台静默解析专辑 ID（用于打开表单抽屉时预热缓存，不打扰用户）。 */
    static void prefetchAlbumIdAsync(Context context, @Nullable Contribution item,
                                     @Nullable AlbumIdCallback callback) {
        if (context == null || item == null || !needsAsyncAlbumLookup(item)) {
            if (callback != null) {
                long existing = cachedAlbumId(item);
                MAIN.post(() -> callback.onResult(existing));
            }
            return;
        }
        final Context app = context.getApplicationContext();
        IO.execute(() -> {
            long id = resolveAlbumId(app, item, new Http.CancelToken());
            if (callback != null) {
                MAIN.post(() -> callback.onResult(id));
            }
        });
    }

    /**
     * 同步解析（阻塞当前后台线程）条目的真实专辑 ID；无法解析时返回 0。
     */
    static long resolveAlbumId(Context context, @Nullable Contribution item,
                               Http.CancelToken token) {
        if (context == null || item == null) {
            return 0L;
        }
        if (item.resolvedAlbumId > 0L) {
            return item.resolvedAlbumId;
        }
        String key = item.stableKey();
        if (key != null && !key.isEmpty()) {
            Long cached = CACHE.get(key);
            if (cached != null && cached > 0L) {
                item.resolvedAlbumId = cached;
                return cached;
            }
        }
        long bizId = WikiIdParser.parse(item.targetId);
        boolean bizLooksLikeArtist = item.artistId > 0L && bizId == item.artistId;

        // 1) 若 bizId 不像艺人 ID，先用专辑详情端点验证它是否确实对应目标专辑
        if (bizId > 0L && !bizLooksLikeArtist) {
            try {
                MusicApiClient.AlbumDetail detail = MusicApiClient.fetchAlbum(context, bizId, token);
                if (detail != null && detail.id > 0L) {
                    remember(item, detail.id);
                    return detail.id;
                }
            } catch (Exception ignored) {
                // 继续走艺人专辑列表与搜索匹配
            }
        }

        // 2) 通过艺人近期专辑列表匹配（刚审核通过的专辑通常排在艺人最新专辑前列）
        long artistCandidate = item.artistId > 0L ? item.artistId : bizId;
        String targetName = item.displayName();
        String targetArtist = item.displayArtist();
        if (artistCandidate > 0L && !targetName.isEmpty()) {
            try {
                List<MusicApiClient.AlbumBrief> albums = MusicApiClient.fetchArtistAlbums(
                        context, artistCandidate, 50, token);
                long matched = matchBestAlbum(albums, targetName, targetArtist, true);
                if (matched > 0L) {
                    remember(item, matched);
                    return matched;
                }
            } catch (Exception ignored) {
                // 继续走全库搜索兜底
            }
        }

        // 3) 搜索接口兜底（严格校验专辑名与艺人名）
        if (!targetName.isEmpty()) {
            try {
                String query = targetArtist.isEmpty() ? targetName : (targetName + " " + targetArtist);
                List<MusicApiClient.AlbumBrief> searched = MusicApiClient.searchAlbums(
                        context, query, 15, token);
                long matched = matchBestAlbum(searched, targetName, targetArtist, false);
                if (matched > 0L) {
                    remember(item, matched);
                    return matched;
                }
            } catch (Exception ignored) {
                // 全部通道未命中
            }
        }
        return 0L;
    }

    /**
     * 解析并拉取专辑完整曲目列表（音频预览、专辑加入歌单、专辑单曲评论共用）。
     * 当 `bizId` 实为艺人 ID 或尚未回填时，自动寻找刚入库的真实专辑并拉取曲目。
     */
    static MusicApiClient.AlbumDetail resolveAlbumDetail(Context context, @Nullable Contribution item,
                                                         Http.CancelToken token)
            throws WikiException {
        if (context == null || item == null) {
            throw new WikiException(WikiException.Kind.EMPTY, "未找到对应的专辑记录");
        }
        WikiException primaryError = null;
        long directId = cachedAlbumId(item);
        if (directId > 0L) {
            try {
                MusicApiClient.AlbumDetail detail = MusicApiClient.fetchAlbum(context, directId, token);
                if (detail != null && !detail.tracks.isEmpty()) {
                    remember(item, detail.id);
                    return detail;
                }
            } catch (WikiException e) {
                if (e.getKind() == WikiException.Kind.NO_CREDENTIAL) {
                    throw e;
                }
                primaryError = e;
            }
        }

        // 直连未取到（常见于刚通过的补充专辑 bizId 仍为艺人 ID，或原专辑 ID 变更），尝试自动定位新专辑
        long resolvedId = resolveAlbumId(context, item, token);
        if (resolvedId > 0L && resolvedId != directId) {
            MusicApiClient.AlbumDetail detail = MusicApiClient.fetchAlbum(context, resolvedId, token);
            if (detail != null && !detail.tracks.isEmpty()) {
                remember(item, detail.id);
                return detail;
            }
        }

        if (item.routeType() == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                && isResolvableSupplementStatus(item.status)) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    "该补充专辑刚审核通过，网易云曲库暂未同步完成或未检索到对应曲目，请稍后再试");
        }
        if (primaryError != null) {
            throw primaryError;
        }
        throw new WikiException(WikiException.Kind.EMPTY,
                "未能在网易云曲库找到该专辑的曲目信息（可能尚未同步或已下架）");
    }

    /**
     * 纯函数：从候选专辑列表挑选与目标专辑名（及艺人名）最匹配的专辑 ID。
     *
     * @param sameArtistList true 表示候选列表已限定为同一艺人的作品，可放宽艺人名校验
     */
    static long matchBestAlbum(@Nullable List<MusicApiClient.AlbumBrief> candidates,
                               @Nullable String targetName,
                               @Nullable String targetArtist,
                               boolean sameArtistList) {
        if (candidates == null || candidates.isEmpty() || targetName == null) {
            return 0L;
        }
        String rawTarget = targetName.trim();
        String normTarget = normalizeTitle(rawTarget);
        if (normTarget.isEmpty()) {
            return 0L;
        }
        String normArtist = normalizeTitle(targetArtist == null ? "" : targetArtist);

        long bestId = 0L;
        int bestScore = 0;
        for (MusicApiClient.AlbumBrief brief : candidates) {
            if (brief == null || brief.id <= 0L) {
                continue;
            }
            String rawCand = brief.name == null ? "" : brief.name.trim();
            String normCand = normalizeTitle(rawCand);
            if (normCand.isEmpty()) {
                continue;
            }
            int nameScore = 0;
            if (rawCand.equalsIgnoreCase(rawTarget)) {
                nameScore = 100;
            } else if (normCand.equals(normTarget)) {
                nameScore = 90;
            } else if (sameArtistList
                    && normTarget.length() >= 3
                    && (normCand.contains(normTarget) || normTarget.contains(normCand))) {
                nameScore = 70;
            }
            if (nameScore == 0) {
                continue;
            }

            boolean artistMatched = sameArtistList;
            if (!sameArtistList) {
                if (normArtist.isEmpty()) {
                    artistMatched = nameScore >= 90;
                } else {
                    String candArtist = normalizeTitle(brief.artistName);
                    artistMatched = !candArtist.isEmpty()
                            && (candArtist.equals(normArtist)
                            || candArtist.contains(normArtist)
                            || normArtist.contains(candArtist)
                            || sharesAnyArtistToken(targetArtist, brief.artistName));
                }
            }
            if (!artistMatched) {
                continue;
            }

            int totalScore = nameScore + (brief.size > 0 ? 5 : 0);
            if (totalScore > bestScore) {
                bestScore = totalScore;
                bestId = brief.id;
            }
        }
        return bestId;
    }

    private static boolean sharesAnyArtistToken(@Nullable String a, @Nullable String b) {
        if (a == null || b == null) {
            return false;
        }
        String[] partsA = a.split("[/,、&×xX\\s]+");
        String normB = normalizeTitle(b);
        if (normB.isEmpty()) {
            return false;
        }
        for (String p : partsA) {
            String np = normalizeTitle(p);
            if (np.length() >= 2 && normB.contains(np)) {
                return true;
            }
        }
        return false;
    }

    /** 归一化标题：忽略大小写、全角半角空白与常见标点差异。 */
    static String normalizeTitle(@Nullable String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        String lower = text.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c) || Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
