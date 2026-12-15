package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 波形柱子的高低必须跟着音频段落走。
 *
 * <p>这里直接喂 PCM 给 {@link WaveformAnalyzer.CellBuffer}，验证三件事：
 * 强段落的柱子确实更高、位置不会整体错位、解码时间轴上的空洞不会掉成 0。
 */
public class WaveformAnalyzerTest {

    private static final int RATE = 44100;
    private static final int CHANNELS = 2;
    /** 每次喂 100ms 的数据，和真实解码器每次吐出的缓冲量级接近。 */
    private static final int FRAMES = 4410;
    private static final long BUFFER_US = 100_000L;

    @Test
    public void loudSectionIsTallerThanQuietSection() {
        WaveformAnalyzer.CellBuffer cells = new WaveformAnalyzer.CellBuffer();
        ByteBuffer loud = pcm16((short) 26214);   // 0.8
        ByteBuffer quiet = pcm16((short) 2621);   // 0.08

        // 前 3 秒响、后 3 秒轻
        for (int i = 0; i < 60; i++) {
            cells.add(loud, 0, loud.capacity(), i * BUFFER_US, BUFFER_US, RATE, CHANNELS, false);
        }
        for (int i = 60; i < 120; i++) {
            cells.add(quiet, 0, quiet.capacity(), i * BUFFER_US, BUFFER_US, RATE, CHANNELS, false);
        }

        float[] amplitudes = cells.build();
        assertNotNull(amplitudes);
        assertEquals(WaveformAnalyzer.BUCKETS, amplitudes.length);

        float firstHalf = average(amplitudes, 0, 160);
        float secondHalf = average(amplitudes, 200, 360);
        assertTrue("前半段应明显高于后半段", firstHalf > secondHalf * 1.5f);
    }

    @Test
    public void loudBurstStaysAtItsRealPosition() {
        WaveformAnalyzer.CellBuffer cells = new WaveformAnalyzer.CellBuffer();
        ByteBuffer quiet = pcm16((short) 2621);
        ByteBuffer loud = pcm16((short) 26214);
        int offset = 0;
        // 0~4.5s 轻、4.5~5.5s 响、5.5~10s 轻
        for (; offset < 45; offset++) {
            feed(cells, quiet, offset);
        }
        for (; offset < 55; offset++) {
            feed(cells, loud, offset);
        }
        for (; offset < 100; offset++) {
            feed(cells, quiet, offset);
        }

        float[] amplitudes = cells.build();
        assertNotNull(amplitudes);
        // 5 秒处对应总时长的中点，柱子也应该落在 180 附近，而不是被挤到开头
        float aroundBurst = average(amplitudes, 170, 190);
        float beforeBurst = average(amplitudes, 10, 30);
        assertTrue("响段应出现在真实时间位置", aroundBurst > beforeBurst * 2f);
    }

    @Test
    public void decodingGapIsInterpolatedInsteadOfDroppingToZero() {
        WaveformAnalyzer.CellBuffer cells = new WaveformAnalyzer.CellBuffer();
        ByteBuffer quiet = pcm16((short) 6553);   // 0.2
        ByteBuffer loud = pcm16((short) 26214);   // 0.8
        // 0~1s 有数据，1~4s 解码中断（没有缓冲），4~5s 有数据
        for (int i = 0; i < 10; i++) {
            feed(cells, quiet, i);
        }
        for (int i = 40; i < 50; i++) {
            feed(cells, loud, i);
        }

        float[] amplitudes = cells.build();
        assertNotNull(amplitudes);
        float middle = average(amplitudes, 160, 200);
        assertTrue("空洞应被相邻段落补上，而不是掉到 0", middle > 0.1f);
    }

    @Test
    public void silentAudioHasNoWaveform() {
        WaveformAnalyzer.CellBuffer cells = new WaveformAnalyzer.CellBuffer();
        ByteBuffer silence = pcm16((short) 0);
        for (int i = 0; i < 20; i++) {
            feed(cells, silence, i);
        }
        assertNull(cells.build());
    }

    @Test
    public void threeDynamicLevelsStayDistinguishable() {
        WaveformAnalyzer.CellBuffer cells = new WaveformAnalyzer.CellBuffer();
        ByteBuffer loud = pcm16((short) 26214);   // 0.8 副歌
        ByteBuffer middle = pcm16((short) 13107); // 0.4 预副歌
        ByteBuffer quiet = pcm16((short) 6553);   // 0.2 主歌

        int offset = 0;
        for (; offset < 40; offset++) {
            feed(cells, loud, offset);
        }
        for (; offset < 80; offset++) {
            feed(cells, middle, offset);
        }
        for (; offset < 120; offset++) {
            feed(cells, quiet, offset);
        }

        float[] amplitudes = cells.build();
        assertNotNull(amplitudes);
        float loudPart = average(amplitudes, 20, 100);
        float middlePart = average(amplitudes, 140, 220);
        float quietPart = average(amplitudes, 260, 340);
        // 以前按最大值归一化 + 0.6 次幂压缩，主歌也会被抬到一半高，
        // 看起来就是「一长串比较高的柱子」；现在三段必须拉得开
        assertTrue("副歌应接近满格", loudPart > 0.9f);
        assertTrue("预副歌应在中段", middlePart > 0.18f && middlePart < 0.6f);
        assertTrue("主歌应明显更低", quietPart < 0.12f);
    }

    // ------------------------------------------------------------------

    private static void feed(WaveformAnalyzer.CellBuffer cells, ByteBuffer pcm, int index) {
        cells.add(pcm, 0, pcm.capacity(), index * BUFFER_US, BUFFER_US,
                RATE, CHANNELS, false);
    }

    private static ByteBuffer pcm16(short amplitude) {
        ByteBuffer buffer = ByteBuffer.allocate(FRAMES * CHANNELS * 2)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < FRAMES * CHANNELS; i++) {
            buffer.putShort(amplitude);
        }
        buffer.position(0);
        return buffer;
    }

    private static float average(float[] values, int from, int to) {
        int end = Math.min(values.length, to);
        int start = Math.max(0, from);
        if (end <= start) {
            return 0f;
        }
        float sum = 0f;
        for (int i = start; i < end; i++) {
            sum += values[i];
        }
        return sum / (end - start);
    }
}

