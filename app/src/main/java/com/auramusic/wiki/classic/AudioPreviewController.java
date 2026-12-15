package com.auramusic.wiki.classic;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 音频预览的统一播放状态管理。
 *
 * <p>只服务于「预览」场景：单曲短时试听，不做后台播放、不做通知栏控制。
 * 播放器以单例存在，页面（抽屉）关闭时停止并释放，避免离开界面后仍有声音。
 *
 * <p>多曲目切换的关键约束都由 {@link #generation} 保证：切歌时自增代次，
 * 旧曲目的取流结果、prepare 回调与进度回调全部按代次作废，不会覆盖新曲目状态。
 */
final class AudioPreviewController {

    public static final class Track {
        public final long id;
        public final String name;
        public final String artist;
        public final String coverUrl;

        public Track(long id, String name, String artist, String coverUrl) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.artist = artist == null ? "" : artist;
            this.coverUrl = coverUrl == null ? "" : coverUrl;
        }
    }

    public enum State {
        IDLE, LOADING, PLAYING, PAUSED, ERROR
    }

    interface Listener {
        void onAudioStateChanged();

        void onAudioProgress(int positionMs, int durationMs);
    }

    private static volatile AudioPreviewController instance;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "audio-preview");
        thread.setDaemon(true);
        return thread;
    });
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private final List<Track> queue = new ArrayList<>();
    private int index = -1;
    private int generation;
    private State state = State.IDLE;
    private String error = "";
    private String notice = "";
    private MediaPlayer player;
    private String currentUrl = "";
    private int durationMs;
    private int positionMs;
    private boolean tickerRunning;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (state != State.PLAYING || player == null) {
                tickerRunning = false;
                return;
            }
            try {
                positionMs = player.getCurrentPosition();
                durationMs = Math.max(0, player.getDuration());
            } catch (Exception ignored) {
                // 播放器已释放：停止轮询
                tickerRunning = false;
                return;
            }
            notifyProgress();
            main.postDelayed(this, 400L);
        }
    };

    private AudioPreviewController(Context context) {
        this.app = context.getApplicationContext();
    }

    static AudioPreviewController get(Context context) {
        AudioPreviewController local = instance;
        if (local == null) {
            synchronized (AudioPreviewController.class) {
                local = instance;
                if (local == null) {
                    local = new AudioPreviewController(context);
                    instance = local;
                }
            }
        }
        return local;
    }

    // ------------------------------------------------------------------

    void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    List<Track> queue() {
        return Collections.unmodifiableList(queue);
    }

    int index() {
        return index;
    }

    Track current() {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    State state() {
        return state;
    }

    String error() {
        return error;
    }

    /** 非阻塞提示（例如当前音源仅为 VIP 30 秒试听片段）。 */
    String notice() {
        return notice;
    }

    int positionMs() {
        return positionMs;
    }

    int durationMs() {
        return durationMs;
    }

    /** 设置播放队列并立即播放指定曲目。 */
    void setQueue(List<Track> tracks, int startIndex) {
        queue.clear();
        if (tracks != null) {
            queue.addAll(tracks);
        }
        if (queue.isEmpty()) {
            stop();
            return;
        }
        int start = Math.max(0, Math.min(startIndex, queue.size() - 1));
        playIndex(start);
    }

    void playIndex(int target) {
        if (target < 0 || target >= queue.size()) {
            return;
        }
        releasePlayer();
        index = target;
        final int gen = ++generation;
        state = State.LOADING;
        error = "";
        notice = "";
        durationMs = 0;
        positionMs = 0;
        notifyState();

        final Track track = queue.get(target);
        io.execute(() -> {
            MusicApiClient.StreamInfo info = null;
            String failure = null;
            try {
                info = MusicApiClient.fetchStreamInfo(app, track.id, 320000, new Http.CancelToken());
            } catch (WikiException e) {
                failure = e.getMessage();
            } catch (Exception e) {
                failure = describeNetworkOrLoadError(e);
            }
            final MusicApiClient.StreamInfo streamInfo = info;
            final String errorMessage = failure;
            main.post(() -> {
                if (gen != generation) {
                    return;
                }
                if (streamInfo == null || streamInfo.url.isEmpty()) {
                    state = State.ERROR;
                    error = errorMessage == null || errorMessage.trim().isEmpty()
                            ? app.getString(R.string.audio_error_unknown) : errorMessage;
                    notifyState();
                    return;
                }
                if (streamInfo.isTrial) {
                    int sec = Math.max(1, streamInfo.trialEndSec - streamInfo.trialStartSec);
                    notice = "当前为试听片段（约 " + sec + " 秒，完整版需 VIP 或单独购买）";
                }
                prepare(streamInfo.url, gen);
            });
        });
    }

    /**
     * 当前曲目已解析出的播放地址。
     *
     * <p>预览播放器之外还要用它做波形分析（{@link WaveformAnalyzer}），
     * 避免为了画一条波形再请求一次歌曲地址。
     */
    String currentUrl() {
        return currentUrl == null ? "" : currentUrl;
    }

    private void prepare(String url, int gen) {
        currentUrl = url;
        try {
            MediaPlayer created = new MediaPlayer();
            created.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            created.setDataSource(url);
            created.setOnPreparedListener(mp -> {
                if (gen != generation) {
                    mp.release();
                    return;
                }
                player = mp;
                durationMs = Math.max(0, mp.getDuration());
                state = State.PLAYING;
                notifyState();
                mp.start();
                startTicker();
            });
            created.setOnCompletionListener(mp -> {
                if (gen != generation) {
                    return;
                }
                if (index + 1 < queue.size()) {
                    playIndex(index + 1);
                } else {
                    state = State.PAUSED;
                    positionMs = durationMs;
                    notifyState();
                    notifyProgress();
                }
            });
            created.setOnErrorListener((mp, what, extra) -> {
                if (gen == generation) {
                    state = State.ERROR;
                    error = describeMediaError(what, extra);
                    notifyState();
                }
                return true;
            });
            player = created;
            created.prepareAsync();
        } catch (Exception e) {
            state = State.ERROR;
            error = describeNetworkOrLoadError(e);
            notifyState();
        }
    }

    /** 把 MediaPlayer 底层错误码翻译为精确可读的失败原因（纯函数，便于单测）。 */
    static String describeMediaError(int what, int extra) {
        if (what == MediaPlayer.MEDIA_ERROR_SERVER_DIED) {
            return "系统音频服务意外中断，请点击播放重试";
        }
        switch (extra) {
            case MediaPlayer.MEDIA_ERROR_IO:
                return "音频流读取中断（链接已过期或网络抖动），请重试";
            case MediaPlayer.MEDIA_ERROR_TIMED_OUT:
                return "音频缓冲超时，请检查网络连接后重试";
            case MediaPlayer.MEDIA_ERROR_MALFORMED:
                return "音频流格式异常，暂时无法解码";
            case MediaPlayer.MEDIA_ERROR_UNSUPPORTED:
                return "当前设备不支持该音频编码格式";
            default:
                return "音频流加载失败（错误码 " + what + "/" + extra + "），请重试";
        }
    }

    static String describeNetworkOrLoadError(Throwable e) {
        if (e == null) {
            return "音频加载失败，请稍后重试";
        }
        if (e instanceof java.net.SocketTimeoutException) {
            return "获取音频地址超时，请检查网络连接";
        }
        if (e instanceof java.net.UnknownHostException) {
            return "网络连接不可用，无法访问网易云音频服务";
        }
        if (e instanceof java.io.IOException) {
            return "网络读取失败，无法加载音频流";
        }
        String msg = e.getMessage();
        return msg == null || msg.trim().isEmpty() ? "音频加载失败，请稍后重试" : msg.trim();
    }

    void toggle() {
        if (queue.isEmpty()) {
            return;
        }
        if (state == State.PLAYING) {
            try {
                player.pause();
                positionMs = player.getCurrentPosition();
                state = State.PAUSED;
                notifyState();
            } catch (Exception ignored) {
                // 播放器已释放：按停止处理
                state = State.IDLE;
                notifyState();
            }
            return;
        }
        if (state == State.PAUSED) {
            try {
                player.start();
                state = State.PLAYING;
                notifyState();
                startTicker();
                return;
            } catch (Exception ignored) {
                // 继续走重新加载
            }
        }
        if (state == State.LOADING) {
            return;
        }
        if (index < 0) {
            index = 0;
        }
        playIndex(index);
    }

    void next() {
        if (queue.size() <= 1) {
            return;
        }
        playIndex((index + 1) % queue.size());
    }

    void prev() {
        if (queue.size() <= 1) {
            return;
        }
        playIndex((index - 1 + queue.size()) % queue.size());
    }

    void seekTo(int ms) {
        if (player == null || durationMs <= 0) {
            return;
        }
        int target = Math.max(0, Math.min(ms, durationMs));
        try {
            player.seekTo(target);
            positionMs = target;
            notifyProgress();
        } catch (Exception ignored) {
            // 播放器不可用时不改变界面状态
        }
    }

    /** 停止并释放播放器；保留队列，便于重新打开时继续从同一曲目开始。 */
    void stop() {
        generation++;
        releasePlayer();
        state = State.IDLE;
        positionMs = 0;
        durationMs = 0;
        notifyState();
        notifyProgress();
    }

    private void releasePlayer() {
        MediaPlayer local = player;
        player = null;
        currentUrl = "";
        if (local != null) {
            try {
                local.stop();
            } catch (Exception ignored) {
                // 未开始播放时 stop 会抛异常，忽略
            }
            try {
                local.release();
            } catch (Exception ignored) {
                // 同上
            }
        }
    }

    private void startTicker() {
        if (tickerRunning) {
            return;
        }
        tickerRunning = true;
        main.post(ticker);
    }

    private void notifyState() {
        for (Listener listener : listeners) {
            try {
                listener.onAudioStateChanged();
            } catch (Exception ignored) {
                // 单个监听器异常不影响其它监听器
            }
        }
    }

    private void notifyProgress() {
        for (Listener listener : listeners) {
            try {
                listener.onAudioProgress(positionMs, durationMs);
            } catch (Exception ignored) {
                // 同上
            }
        }
    }
}
