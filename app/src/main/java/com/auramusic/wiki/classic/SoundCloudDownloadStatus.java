package com.auramusic.wiki.classic;

import java.util.Locale;

/**
 * 双 UI（COUI / 原版）共用的声云下载状态文案与传输速率格式化器。
 *
 * <p>确保多曲目列表下载的实时状态详细度不低于单曲下载：包含当前曲序、曲名、
 * 实时子阶段/百分比/已传与总大小/下载速率，以及累计完成/跳过/失败计数。
 */
final class SoundCloudDownloadStatus {

    private SoundCloudDownloadStatus() {
    }

    static String formatBytes(long bytes) {
        if (bytes < 0L) {
            return "";
        }
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double kb = bytes / 1024d;
        if (kb < 1024d) {
            return String.format(Locale.US, "%.0f KB", kb);
        }
        double mb = kb / 1024d;
        if (mb < 1024d) {
            return String.format(Locale.US, "%.1f MB", mb);
        }
        return String.format(Locale.US, "%.2f GB", mb / 1024d);
    }

    static String formatSpeed(long bytesPerSec) {
        if (bytesPerSec <= 0L) {
            return "";
        }
        if (bytesPerSec < 1024L) {
            return bytesPerSec + " B/s";
        }
        double kb = bytesPerSec / 1024d;
        if (kb < 1024d) {
            return String.format(Locale.US, "%.0f KB/s", kb);
        }
        return String.format(Locale.US, "%.1f MB/s", kb / 1024d);
    }

    static String formatTransferDetail(int percent, long done, long total, long bytesPerSec) {
        StringBuilder sb = new StringBuilder();
        if (percent >= 0) {
            sb.append(percent).append('%');
        }
        if (done > 0L) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            if (total > 0L) {
                sb.append(formatBytes(done)).append('/').append(formatBytes(total));
            } else {
                sb.append(formatBytes(done));
            }
        }
        String speed = formatSpeed(bytesPerSec);
        if (!speed.isEmpty()) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(speed);
        }
        return sb.toString();
    }

    /** 单曲下载进度文案（带百分比、字节量与实时速率）。 */
    static String formatSingleTransfer(int percent, long done, long total, long bytesPerSec) {
        String detail = formatTransferDetail(percent, done, total, bytesPerSec);
        return detail.isEmpty() ? "正在下载音频…" : "正在下载音频 · " + detail;
    }

    /**
     * 多曲目/重试实时状态（两行结构，避免长曲名与速率挤在一起被截断）：
     * <pre>
     * [3/12] 曲目名 · 42% · 3.4/8.1 MB · 1.8 MB/s
     * 已完成 2 · 本地跳过 1 · 失败 0
     * </pre>
     */
    static String formatSetProgress(String trackTitle, int index, int total, String stageDetail,
                                    int completedCount, int reusedLocalCount, int failedCount) {
        String safeTitle = compactTitle(trackTitle, 36);
        StringBuilder line1 = new StringBuilder();
        line1.append('[').append(index).append('/').append(total).append("] ").append(safeTitle);
        String detail = stageDetail == null ? "" : stageDetail.trim().replace('\n', ' ');
        if (!detail.isEmpty()) {
            line1.append(" · ").append(detail);
        }
        if (total <= 1 && completedCount <= 0 && reusedLocalCount <= 0 && failedCount <= 0) {
            return line1.toString();
        }
        StringBuilder line2 = new StringBuilder();
        line2.append("已完成 ").append(completedCount);
        if (reusedLocalCount > 0) {
            line2.append(" · 本地复用 ").append(reusedLocalCount);
        }
        if (failedCount > 0) {
            line2.append(" · 失败 ").append(failedCount);
        }
        return line1.append('\n').append(line2).toString();
    }

    /** 多曲目结束总结：严格区分新下载、本地复用、下载失败与仅试听跳过。 */
    static String formatSetSummary(int totalReady, int newlyDownloaded, int reusedLocal,
                                   int failedCount, int previewSkipped,
                                   boolean stopped, int remaining) {
        return formatSetSummary(totalReady, newlyDownloaded, reusedLocal,
                failedCount, previewSkipped, stopped, remaining, 0);
    }

    /** 多曲目结束总结（含直连降级提醒计数）。 */
    static String formatSetSummary(int totalReady, int newlyDownloaded, int reusedLocal,
                                   int failedCount, int previewSkipped,
                                   boolean stopped, int remaining, int directFallbackCount) {
        if (stopped) {
            StringBuilder sb = new StringBuilder();
            sb.append("已停止：就绪 ").append(totalReady).append(" 首");
            if (reusedLocal > 0) {
                sb.append("（新下 ").append(newlyDownloaded).append(" / 复用 ").append(reusedLocal).append("）");
            }
            if (directFallbackCount > 0) {
                sb.append("，其中 ").append(directFallbackCount).append(" 首为声云直连");
            }
            if (remaining > 0) {
                sb.append("，剩余 ").append(remaining).append(" 首未完成");
            }
            if (failedCount > 0) {
                sb.append("，").append(failedCount).append(" 首失败");
            }
            return sb.toString();
        }
        if (totalReady == 0) {
            if (previewSkipped > 0 && failedCount == 0) {
                return previewSkipped + " 首均只提供试听片段（需 SoundCloud Go+），无法下载完整音频";
            }
            if (failedCount > 0) {
                return "批量下载失败：" + failedCount + " 首均未成功，可查看下方原因并重试";
            }
            return "没有可下载的曲目";
        }
        StringBuilder sb = new StringBuilder();
        if (reusedLocal > 0 && newlyDownloaded == 0) {
            sb.append("已直接复用本地 ").append(reusedLocal).append(" 首");
        } else if (reusedLocal > 0) {
            sb.append("已就绪 ").append(totalReady).append(" 首（新下 ")
                    .append(newlyDownloaded).append(" · 本地复用 ").append(reusedLocal).append("）");
        } else {
            sb.append("已下载 ").append(totalReady).append(" 首");
        }
        if (directFallbackCount > 0) {
            sb.append("，其中 ").append(directFallbackCount).append(" 首走了声云直连（非所选音质）");
        }
        if (failedCount > 0) {
            sb.append("，").append(failedCount).append(" 首失败");
        }
        if (previewSkipped > 0) {
            sb.append("，").append(previewSkipped).append(" 首仅试听已跳过");
        }
        return sb.toString();
    }

    /** 双 UI 共用的单曲元数据副标题格式化：艺人 · 时长 · 发行日期 · 曲风。 */
    static String formatTrackMetadata(String artist, long durationMs, String releaseDate, String genre) {
        return formatTrackMetadata(artist, "", durationMs, releaseDate, genre);
    }

    /**
     * 双 UI 共用的曲目元数据副标题格式化，优先直接呈现 SoundCloud 的实际主艺人
     * （{@code publisher_metadata.artist}），避免冗余的「Main Artist(s) / 上传者」前缀；
     * 仅当上传频道与主艺人不同且未包含在主艺人中时附带展示上传频道。
     */
    static String formatTrackMetadata(String artist, String mainArtist, long durationMs,
                                      String releaseDate, String genre) {
        StringBuilder sb = new StringBuilder();
        String artistLine = formatSingleArtistLine(artist, mainArtist);
        if (!artistLine.isEmpty()) {
            sb.append(artistLine);
        }
        if (durationMs > 0L) {
            long totalSec = durationMs / 1000L;
            String dur = String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L);
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(dur);
        }
        String day = normalizeDateOnly(releaseDate);
        if (!day.isEmpty()) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(day);
        }
        if (genre != null && !genre.trim().isEmpty()) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(genre.trim());
        }
        return sb.toString();
    }

    /** 单曲顶部资源信息与列表行共用的艺人展示：直接输出实际艺人，必要时附带不同的上传频道。 */
    static String formatSingleArtistLine(String uploader, String mainArtist) {
        String cleanMain = mainArtist == null ? "" : mainArtist.trim();
        String cleanUploader = uploader == null ? "" : uploader.trim();
        if (!cleanMain.isEmpty()) {
            if (!cleanUploader.isEmpty() && !mainArtistIncludesUploader(cleanMain, cleanUploader)) {
                return cleanMain + " · " + cleanUploader;
            }
            return cleanMain;
        }
        return cleanUploader;
    }

    /** 判断主艺人字符串是否已包含上传者（忽略大小写并按词边界匹配），避免如「akimbo, xue · akimbo」重复。 */
    static boolean mainArtistIncludesUploader(String mainArtist, String uploader) {
        if (mainArtist == null || uploader == null) {
            return false;
        }
        String m = mainArtist.trim().toLowerCase(Locale.ROOT);
        String u = uploader.trim().toLowerCase(Locale.ROOT);
        if (m.isEmpty() || u.isEmpty()) {
            return false;
        }
        if (m.equals(u)) {
            return true;
        }
        int from = 0;
        while (true) {
            int idx = m.indexOf(u, from);
            if (idx < 0) {
                return false;
            }
            boolean leftOk = idx == 0 || !Character.isLetterOrDigit(m.charAt(idx - 1));
            int end = idx + u.length();
            boolean rightOk = end == m.length() || !Character.isLetterOrDigit(m.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            from = idx + 1;
        }
    }

    static String normalizeDateOnly(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() >= 10
                && Character.isDigit(trimmed.charAt(0))
                && trimmed.charAt(4) == '-'
                && trimmed.charAt(7) == '-') {
            return trimmed.substring(0, 10);
        }
        return trimmed;
    }

    /** 推导状态文案对应的 COUI 多态阶段名，确保多曲目与单曲过渡态一致且可单测。 */
    static String inferPhaseKey(String text, String fallback) {
        if (text == null || text.isEmpty()) {
            return fallback;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (text.contains("元数据") || text.contains("整理") || text.contains("写入")) {
            return "TAGGING_SAVING";
        }
        if (text.contains("转码") || lower.contains("wav")) {
            return "TRANSCODING";
        }
        if (text.contains("解码")) {
            return "DECODING";
        }
        if (text.contains("验证") || lower.contains("cloudflare")) {
            return "VERIFYING_CF";
        }
        if (text.contains("浏览器通道下载") || text.contains("正在下载")) {
            return "DOWNLOADING_AUDIO";
        }
        if (text.contains("连接") || text.contains("请求") || text.contains("准备")
                || text.contains("建任务") || text.contains("等待服务端")
                || text.contains("获取音源") || text.contains("备用镜像")
                || text.contains("限流") || text.contains("重试")
                || lower.contains("processing") || lower.contains("converting")
                || lower.contains("fetching") || lower.contains("queu")) {
            return "CONNECTING";
        }
        return fallback;
    }

    static String compactTitle(String raw, int maxChars) {
        if (raw == null) {
            return "";
        }
        String one = raw.replace('\n', ' ').trim();
        if (one.length() <= maxChars) {
            return one;
        }
        return one.substring(0, Math.max(1, maxChars - 1)) + "…";
    }

    /** 双 UI 共用的失败记录（用于重试/单首重下后合并失败清单）。 */
    static final class FailedRecord {
        final SoundCloudSetClient.Track track;
        final String reason;

        FailedRecord(SoundCloudSetClient.Track track, String reason) {
            this.track = track;
            this.reason = reason == null ? "" : reason;
        }
    }

    /**
     * 合并本轮重试/重下结果与旧失败清单：
     * <ul>
     *   <li>本轮成功的曲目从旧失败清单移除；</li>
     *   <li>旧失败曲目若本轮仍失败则刷新失败原因；</li>
     *   <li>原本不在失败清单中的曲目（如曲目列表单首重下、直连降级一键重下）若失败也会补入清单，
     *       避免被静默丢弃并误报「全部成功」。</li>
     * </ul>
     */
    static java.util.List<FailedRecord> mergeFailedRecords(
            java.util.List<FailedRecord> previous,
            java.util.Set<String> succeededUrls,
            java.util.Map<SoundCloudSetClient.Track, String> stillFailed) {
        java.util.Map<String, FailedRecord> byKey = new java.util.LinkedHashMap<>();
        if (previous != null) {
            for (FailedRecord old : previous) {
                if (old == null || old.track == null) {
                    continue;
                }
                if (succeededUrls != null && old.track.url != null && succeededUrls.contains(old.track.url)) {
                    continue;
                }
                byKey.put(trackIdentityKey(old.track), old);
            }
        }
        if (stillFailed != null) {
            for (java.util.Map.Entry<SoundCloudSetClient.Track, String> entry : stillFailed.entrySet()) {
                SoundCloudSetClient.Track track = entry.getKey();
                if (track == null) {
                    continue;
                }
                byKey.put(trackIdentityKey(track), new FailedRecord(track, entry.getValue()));
            }
        }
        return new java.util.ArrayList<>(byKey.values());
    }

    private static String trackIdentityKey(SoundCloudSetClient.Track track) {
        if (track.url != null && !track.url.isEmpty()) {
            return track.url;
        }
        return "id:" + track.id + ":" + track.title;
    }

    /** 仅当歌单/专辑集包含超过 1 首曲目时才启用多选控件（单曲 Set 避免冗余多选栏）。 */
    static boolean isMultiTrackSet(SoundCloudSetClient.Set set) {
        return set != null && set.tracks != null && set.tracks.size() > 1;
    }

    /**
     * 严格按用户勾选过滤将要传入「专辑上传」的已下载曲目。
     *
     * <p>多曲目 Set 场景下绝不再静默兜底回未勾选的本地曲目：清空选曲或所选曲目均未下载时返回空列表，
     * 避免把未勾选的本地曲目误传进专辑上传页；单曲或单曲 Set 直接返回全部已下载曲目。
     */
    static <T> java.util.List<T> filterSelectedHandoff(
            java.util.List<T> downloaded,
            boolean isMultiTrackSet,
            java.util.Set<String> selectedUrls,
            java.util.function.Function<T, String> urlExtractor) {
        if (downloaded == null || downloaded.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        if (!isMultiTrackSet) {
            return new java.util.ArrayList<>(downloaded);
        }
        if (selectedUrls == null || selectedUrls.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        java.util.List<T> filtered = new java.util.ArrayList<>();
        for (T item : downloaded) {
            String url = urlExtractor == null ? null : urlExtractor.apply(item);
            if (url != null && selectedUrls.contains(url)) {
                filtered.add(item);
            }
        }
        return filtered;
    }

    /** 快捷复制单曲实际艺人（优先主艺人，缺失时回退上传者）。 */
    static String preferredCopyArtist(String uploader, String mainArtist) {
        String cleanMain = mainArtist == null ? "" : mainArtist.trim();
        if (!cleanMain.isEmpty()) {
            return cleanMain;
        }
        return uploader == null ? "" : uploader.trim();
    }

    /** 快捷复制「艺人 - 曲名」组合文案。 */
    static String formatArtistAndTitleCopy(String uploader, String mainArtist, String title) {
        String artist = preferredCopyArtist(uploader, mainArtist);
        String cleanTitle = title == null ? "" : title.trim();
        if (!artist.isEmpty() && !cleanTitle.isEmpty()) {
            return artist + " - " + cleanTitle;
        }
        return cleanTitle.isEmpty() ? artist : cleanTitle;
    }
}
