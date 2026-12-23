package com.auramusic.wiki.classic;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 「声云下载 → 专辑上传」的内存交接区。
 *
 * <p>两个页面同处一个 Activity，下载页完成后把内容放入这里并通知宿主切换标签，
 * 上传页在下次可见时消费。文件本身保存在应用私有目录，卸载即清理。
 *
 * <p>set（播放列表）会一次交接多首，列表顺序即曲序；单曲下载等价于只有一条的列表。
 */
final class TransferStash {

    static final class Track {
        final File file;
        final String title;
        final String artist;
        final String album;
        final String genre;
        final String releaseDate;
        final int trackNo;
        final String trackUrl;
        final long trackId;

        Track(File file, String title, String artist) {
            this(file, title, artist, "", "", "", 0, "", 0L);
        }

        Track(File file, String title, String artist, String album, String genre,
              String releaseDate, int trackNo, String trackUrl, long trackId) {
            this.file = file;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
            this.genre = genre == null ? "" : genre;
            this.releaseDate = releaseDate == null ? "" : releaseDate;
            this.trackNo = trackNo;
            this.trackUrl = trackUrl == null ? "" : trackUrl;
            this.trackId = trackId;
        }
    }

    private static final List<Track> tracks = new ArrayList<>();
    private static File cover;
    private static String sourceUrl = "";
    private static String albumTitle = "";
    private static String albumArtist = "";
    private static String releaseDate = "";
    private static String genre = "";
    private static String description = "";

    private TransferStash() {
    }

    static void put(List<Track> newTracks, File coverFile, String url) {
        put(newTracks, coverFile, url, "", "", "", "", "");
    }

    static void put(List<Track> newTracks, File coverFile, String url,
                    String newAlbumTitle, String newAlbumArtist,
                    String newReleaseDate, String newGenre) {
        put(newTracks, coverFile, url, newAlbumTitle, newAlbumArtist,
                newReleaseDate, newGenre, "");
    }

    static void put(List<Track> newTracks, File coverFile, String url,
                    String newAlbumTitle, String newAlbumArtist,
                    String newReleaseDate, String newGenre, String newDescription) {
        tracks.clear();
        if (newTracks != null) {
            tracks.addAll(newTracks);
        }
        cover = coverFile;
        sourceUrl = url == null ? "" : url.trim();
        albumTitle = newAlbumTitle == null ? "" : newAlbumTitle.trim();
        albumArtist = newAlbumArtist == null ? "" : newAlbumArtist.trim();
        releaseDate = newReleaseDate == null ? "" : newReleaseDate.trim();
        genre = newGenre == null ? "" : newGenre.trim();
        description = newDescription == null ? "" : newDescription.trim();
    }

    static List<Track> tracks() {
        List<Track> out = new ArrayList<>();
        for (Track track : tracks) {
            if (track.file != null && track.file.isFile() && track.file.length() > 0) {
                out.add(track);
            }
        }
        return Collections.unmodifiableList(out);
    }

    static File cover() {
        return cover != null && cover.isFile() ? cover : null;
    }

    static String sourceUrl() {
        return sourceUrl == null ? "" : sourceUrl;
    }

    static String albumTitle() {
        return albumTitle == null ? "" : albumTitle;
    }

    static String albumArtist() {
        return albumArtist == null ? "" : albumArtist;
    }

    static String releaseDate() {
        return releaseDate == null ? "" : releaseDate;
    }

    static String genre() {
        return genre == null ? "" : genre;
    }

    static String description() {
        return description == null ? "" : description;
    }

    /** 是否至少有一项可交接内容（音频 / 封面 / 资料来源 / 可选元数据均可独立传入）。 */
    static boolean hasContent() {
        return !tracks().isEmpty() || cover() != null || !sourceUrl().isEmpty()
                || !albumTitle().isEmpty() || !releaseDate().isEmpty()
                || !description().isEmpty();
    }

    /** 消费一次，避免每次切回上传页都重复添加同一批歌曲。 */
    static void clear() {
        tracks.clear();
        cover = null;
        sourceUrl = "";
        albumTitle = "";
        albumArtist = "";
        releaseDate = "";
        genre = "";
        description = "";
    }
}
