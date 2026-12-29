package com.auramusic.wiki.classic;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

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
    private String error = "";
    private String notice = "";
    private MediaPlayer player;
    private String currentUrl = "";
    private int durationMs;
    private int positionMs;
    private boolean tickerRunning;
    private final AudioManager audioManager;
    private AudioFocusRequest focusRequest;

    private final FocusAudioSession focusSession = new FocusAudioSession(new FocusAudioSession.PlatformHost() {
        @Override
        public boolean hasPlayer() {
            return player != null;
        }

        @Override
        public boolean requestPlatformFocus() {
            return requestAudioFocusFromPlatform();
        }

        @Override
        public void abandonPlatformFocus() {
            abandonAudioFocusOnPlatform();
        }

        @Override
        public void registerNoisyReceiver() {
            registerBecomingNoisyOnPlatform();
        }

        @Override
        public void unregisterNoisyReceiver() {
            unregisterBecomingNoisyOnPlatform();
        }

        @Override
        public boolean startPlayer() {
            if (player == null) {
                return false;
            }
            try {
                player.start();
                return true;
            } catch (Exception ignored) {
                return false;
            }
        }

        @Override
        public boolean pausePlayerAndSyncPosition() {
            if (player == null) {
                return false;
            }
            try {
                player.pause();
                positionMs = player.getCurrentPosition();
                return true;
            } catch (Exception ignored) {
                return false;
            }
        }

        @Override
        public void setPlayerVolume(float volume) {
            if (player == null) {
                return;
            }
            try {
                player.setVolume(volume, volume);
            } catch (Exception ignored) {
                // 忽略播放器状态切换竞争
            }
        }

        @Override
        public void releaseMediaPlayer() {
            releaseMediaPlayerInstance();
        }

        @Override
        public void startTicker() {
            AudioPreviewController.this.startTicker();
        }

        @Override
        public void notifyStateChanged() {
            notifyState();
        }
    });

    private final AudioManager.OnAudioFocusChangeListener focusChangeListener =
            change -> main.post(() -> focusSession.onAudioFocusChange(change));

    private final BroadcastReceiver becomingNoisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent == null ? null : intent.getAction())) {
                main.post(focusSession::onBecomingNoisy);
            }
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (focusSession.state() != State.PLAYING || player == null) {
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
        this.audioManager = (AudioManager) this.app.getSystemService(Context.AUDIO_SERVICE);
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
        return focusSession.state();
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
        focusSession.setState(State.LOADING);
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
                    focusSession.setState(State.ERROR);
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
        releasePlayer();
        currentUrl = url;
        try {
            MediaPlayer created = new MediaPlayer();
            player = created;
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
                focusSession.onPreparedReady();
            });
            created.setOnCompletionListener(mp -> {
                if (gen != generation) {
                    return;
                }
                if (index + 1 < queue.size()) {
                    playIndex(index + 1);
                } else {
                    focusSession.onQueueCompleted();
                    positionMs = durationMs;
                    notifyState();
                    notifyProgress();
                }
            });
            created.setOnErrorListener((mp, what, extra) -> {
                if (gen == generation) {
                    releasePlayer();
                    focusSession.setState(State.ERROR);
                    error = describeMediaError(what, extra);
                    notifyState();
                } else {
                    try {
                        mp.release();
                    } catch (Exception ignored) {
                        // 忽略过时实例释放异常
                    }
                }
                return true;
            });
            created.prepareAsync();
        } catch (Exception e) {
            releasePlayer();
            focusSession.setState(State.ERROR);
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
        State currentState = focusSession.state();
        if (currentState == State.PLAYING) {
            focusSession.onManualPause();
            return;
        }
        if (currentState == State.PAUSED) {
            if (focusSession.onManualResume()) {
                return;
            }
        }
        if (currentState == State.LOADING) {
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
        focusSession.setState(State.IDLE);
        positionMs = 0;
        durationMs = 0;
        notifyState();
        notifyProgress();
    }

    private void releasePlayer() {
        focusSession.onReleasePlayer();
    }

    private void releaseMediaPlayerInstance() {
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

    private boolean requestAudioFocusFromPlatform() {
        if (audioManager == null) return true;
        if (focusRequest == null) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(focusChangeListener, main)
                    .build();
        }
        int result = audioManager.requestAudioFocus(focusRequest);
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonAudioFocusOnPlatform() {
        if (audioManager == null) {
            return;
        }
        try {
            if (focusRequest != null) {
                audioManager.abandonAudioFocusRequest(focusRequest);
            }
        } catch (Exception ignored) {
            // 释放焦点异常不影响主流程
        }
    }

    private void registerBecomingNoisyOnPlatform() {
        try {
            ContextCompat.registerReceiver(
                    app,
                    becomingNoisyReceiver,
                    new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED
            );
        } catch (Exception ignored) {
            // 忽略极端系统注册异常
        }
    }

    private void unregisterBecomingNoisyOnPlatform() {
        try {
            app.unregisterReceiver(becomingNoisyReceiver);
        } catch (Exception ignored) {
            // 已反注册时忽略
        }
    }

    /**
     * 纯 Java 音频焦点、Becoming-Noisy 与单播放器生命周期状态机，
     * 供运行时与 JVM 单元测试共用同一份实现。
     */
    static final class FocusAudioSession {
        interface PlatformHost {
            boolean hasPlayer();
            boolean requestPlatformFocus();
            void abandonPlatformFocus();
            void registerNoisyReceiver();
            void unregisterNoisyReceiver();
            boolean startPlayer();
            boolean pausePlayerAndSyncPosition();
            void setPlayerVolume(float volume);
            void releaseMediaPlayer();
            void startTicker();
            void notifyStateChanged();
        }

        private final PlatformHost host;
        private State state = State.IDLE;
        private boolean hasAudioFocus;
        private boolean focusRequestActive;
        private boolean pausedByTransientLoss;
        private boolean noisyReceiverRegistered;
        private boolean ducked;

        FocusAudioSession(PlatformHost host) {
            this.host = host;
        }

        State state() {
            return state;
        }

        void setState(State next) {
            this.state = next;
        }

        boolean hasAudioFocus() {
            return hasAudioFocus;
        }

        boolean isFocusRequestActive() {
            return focusRequestActive;
        }

        boolean isPausedByTransientLoss() {
            return pausedByTransientLoss;
        }

        boolean isNoisyReceiverRegistered() {
            return noisyReceiverRegistered;
        }

        boolean isDucked() {
            return ducked;
        }

        void onPreparedReady() {
            if (requestFocusIfNeeded()) {
                registerNoisyIfNeeded();
                ducked = false;
                host.setPlayerVolume(1f);
                if (host.startPlayer()) {
                    state = State.PLAYING;
                    host.notifyStateChanged();
                    host.startTicker();
                } else {
                    unregisterNoisyIfNeeded();
                    abandonFocusIfActive();
                    state = State.PAUSED;
                    host.notifyStateChanged();
                }
            } else {
                state = State.PAUSED;
                host.notifyStateChanged();
            }
        }

        void onQueueCompleted() {
            pausedByTransientLoss = false;
            ducked = false;
            unregisterNoisyIfNeeded();
            abandonFocusIfActive();
            state = State.PAUSED;
        }

        void onManualPause() {
            if (state != State.PLAYING) {
                return;
            }
            if (host.pausePlayerAndSyncPosition()) {
                pausedByTransientLoss = false;
                ducked = false;
                unregisterNoisyIfNeeded();
                abandonFocusIfActive();
                state = State.PAUSED;
                host.notifyStateChanged();
            } else {
                onReleasePlayer();
                state = State.IDLE;
                host.notifyStateChanged();
            }
        }

        boolean onManualResume() {
            if (state != State.PAUSED || !host.hasPlayer()) {
                return false;
            }
            pausedByTransientLoss = false;
            if (!requestFocusIfNeeded()) {
                return true;
            }
            registerNoisyIfNeeded();
            ducked = false;
            host.setPlayerVolume(1f);
            if (!host.startPlayer()) {
                unregisterNoisyIfNeeded();
                abandonFocusIfActive();
                return false;
            }
            state = State.PLAYING;
            host.notifyStateChanged();
            host.startTicker();
            return true;
        }

        void onReleasePlayer() {
            pausedByTransientLoss = false;
            ducked = false;
            unregisterNoisyIfNeeded();
            abandonFocusIfActive();
            host.releaseMediaPlayer();
        }

        void onBecomingNoisy() {
            pauseForSystemInterruption(false);
        }

        void onAudioFocusChange(int change) {
            if (change == AudioManager.AUDIOFOCUS_LOSS) {
                hasAudioFocus = false;
                pauseForSystemInterruption(false);
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                hasAudioFocus = false;
                pauseForSystemInterruption(true);
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                if (state == State.PLAYING && host.hasPlayer()) {
                    ducked = true;
                    host.setPlayerVolume(0.25f);
                }
            } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                if (!focusRequestActive) {
                    return;
                }
                hasAudioFocus = true;
                if (host.hasPlayer()) {
                    ducked = false;
                    host.setPlayerVolume(1f);
                }
                if (pausedByTransientLoss && state == State.PAUSED && host.hasPlayer()) {
                    pausedByTransientLoss = false;
                    registerNoisyIfNeeded();
                    if (host.startPlayer()) {
                        state = State.PLAYING;
                        host.notifyStateChanged();
                        host.startTicker();
                    } else {
                        unregisterNoisyIfNeeded();
                        abandonFocusIfActive();
                    }
                }
            }
        }

        private void pauseForSystemInterruption(boolean transientLoss) {
            if (state != State.PLAYING || !host.hasPlayer()) {
                if (!transientLoss) {
                    pausedByTransientLoss = false;
                    unregisterNoisyIfNeeded();
                    abandonFocusIfActive();
                }
                return;
            }
            if (host.pausePlayerAndSyncPosition()) {
                pausedByTransientLoss = transientLoss;
                unregisterNoisyIfNeeded();
                if (!transientLoss) {
                    abandonFocusIfActive();
                }
                state = State.PAUSED;
                host.notifyStateChanged();
            } else {
                pausedByTransientLoss = false;
                ducked = false;
                unregisterNoisyIfNeeded();
                abandonFocusIfActive();
                state = State.IDLE;
                host.notifyStateChanged();
            }
        }

        private boolean requestFocusIfNeeded() {
            if (hasAudioFocus) {
                focusRequestActive = true;
                return true;
            }
            boolean granted = host.requestPlatformFocus();
            hasAudioFocus = granted;
            if (granted) {
                focusRequestActive = true;
            }
            return granted;
        }

        private void abandonFocusIfActive() {
            hasAudioFocus = false;
            if (!focusRequestActive) {
                return;
            }
            host.abandonPlatformFocus();
            focusRequestActive = false;
        }

        private void registerNoisyIfNeeded() {
            if (noisyReceiverRegistered) {
                return;
            }
            host.registerNoisyReceiver();
            noisyReceiverRegistered = true;
        }

        private void unregisterNoisyIfNeeded() {
            if (!noisyReceiverRegistered) {
                return;
            }
            host.unregisterNoisyReceiver();
            noisyReceiverRegistered = false;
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
