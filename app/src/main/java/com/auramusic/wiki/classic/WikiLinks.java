package com.auramusic.wiki.classic;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.Nullable;

/**
 * 外链跳转工具（对应基准 F6/F8/G10）。
 *
 * <p>覆盖歌曲页、专辑页、歌手主页、用户主页四类目标，并对无浏览器 / 无匹配 Activity 的场景兜底。
 *
 * <p><b>跳转规则（按贡献类型统一分发）</b>：类型由条目自身决定（见
 * {@link Contribution#routeType()}），因此所有标签页——包括混排的「全部」——生成链接的
 * 规则完全一致：
 * <ul>
 *   <li>艺人（1） → {@code /artist?id=}</li>
 *   <li>专辑（2） → {@code /album?id=}</li>
 *   <li>补充专辑（101）→ 按审核状态分流：审核通过后 {@code bizId} 是新建的专辑 ID，
 *       指向 {@code /album?id=}；待审核 / 审核中 / 未采纳时 {@code bizId} 是艺人 ID，
 *       指向 {@code /artist?id=}（此时专辑还没被创建）</li>
 *   <li>歌曲（3）/ 歌词（5）/ 翻译歌词（6）→ {@code /song?id=}（歌词与翻译依附于歌曲）</li>
 *   <li>其它未收录类型 / 类型未知 → 兜底 {@code /song?id=}</li>
 * </ul>
 * 此前实现用「当前分类标签」而非条目自身类型生成链接，导致「全部」页（分类值 0）
 * 的所有链接都被拼成单曲页。
 */
public final class WikiLinks {

    private static final String PREFIX = "https://music.163.com";
    /** 网易云音乐 Android 包名：优先唤起官方 App，未安装时自动回退浏览器。 */
    public static final String NETEASE_APP_PACKAGE = "com.netease.cloudmusic";

    private WikiLinks() {
    }

    public static String songUrl(long songId) {
        return PREFIX + "/song?id=" + songId;
    }

    public static String albumUrl(long albumId) {
        return PREFIX + "/album?id=" + albumId;
    }

    public static String artistUrl(String artistId) {
        return PREFIX + "/artist?id=" + artistId;
    }

    public static String userUrl(long userId) {
        return PREFIX + "/user/home?id=" + userId;
    }

    /**
     * 按贡献类型生成目标外链。
     *
     * @param type 条目自身类型，取自 {@link Contribution#routeType()}
     * @param id   贡献内容主键（{@code bizId}），必须为合法正数
     * @return 校验通过的 https 外链；{@code id} 非法时返回 {@code null}
     */
    @Nullable
    public static String urlFor(int type, long id) {
        if (!WikiIdParser.isValid(id)) {
            return null;
        }
        switch (type) {
            case NetEaseWikiClient.TYPE_ARTIST:
                return artistUrl(String.valueOf(id));
            case NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT:
                // 补充专辑的 bizId 语义随状态变化，具体分流在 urlFor(Contribution)
                return albumUrl(id);
            case NetEaseWikiClient.TYPE_ALBUM:
                return albumUrl(id);
            case NetEaseWikiClient.TYPE_SONG:
            case NetEaseWikiClient.TYPE_LYRIC:
            case NetEaseWikiClient.TYPE_LYRIC_TRANSLATION:
            default:
                return songUrl(id);
        }
    }

    /**
     * 按条目生成外链（带审核状态判断，供复制链接 / 打开页面 / 表单按钮统一使用）。
     *
     * <p>补充专辑在待审核、审核中、未采纳时 {@code bizId} 是艺人 ID（专辑尚未创建），
     * 只有审核通过后才是专辑 ID。因此这里按状态选择艺人页或专辑页，
     * 避免复制出打开即 404 的链接。
     */
    @Nullable
    public static String urlFor(Contribution item) {
        if (item == null) {
            return null;
        }
        long resolvedAlbum = AlbumTargetResolver.cachedAlbumId(item);
        if (resolvedAlbum > 0L && ContributionActions.isAlbumTarget(item)) {
            return albumUrl(resolvedAlbum);
        }
        long id = WikiIdParser.parse(item.targetId);
        if (item.routeType() == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                && !AlbumTargetResolver.isResolvableSupplementStatus(item.status)
                && WikiIdParser.isValid(id)) {
            return artistUrl(String.valueOf(id));
        }
        if (item.routeType() == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                && item.artistId > 0L && id == item.artistId) {
            // 刚通过但尚未解析出新专辑 ID 时，暂回退到艺人页而非无效的 /album?id=<artistId>
            return artistUrl(String.valueOf(id));
        }
        return urlFor(item.routeType(), id);
    }

    /**
     * 生成唤起网易云 App 的深链（{@code orpheus://}）。
     *
     * <p>与网页链接一一对应：歌曲 → {@code orpheus://song/<id>}，
     * 专辑 → {@code orpheus://album/<id>}，艺人 → {@code orpheus://artist/<id>}。
     * 补充专辑未审核通过时 bizId 是艺人 ID，按艺人页处理；若已解析到真实新专辑 ID 则直达专辑页。
     *
     * @return 深链；id 非法时返回 {@code null}
     */
    @Nullable
    public static String appSchemeUrl(Contribution item) {
        if (item == null) {
            return null;
        }
        long resolvedAlbum = AlbumTargetResolver.cachedAlbumId(item);
        if (resolvedAlbum > 0L && ContributionActions.isAlbumTarget(item)) {
            return "orpheus://album/" + resolvedAlbum;
        }
        long id = WikiIdParser.parse(item.targetId);
        if (!WikiIdParser.isValid(id)) {
            return null;
        }
        int type = item.routeType();
        if (type == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                && (!AlbumTargetResolver.isResolvableSupplementStatus(item.status)
                || (item.artistId > 0L && id == item.artistId))) {
            return "orpheus://artist/" + id;
        }
        switch (type) {
            case NetEaseWikiClient.TYPE_ARTIST:
                return "orpheus://artist/" + id;
            case NetEaseWikiClient.TYPE_ALBUM:
            case NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT:
                return "orpheus://album/" + id;
            case NetEaseWikiClient.TYPE_SONG:
            case NetEaseWikiClient.TYPE_LYRIC:
            case NetEaseWikiClient.TYPE_LYRIC_TRANSLATION:
            default:
                return "orpheus://song/" + id;
        }
    }

    /**
     * 优先用网易云音乐 App（{@code orpheus://}）打开贡献目标；未安装或无法解析时自动回退至浏览器外链。
     *
     * <p>对于刚审核通过但尚未解析出真实新专辑 ID 的补充专辑，若调用方为 Activity，先异步解析新专辑 ID
     * 再直达 {@code orpheus://album/<id>}，与主列表「在网易云 App 打开」保持一致体验。
     */
    public static void openPreferNetEaseApp(@Nullable Context context, @Nullable Contribution item) {
        if (context == null || item == null) {
            return;
        }
        if (context instanceof android.app.Activity && AlbumTargetResolver.needsAsyncAlbumLookup(item)) {
            final android.app.Activity activity = (android.app.Activity) context;
            AlbumTargetResolver.prefetchAlbumIdAsync(activity, item, resolvedId -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                launchPreferNetEaseAppNow(activity, item);
            });
            return;
        }
        launchPreferNetEaseAppNow(context, item);
    }

    private static void launchPreferNetEaseAppNow(Context context, Contribution item) {
        String scheme = appSchemeUrl(item);
        if (scheme != null) {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(scheme));
            intent.setPackage(NETEASE_APP_PACKAGE);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(intent);
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // 未安装网易云音乐或系统限制直接唤起，静默回退至浏览器外链
            }
        }
        String url = urlFor(item);
        if (url != null) {
            open(context, url);
        }
    }

    /** 打开外链；失败时给出提示而不是崩溃（异常处理兜底） */
    public static void open(Context context, String url) {
        if (context == null || !isWellFormed(url)) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            notifyFailure(context, context.getString(R.string.link_no_app));
        } catch (Exception e) {
            notifyFailure(context, context.getString(R.string.link_open_failed));
        }
    }

    /** 调用方一般是 Activity；拿不到 Activity 时才退回 Toast（外链也会从 Application 上下文触发）。 */
    private static void notifyFailure(Context context, String message) {
        if (context instanceof android.app.Activity) {
            Feedback.show((android.app.Activity) context, message);
        } else {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 外链格式校验：必须是 http/https 且 host 为网易云域名，
     * 避免拼接出空 id 或畸形地址后依然尝试跳转。
     */
    public static boolean isWellFormed(@Nullable String url) {
        if (url == null || url.trim().isEmpty()) {
            return false;
        }
        String value = url.trim();
        if (!value.startsWith("https://") && !value.startsWith("http://")) {
            return false;
        }
        int query = value.indexOf("?id=");
        if (query < 0 || query + 4 >= value.length()) {
            return false;
        }
        String id = value.substring(query + 4);
        int amp = id.indexOf('&');
        if (amp >= 0) {
            id = id.substring(0, amp);
        }
        return WikiIdParser.parse(id) > 0L;
    }
}
