package com.auramusic.wiki.classic;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 从音频流里算出真实波形（每段响度）。
 *
 * <p>做法与 SoundCloud 的 {@code waveform-data} / BBC 的 {@code audiowaveform} 一致：
 * 用 {@link MediaExtractor} 打开远端流，交给 {@link MediaCodec} 解码成 PCM，
 * 再按时间把音频切成一个个「桶」，每个桶取一次峰值响度。这样每个柱子对应歌曲
 * 真实的某一段，安静的前奏自然矮、副歌自然高，而不是拿曲目 id 编一条形状固定的假波形。
 *
 * <p>两个容易踩的坑，这里都按成熟方案处理：
 * <ul>
 *   <li><b>先细后粗</b>：解码时先按 20ms 一格记录峰值，最后再压缩成固定柱数。
 *       如果解码时就按固定柱数落桶，一旦容器没给出总时长（流式 MP3 很常见），
 *       时间轴就会整体错位，波形与段落对不上；先记绝对时间就不依赖总时长。</li>
 *   <li><b>峰值 + 均方根</b>：只用 RMS 会让瞬态被抹平、只看峰值又会把静音段的
 *       底噪放大。两者按 7:3 混合，既保留鼓点的冲击力，段落对比也更接近肉眼
 *       熟悉的波形。</li>
 * </ul>
 *
 * <p>为什么不用 {@code Visualizer}：它需要录音权限，且只能在播放器运行时取实时
 * 频谱，无法在打开抽屉的瞬间就画出整首的轮廓。
 *
 * <p>开销控制：单线程低优先级后台执行；结果按曲目 id 缓存（最近 8 首）；
 * 关闭抽屉或切歌时通过 {@link #cancel()} 立即停止，避免继续占带宽。
 */
final class WaveformAnalyzer {

    interface Listener {
        /**
         * @param amplitudes 已解析部分的波形
         * @param coverage   已解析到歌曲的哪个比例（0~1）：1 表示整首完成，
         *                   小于 1 时界面只需画到对应位置，剩下的继续用占位轮廓
         */
        void onWaveformReady(long songId, float[] amplitudes, float coverage);
    }

    private static final String TAG = "WaveformAnalyzer";
    /** 最终柱数：够细到能看出段落，又不会让解码端计算过重。 */
    static final int BUCKETS = 360;
    /** 解码时的时间格：20ms 一格，比柱子细，段落边界不会因为压缩而挪位。 */
    private static final long CELL_US = 20_000L;
    /** 时间格上限（约 20 分钟），只为兜住异常长的文件，正常歌曲远用不到。 */
    private static final int MAX_CELLS = 60_000;
    private static final long TIMEOUT_NS = 120_000_000_000L;
    /** 解码过程中回报的间隔：整首解码要几秒，先用已解析的部分把波形画出来。 */
    private static final long PUBLISH_INTERVAL_NS = 600_000_000L;
    /**
     * 波形分析单独取一份低码率整轨。
     *
     * <p>画轮廓只需要响度包络，96kbps 与 320kbps 的形状几乎一样，
     * 但要下载的字节数只有约三分之一，整首歌算完的时间能明显缩短。
     * 取不到时退回播放用的地址。
     */
    private static final int ANALYSIS_BITRATE = 96000;
    /** 磁盘缓存版本：格式变更时递增，旧文件自然失效。 */
    private static final int DISK_CACHE_VERSION = 1;
    /** 磁盘上最多保留多少首歌的波形（一首 360 个 float ≈ 1.5KB）。 */
    private static final int DISK_CACHE_FILES = 400;

    private static final LruCache<Long, float[]> CACHE = new LruCache<Long, float[]>(8) {
        @Override
        protected int sizeOf(Long key, float[] value) {
            // 按「条目数」计量：一条波形只有 360 个 float，按长度算会让缓存立刻被挤爆
            return 1;
        }
    };

    private static final AtomicLong TOKEN = new AtomicLong();

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "waveform-analyzer");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private WaveformAnalyzer() {
    }

    /**
     * 已缓存就直接回调；否则后台解码。
     *
     * <p>解码过程中会按 {@link #PUBLISH_INTERVAL_NS} 回报已解析的部分：整首歌解码完
     * 通常要几秒，如果等全部算完再画，用户会先盯好几秒的占位波形。
     *
     * @param expectedDurationMs 播放器已知的歌曲时长，用来换算「解析到哪了」；
     *                           未知时传 0，此时只在全部完成后回调
     */
    static void analyze(Context context, long songId, String streamUrl, long expectedDurationMs,
                        @Nullable Listener listener) {
        if (songId <= 0L || streamUrl == null || streamUrl.isEmpty()) {
            return;
        }
        float[] cached = CACHE.get(songId);
        if (cached != null) {
            if (listener != null) {
                listener.onWaveformReady(songId, cached, 1f);
            }
            return;
        }
        final Context app = context.getApplicationContext();
        final long token = TOKEN.get();
        WORKER.execute(() -> {
            // 上一轮会话已经算过这首歌：直接读磁盘缓存，0 秒出图
            float[] cachedOnDisk = readDiskCache(app, songId);
            if (cachedOnDisk != null) {
                CACHE.put(songId, cachedOnDisk);
                final float[] cachedAmps = cachedOnDisk;
                MAIN.post(() -> {
                    if (token == TOKEN.get() && listener != null) {
                        listener.onWaveformReady(songId, cachedAmps, 1f);
                    }
                });
                return;
            }
            float[] result = null;
            try {
                String probeUrl = resolveProbeUrl(app, songId, streamUrl, token);
                if (probeUrl != null) {
                    result = decode(probeUrl, expectedDurationMs, songId, token, listener);
                }
            } catch (Exception e) {
                Log.w(TAG, "波形分析失败：" + e);
            }
            if (token != TOKEN.get() || result == null) {
                return;
            }
            CACHE.put(songId, result);
            writeDiskCache(app, songId, result);
            final float[] amplitudes = result;
            MAIN.post(() -> {
                if (token == TOKEN.get() && listener != null) {
                    listener.onWaveformReady(songId, amplitudes, 1f);
                }
            });
        });
    }

    /**
     * 读磁盘缓存：键只用曲目 id（同一首歌的响度包络与码率无关）。
     *
     * <p>参照 expo-waveform / 常见播放器的做法，峰值数组持久化后第二次打开
     * 不再下载整轨，直接出图。
     */
    @Nullable
    private static float[] readDiskCache(Context context, long songId) {
        File file = cacheFile(context, songId);
        if (!file.isFile() || file.length() < 8L) {
            return null;
        }
        try (DataInputStream in = new DataInputStream(
                new BufferedInputStream(new FileInputStream(file)))) {
            if (in.readInt() != DISK_CACHE_VERSION) {
                return null;
            }
            int count = in.readInt();
            if (count != BUCKETS) {
                return null;
            }
            float[] data = new float[count];
            for (int i = 0; i < count; i++) {
                data[i] = in.readFloat();
            }
            return data;
        } catch (Exception e) {
            Log.d(TAG, "读波形缓存失败：" + e.getMessage());
            return null;
        }
    }

    private static void writeDiskCache(Context context, long songId, float[] data) {
        if (data == null || data.length != BUCKETS) {
            return;
        }
        File file = cacheFile(context, songId);
        File dir = file.getParentFile();
        try {
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
                return;
            }
            try (DataOutputStream out = new DataOutputStream(
                    new BufferedOutputStream(new FileOutputStream(file)))) {
                out.writeInt(DISK_CACHE_VERSION);
                out.writeInt(data.length);
                for (float value : data) {
                    out.writeFloat(value);
                }
            }
            pruneDiskCache(dir);
        } catch (Exception e) {
            Log.d(TAG, "写波形缓存失败：" + e.getMessage());
        }
    }

    private static File cacheFile(Context context, long songId) {
        return new File(new File(context.getCacheDir(), "waveform"), songId + ".wf");
    }

    /** 只保留最近的若干首，避免缓存目录无限增长。 */
    private static void pruneDiskCache(@Nullable File dir) {
        if (dir == null) {
            return;
        }
        File[] files = dir.listFiles();
        if (files == null || files.length <= DISK_CACHE_FILES) {
            return;
        }
        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        int remove = files.length - DISK_CACHE_FILES;
        for (int i = 0; i < remove; i++) {
            // 删除失败无需处理，下次还会再尝试
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
    }

    /**
     * 优先取低码率地址；取不到时退回播放地址。
     *
     * @return null 表示这次分析已被取消
     */
    @Nullable
    private static String resolveProbeUrl(Context app, long songId, String fallback, long token) {
        if (token != TOKEN.get()) {
            return null;
        }
        try {
            String url = MusicApiClient.fetchStreamUrl(app, songId, ANALYSIS_BITRATE,
                    new Http.CancelToken());
            if (url != null && !url.isEmpty()) {
                return url;
            }
        } catch (Exception e) {
            Log.d(TAG, "取低码率地址失败，改用播放地址：" + e.getMessage());
        }
        return token == TOKEN.get() ? fallback : null;
    }

    /** 停止正在进行的分析（关抽屉 / 换曲目）。已缓存的结果不受影响。 */
    static void cancel() {
        TOKEN.incrementAndGet();
    }

    // ------------------------------------------------------------------

    /**
     * 解码远端音频。
     *
     * <p>先带 UA / Referer 请求：部分音乐 CDN 对没有浏览器标识的请求直接 403，
     * 而播放器用的是另一条链路，所以「能播」并不代表解封装也能拿到数据。
     * 带头的请求失败时再退回默认方式，尽量不因为请求头差异丢掉波形。
     */
    private static float[] decode(String url, long expectedDurationMs, long songId,
                                  long token, @Nullable Listener listener) throws Exception {
        Map<String, String> headers = new HashMap<>();
        headers.put("User-Agent", NetEaseWeApi.UA);
        headers.put("Referer", NetEaseWeApi.REFERER);
        try {
            return decodeStream(url, headers, expectedDurationMs, songId, token, listener);
        } catch (Exception first) {
            if (token != TOKEN.get()) {
                return null;
            }
            Log.d(TAG, "带请求头解码失败，改用默认方式：" + first);
        }
        return decodeStream(url, null, expectedDurationMs, songId, token, listener);
    }

    private static float[] decodeStream(String url, @Nullable Map<String, String> headers,
                                        long expectedDurationMs, long songId, long token,
                                        @Nullable Listener listener) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(url, headers);
            int trackIndex = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i);
                String mime = candidate.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    trackIndex = i;
                    format = candidate;
                    break;
                }
            }
            if (trackIndex < 0 || format == null) {
                Log.d(TAG, "音频流里没有可解码的轨道");
                return null;
            }
            extractor.selectTrack(trackIndex);

            String mime = format.getString(MediaFormat.KEY_MIME);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();

            int encoding = AudioFormat.ENCODING_PCM_16BIT;
            int sampleRate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            int channels = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;

            CellBuffer cells = new CellBuffer();
            long startedNs = System.nanoTime();
            long lastPublishNs = startedNs;
            long decodedFrames = 0L;
            long decodedPcmBytes = 0L;

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;

            while (!outputDone) {
                if (token != TOKEN.get()) {
                    return null;
                }
                if (System.nanoTime() - startedNs > TIMEOUT_NS) {
                    Log.d(TAG, "波形分析超时，放弃");
                    break;
                }
                if (!inputDone) {
                    int inputIndex = codec.dequeueInputBuffer(10_000L);
                    if (inputIndex >= 0) {
                        ByteBuffer input = codec.getInputBuffer(inputIndex);
                        int size = input == null ? -1 : extractor.readSampleData(input, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(inputIndex, 0, 0, 0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(inputIndex, 0, size,
                                    extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }

                int outputIndex = codec.dequeueOutputBuffer(info, 10_000L);
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outFormat = codec.getOutputFormat();
                    if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        encoding = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    }
                } else if (outputIndex >= 0) {
                    ByteBuffer output = codec.getOutputBuffer(outputIndex);
                    if (output != null && info.size > 0) {
                        output.order(ByteOrder.LITTLE_ENDIAN);
                        int sampleBytes = encoding == AudioFormat.ENCODING_PCM_FLOAT ? 4 : 2;
                        int frameBytes = sampleBytes * Math.max(1, channels);
                        int frames = info.size / Math.max(1, frameBytes);
                        if (frames > 0) {
                            int safeRate = Math.max(1, sampleRate);
                            // 时间戳优先；部分流的时间戳不可靠时退回「已解码帧数」估算
                            long startUs = info.presentationTimeUs >= 0L
                                    ? info.presentationTimeUs
                                    : decodedFrames * 1_000_000L / safeRate;
                            long bufferUs = frames * 1_000_000L / safeRate;
                            cells.add(output, info.offset, info.size, startUs, bufferUs,
                                    safeRate, Math.max(1, channels),
                                    encoding == AudioFormat.ENCODING_PCM_FLOAT);
                            decodedFrames += frames;
                            long nowNs = System.nanoTime();
                            if (nowNs - lastPublishNs >= PUBLISH_INTERVAL_NS) {
                                lastPublishNs = nowNs;
                                publishProgress(cells, expectedDurationMs, songId, token, listener);
                            }
                        }
                        decodedPcmBytes += info.size;
                    }
                    codec.releaseOutputBuffer(outputIndex, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                }
            }

            float[] result = cells.build();
            Log.i(TAG, "波形分析结束：PCM " + decodedPcmBytes + " 字节，"
                    + (result == null ? "未得到有效波形（音频为静音或解码失败）"
                    : "柱数 " + result.length));
            return result;
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Exception ignored) {
                    // 解码器可能已进入错误态，忽略即可
                }
                try {
                    codec.release();
                } catch (Exception ignored) {
                    // 同上
                }
            }
            try {
                extractor.release();
            } catch (Exception ignored) {
                // 同上
            }
        }
    }

    /**
     * 解码途中回报「已解析部分」。
     *
     * <p>覆盖率按「已解码时长 / 播放器已知时长」计算；时长未知时无法定位，
     * 就只在全部完成后回调，避免把半截波形按错误比例拉伸。
     */
    private static void publishProgress(CellBuffer cells, long expectedDurationMs,
                                        long songId, long token, @Nullable Listener listener) {
        if (listener == null || expectedDurationMs <= 0L) {
            return;
        }
        float coverage = Math.min(1f,
                cells.durationUs() / (expectedDurationMs * 1000f));
        if (coverage < 0.02f) {
            return;
        }
        float[] snapshot = cells.build();
        if (snapshot == null) {
            return;
        }
        final float progress = coverage;
        MAIN.post(() -> {
            if (token == TOKEN.get()) {
                listener.onWaveformReady(songId, snapshot, progress);
            }
        });
    }

    /**
     * 按绝对时间累积 PCM 的峰值与均方根，最后压成固定柱数。
     *
     * <p>独立成静态内部类是为了能脱离 Android 媒体栈做单元测试：
     * 柱子的高低是否跟着音频段落的强弱走，在这里就能验证。
     */
    static final class CellBuffer {

        private float[] peaks = new float[1024];
        private double[] sums = new double[1024];
        private int[] counts = new int[1024];
        /** 已触及的最大格数 + 1。 */
        private int cells;

        /**
         * 记入一段 PCM。
         *
         * @param pcm        PCM 数据，字节序须已设为小端
         * @param offset     数据起点
         * @param size       数据字节数
         * @param startUs    这段数据在歌曲里的起始时间（微秒）
         * @param bufferUs   这段数据的时长（微秒）
         * @param sampleRate 采样率
         * @param channels   声道数
         * @param floatPcm   true 表示 32 位浮点 PCM，否则按 16 位整型
         */
        void add(ByteBuffer pcm, int offset, int size, long startUs, long bufferUs,
                 int sampleRate, int channels, boolean floatPcm) {
            int sampleBytes = floatPcm ? 4 : 2;
            int frameBytes = sampleBytes * channels;
            int frames = size / frameBytes;
            if (frames <= 0 || sampleRate <= 0) {
                return;
            }
            if (bufferUs <= 0L) {
                bufferUs = frames * 1_000_000L / sampleRate;
            }
            long endUs = startUs + bufferUs;
            int firstCell = (int) Math.max(0L, startUs / CELL_US);
            int lastCell = (int) Math.min(MAX_CELLS - 1L, (endUs - 1L) / CELL_US);
            for (int cell = firstCell; cell <= lastCell; cell++) {
                long cellStart = cell * CELL_US;
                long fromUs = Math.max(cellStart, startUs);
                long toUs = Math.min(cellStart + CELL_US, endUs);
                if (toUs <= fromUs) {
                    continue;
                }
                int fromFrame = (int) ((fromUs - startUs) * sampleRate / 1_000_000L);
                int toFrame = (int) ((toUs - startUs) * sampleRate / 1_000_000L);
                fromFrame = Math.max(0, Math.min(frames - 1, fromFrame));
                toFrame = Math.max(fromFrame + 1, Math.min(frames, toFrame));

                double sum = 0d;
                float peak = 0f;
                int samples = 0;
                for (int frame = fromFrame; frame < toFrame; frame++) {
                    int base = offset + frame * frameBytes;
                    for (int channel = 0; channel < channels; channel++) {
                        int index = base + channel * sampleBytes;
                        float value = floatPcm
                                ? pcm.getFloat(index)
                                : pcm.getShort(index) / 32768f;
                        if (value < 0f) {
                            value = -value;
                        }
                        if (value > peak) {
                            peak = value;
                        }
                        sum += (double) value * value;
                        samples++;
                    }
                }
                if (samples == 0) {
                    continue;
                }
                ensureCapacity(cell);
                if (peak > peaks[cell]) {
                    peaks[cell] = peak;
                }
                sums[cell] += sum;
                counts[cell] += samples;
                if (cell + 1 > cells) {
                    cells = cell + 1;
                }
            }
        }

        /** 压成 {@link #BUCKETS} 根柱子，值为 0~1；没有有效数据时返回 null。 */
        @Nullable
        float[] build() {
            if (cells < 2) {
                return null;
            }
            float[] amplitudes = new float[BUCKETS];
            boolean[] hasData = new boolean[BUCKETS];
            for (int bucket = 0; bucket < BUCKETS; bucket++) {
                int from = (int) ((long) bucket * cells / BUCKETS);
                int to = (int) ((long) (bucket + 1) * cells / BUCKETS);
                if (to <= from) {
                    to = from + 1;
                }
                double sum = 0d;
                int samples = 0;
                float peak = 0f;
                for (int cell = from; cell < to && cell < cells; cell++) {
                    sum += sums[cell];
                    samples += counts[cell];
                    if (peaks[cell] > peak) {
                        peak = peaks[cell];
                    }
                }
                if (samples > 0) {
                    double rms = Math.sqrt(sum / samples);
                    // 以均方根为主：只用峰值的话，鼓点密集的段落几乎每根柱子都顶到满格，
                    // 看起来就是「一长串一样高的柱子」，段落之间的强弱反而看不出来
                    amplitudes[bucket] = (float) (0.85d * rms + 0.15d * peak);
                    hasData[bucket] = true;
                }
            }
            fillHoles(amplitudes, hasData);

            float max = 0f;
            for (float value : amplitudes) {
                if (value > max) {
                    max = value;
                }
            }
            if (max <= 0.001f) {
                return null;
            }

            // 定标用分位数而不是最大值：音乐经过母带压缩后，多数柱子的响度都在最大值的
            // 60% 以上，按最大值归一化会让整首看起来一样高。扣掉低分位（安静段基线）、
            // 用 90 分位当满刻度，副歌与主歌才会拉开差距。
            float[] sorted = amplitudes.clone();
            java.util.Arrays.sort(sorted);
            float floor = percentile(sorted, 0.15f);
            float reference = percentile(sorted, 0.90f);
            if (reference - floor < reference * 0.15f) {
                // 整首响度本来就很平均：退回按最大值归一化，避免全部被压到最低
                floor = 0f;
                reference = max;
            }
            float span = Math.max(0.02f, reference - floor);
            for (int i = 0; i < BUCKETS; i++) {
                float value = Math.max(0f, Math.min(1f, (amplitudes[i] - floor) / span));
                // 1.15 次幂：再把差距稍微拉开一点，安静段更矮、副歌更突出
                amplitudes[i] = (float) Math.pow(value, 1.15f);
            }
            return amplitudes;
        }

        /** 已累积到的时长（微秒）。 */
        long durationUs() {
            return (long) cells * CELL_US;
        }

        private static float percentile(float[] sorted, float fraction) {
            if (sorted.length == 0) {
                return 0f;
            }
            int index = Math.round(fraction * (sorted.length - 1));
            return sorted[Math.max(0, Math.min(sorted.length - 1, index))];
        }

        private void ensureCapacity(int cell) {
            if (cell < peaks.length) {
                return;
            }
            int size = Math.min(MAX_CELLS, Math.max(cell + 1, peaks.length * 2));
            float[] grownPeaks = new float[size];
            double[] grownSums = new double[size];
            int[] grownCounts = new int[size];
            System.arraycopy(peaks, 0, grownPeaks, 0, peaks.length);
            System.arraycopy(sums, 0, grownSums, 0, sums.length);
            System.arraycopy(counts, 0, grownCounts, 0, counts.length);
            peaks = grownPeaks;
            sums = grownSums;
            counts = grownCounts;
        }

        /** 解码时间轴上的空洞用相邻两段线性补上，避免波形突然掉到 0 出现「断口」。 */
        private static void fillHoles(float[] amplitudes, boolean[] hasData) {
            int length = amplitudes.length;
            int previous = -1;
            for (int i = 0; i < length; i++) {
                if (!hasData[i]) {
                    continue;
                }
                if (previous < 0) {
                    for (int j = 0; j < i; j++) {
                        amplitudes[j] = amplitudes[i];
                    }
                } else if (i - previous > 1) {
                    for (int j = previous + 1; j < i; j++) {
                        float t = (j - previous) / (float) (i - previous);
                        amplitudes[j] = amplitudes[previous] * (1f - t) + amplitudes[i] * t;
                    }
                }
                previous = i;
            }
            if (previous < 0) {
                return;
            }
            for (int j = previous + 1; j < length; j++) {
                amplitudes[j] = amplitudes[previous];
            }
        }
    }
}
