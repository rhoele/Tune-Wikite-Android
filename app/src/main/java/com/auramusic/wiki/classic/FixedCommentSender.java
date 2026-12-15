package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 固定评论快捷发送。
 *
 * <p>语义是「点一下即发布」：不进入编辑页、不预填待提交。目标类型严格按按钮决定
 * （专辑只能是专辑、单曲只能是单曲），目标 ID 缺失或内容为空时不发请求。
 *
 * <p>防重复：{@link #BUSY} 保证同一时刻只有一次提交；请求期间再次点击只提示
 * 「正在发布」，不会产生第二条评论。
 */
final class FixedCommentSender {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "fixed-comment");
        thread.setDaemon(true);
        return thread;
    });

    private static final AtomicBoolean BUSY = new AtomicBoolean(false);

    private FixedCommentSender() {
    }

    /**
     * @param album    true 发布专辑固定评论，false 发布单曲固定评论
     * @param targetId 专辑 / 单曲 ID
     * @param name     目标名称，仅用于成功提示
     */
    static void send(Activity activity, boolean album, long targetId, String name) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        View anchor = anchor(activity);
        if (targetId <= 0L) {
            Feedback.show(anchor, R.string.comment_target_missing);
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.show(anchor, R.string.comment_need_login);
            return;
        }
        String content = WikiPrefs.fixedComment(activity, album);
        if (content.trim().isEmpty()) {
            Class<?> targetSettings = AppearanceManager.isCoui(activity)
                    ? CouiContributionSettingsActivity.class
                    : ContributionSettingsActivity.class;
            Feedback.action(anchor, R.string.comment_fixed_empty,
                    R.string.comment_open_settings,
                    () -> activity.startActivity(new Intent(activity, targetSettings)));
            return;
        }
        if (!BUSY.compareAndSet(false, true)) {
            Feedback.show(anchor, R.string.comment_fixed_sending);
            return;
        }
        // 与评论抽屉共用同一套节流，避免绕过界面连续发固定评论
        CommentRateLimiter.Status status = CommentRateLimiter.status(activity);
        if (status.blocked()) {
            BUSY.set(false);
            Feedback.show(anchor, CommentRateLimiter.message(activity, status));
            return;
        }
        Feedback.show(anchor, R.string.comment_fixed_sending);
        Http.CancelToken token = new Http.CancelToken();
        String threadId = album
                ? MusicApiClient.albumThreadId(targetId) : MusicApiClient.songThreadId(targetId);

        IO.execute(() -> {
            String error = null;
            final boolean[] needLogin = {false};
            try {
                MusicApiClient.postComment(activity, threadId, content, token);
            } catch (WikiException e) {
                needLogin[0] = e.getKind() == WikiException.Kind.NO_CREDENTIAL;
                error = describe(activity, e);
            } catch (Exception e) {
                error = e.getMessage();
            } finally {
                BUSY.set(false);
            }
            if (error == null) {
                CommentRateLimiter.onSent(activity);
            } else if (error.contains("频繁")) {
                CommentRateLimiter.onThrottled(activity);
            }
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                String type = activity.getString(album
                        ? R.string.comment_label_album : R.string.comment_label_song);
                String target = name == null || name.trim().isEmpty()
                        ? type : type + "《" + name.trim() + "》";
                if (failure == null) {
                    Feedback.show(anchor, activity.getString(
                            R.string.comment_fixed_sent, target));
                } else if (needLogin[0]) {
                    Feedback.action(anchor, activity.getString(
                            R.string.comment_fixed_failed, failure), R.string.comment_go_login,
                            () -> activity.startActivity(
                                    new Intent(activity, LoginActivity.class)));
                } else {
                    Feedback.showLong(anchor, activity.getString(
                            R.string.comment_fixed_failed, failure));
                }
            });
        });
    }

    private static String describe(Activity activity, WikiException e) {
        if (e == null) {
            return activity.getString(R.string.comment_error, "");
        }
        if (e.getKind() == WikiException.Kind.NO_CREDENTIAL) {
            String message = e.getMessage();
            return message == null || message.trim().isEmpty()
                    ? activity.getString(R.string.comment_need_login) : message;
        }
        String message = e.getMessage();
        return message == null || message.trim().isEmpty()
                ? activity.getString(R.string.playlist_error) : message;
    }

    private static View anchor(Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        return content != null ? content : activity.getWindow().getDecorView();
    }
}
