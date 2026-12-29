package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.media.AudioManager;

import org.junit.Test;

/**
 * 音频预览焦点（AudioFocus）、Becoming-Noisy 与单播放器实例生命周期单元测试。
 */
public class AudioFocusPolicyTest {

    private static final class FakePlatformHost implements AudioPreviewController.FocusAudioSession.PlatformHost {
        boolean grantFocus = true;
        boolean playerCreated;
        boolean playerPlaying;
        boolean startSucceeds = true;
        boolean pauseSucceeds = true;
        int activePlayers;
        int maxConcurrentPlayers;
        int createdPlayers;
        int releasedPlayers;
        int focusRequests;
        int focusAbandons;
        int noisyRegistrations;
        int noisyUnregistrations;
        int tickerStarts;
        int stateNotifications;
        float volume = 1f;

        void createPlayer() {
            playerCreated = true;
            createdPlayers++;
            activePlayers++;
            if (activePlayers > maxConcurrentPlayers) {
                maxConcurrentPlayers = activePlayers;
            }
        }

        @Override
        public boolean hasPlayer() {
            return playerCreated;
        }

        @Override
        public boolean requestPlatformFocus() {
            focusRequests++;
            return grantFocus;
        }

        @Override
        public void abandonPlatformFocus() {
            focusAbandons++;
        }

        @Override
        public void registerNoisyReceiver() {
            noisyRegistrations++;
        }

        @Override
        public void unregisterNoisyReceiver() {
            noisyUnregistrations++;
        }

        @Override
        public boolean startPlayer() {
            if (!playerCreated || !startSucceeds) {
                return false;
            }
            playerPlaying = true;
            return true;
        }

        @Override
        public boolean pausePlayerAndSyncPosition() {
            if (!playerCreated || !pauseSucceeds) {
                return false;
            }
            playerPlaying = false;
            return true;
        }

        @Override
        public void setPlayerVolume(float volume) {
            this.volume = volume;
        }

        @Override
        public void releaseMediaPlayer() {
            if (playerCreated) {
                playerCreated = false;
                playerPlaying = false;
                activePlayers--;
                releasedPlayers++;
            }
        }

        @Override
        public void startTicker() {
            tickerStarts++;
        }

        @Override
        public void notifyStateChanged() {
            stateNotifications++;
        }
    }

    private static AudioPreviewController.FocusAudioSession startPlaying(FakePlatformHost host) {
        AudioPreviewController.FocusAudioSession session =
                new AudioPreviewController.FocusAudioSession(host);
        host.createPlayer();
        session.setState(AudioPreviewController.State.LOADING);
        session.onPreparedReady();
        assertEquals(AudioPreviewController.State.PLAYING, session.state());
        assertTrue(host.playerPlaying);
        assertTrue(session.hasAudioFocus());
        assertTrue(session.isFocusRequestActive());
        assertTrue(session.isNoisyReceiverRegistered());
        return session;
    }

    @Test
    public void permanentFocusLoss_pausesAbandonsFocusUnregistersNoisyAndIgnoresStaleGain() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS);

        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(host.playerPlaying);
        assertFalse(session.hasAudioFocus());
        assertFalse(session.isFocusRequestActive());
        assertFalse(session.isPausedByTransientLoss());
        assertFalse(session.isNoisyReceiverRegistered());
        assertEquals(1, host.focusAbandons);
        assertEquals(1, host.noisyUnregistrations);

        // 永久失焦后即便收到延迟的 AUDIOFOCUS_GAIN 也不得自动恢复播放
        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(host.playerPlaying);
        assertFalse(session.hasAudioFocus());
    }

    @Test
    public void transientFocusLoss_pausesAndResumesOnlyWhenTransientlyPaused() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);

        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(host.playerPlaying);
        assertFalse(session.hasAudioFocus());
        assertTrue("短暂失焦不能放弃焦点请求，否则收不到后续 GAIN", session.isFocusRequestActive());
        assertTrue(session.isPausedByTransientLoss());
        assertFalse(session.isNoisyReceiverRegistered());
        assertEquals(0, host.focusAbandons);
        assertEquals(1, host.noisyUnregistrations);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);

        assertEquals(AudioPreviewController.State.PLAYING, session.state());
        assertTrue(host.playerPlaying);
        assertTrue(session.hasAudioFocus());
        assertFalse(session.isPausedByTransientLoss());
        assertTrue(session.isNoisyReceiverRegistered());
        assertEquals(1.0f, host.volume, 0.001f);
        assertEquals(2, host.noisyRegistrations);
    }

    @Test
    public void duck_lowersVolumeAndRestoresFullVolumeOnGain() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);

        assertEquals(AudioPreviewController.State.PLAYING, session.state());
        assertTrue(host.playerPlaying);
        assertTrue(session.isDucked());
        assertEquals(0.25f, host.volume, 0.001f);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);

        assertEquals(AudioPreviewController.State.PLAYING, session.state());
        assertFalse(session.isDucked());
        assertEquals(1.0f, host.volume, 0.001f);
    }

    @Test
    public void duckFollowedByTransientLoss_resumesAndRestoresFullVolumeOnGain() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertEquals(0.25f, host.volume, 0.001f);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertTrue(session.isPausedByTransientLoss());

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertEquals(AudioPreviewController.State.PLAYING, session.state());
        assertFalse(session.isDucked());
        assertEquals(1.0f, host.volume, 0.001f);
    }

    @Test
    public void manualResumeDuringTransientLoss_reRequestsFocusAndClearsTransientFlag() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        assertEquals(1, host.focusRequests);

        // 用户在短暂失焦期间主动点播放：必须重新向系统申请焦点并清除被动暂停标记
        assertTrue(session.onManualResume());
        assertEquals(2, host.focusRequests);
        assertFalse(session.isPausedByTransientLoss());
        assertEquals(AudioPreviewController.State.PLAYING, session.state());

        // 若随后用户再次手动暂停，延迟到达的 AUDIOFOCUS_GAIN 不得触发自动续播
        session.onManualPause();
        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(host.playerPlaying);
    }

    @Test
    public void becomingNoisy_pausesAbandonsFocusUnregistersReceiverAndNeverAutoResumes() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        session.onBecomingNoisy();

        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(host.playerPlaying);
        assertFalse(session.hasAudioFocus());
        assertFalse(session.isFocusRequestActive());
        assertFalse(session.isPausedByTransientLoss());
        assertFalse(session.isNoisyReceiverRegistered());
        assertEquals(1, host.focusAbandons);
        assertEquals(1, host.noisyUnregistrations);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(host.playerPlaying);
    }

    @Test
    public void manualPause_abandonsFocusUnregistersReceiverAndIgnoresLaterGain() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        session.onManualPause();

        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(host.playerPlaying);
        assertFalse(session.hasAudioFocus());
        assertFalse(session.isFocusRequestActive());
        assertFalse(session.isPausedByTransientLoss());
        assertFalse(session.isNoisyReceiverRegistered());
        assertEquals(1, host.focusAbandons);
        assertEquals(1, host.noisyUnregistrations);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(host.playerPlaying);
    }

    @Test
    public void stopDuringTransientPause_abandonsFocusAndReleasesPlayer() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        assertTrue(session.isFocusRequestActive());

        session.onReleasePlayer();
        session.setState(AudioPreviewController.State.IDLE);

        assertEquals(AudioPreviewController.State.IDLE, session.state());
        assertFalse(session.hasAudioFocus());
        assertFalse(session.isFocusRequestActive());
        assertFalse(session.isPausedByTransientLoss());
        assertFalse(session.isNoisyReceiverRegistered());
        assertEquals(1, host.focusAbandons);
        assertEquals(0, host.activePlayers);

        session.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertEquals(AudioPreviewController.State.IDLE, session.state());
    }

    @Test
    public void singlePlayerInstanceGuarantee_neverExceedsOneActivePlayer() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        // 切歌 / 重试前必须先释放旧播放器，确保任何时刻最多只存在 1 个活跃播放器实例
        session.onReleasePlayer();
        host.createPlayer();
        session.setState(AudioPreviewController.State.LOADING);
        session.onPreparedReady();

        session.onReleasePlayer();
        session.setState(AudioPreviewController.State.IDLE);

        assertEquals(2, host.createdPlayers);
        assertEquals(2, host.releasedPlayers);
        assertEquals(0, host.activePlayers);
        assertEquals(1, host.maxConcurrentPlayers);
    }

    @Test
    public void preparedWhenFocusDenied_staysPausedWithoutNoisyReceiver() {
        FakePlatformHost host = new FakePlatformHost();
        host.grantFocus = false;
        AudioPreviewController.FocusAudioSession session =
                new AudioPreviewController.FocusAudioSession(host);
        host.createPlayer();
        session.setState(AudioPreviewController.State.LOADING);

        session.onPreparedReady();

        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(host.playerPlaying);
        assertFalse(session.hasAudioFocus());
        assertFalse(session.isNoisyReceiverRegistered());
        assertEquals(0, host.noisyRegistrations);
    }

    @Test
    public void queueCompletion_abandonsFocusAndUnregistersNoisy() {
        FakePlatformHost host = new FakePlatformHost();
        AudioPreviewController.FocusAudioSession session = startPlaying(host);

        session.onQueueCompleted();

        assertEquals(AudioPreviewController.State.PAUSED, session.state());
        assertFalse(session.hasAudioFocus());
        assertFalse(session.isFocusRequestActive());
        assertFalse(session.isNoisyReceiverRegistered());
        assertEquals(1, host.focusAbandons);
        assertEquals(1, host.noisyUnregistrations);
    }
}
