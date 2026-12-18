package com.auramusic.wiki.classic;

import android.content.Context;
import android.util.Log;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;

/**
 * FCM 入口。
 *
 * <p>Firebase 采用「条件化接入」：只有 {@code app/google-services.json} 存在时，
 * gradle 才会应用 google-services 插件并注入 Firebase 资源。因此这里必须先判断
 * {@link FirebaseApp} 是否已初始化，未配置时安静跳过，不能抛异常影响启动。
 */
public final class FcmManager {

    private static final String TAG = "WikiFcm";

    private FcmManager() {
    }

    /**
     * 当前构建是否启用了远程 FCM 推送能力（纯逻辑判定，便于单测）。
     *
     * <p>v1.3.0 方案 A 默认关闭公开远程推送：仅当构建显式开启 {@code BuildConfig.FCM_ENABLED}
     * 且注入了非空服务端地址时才允许初始化或拉取令牌。
     */
    public static boolean isFeatureEnabled(boolean buildEnabled, String serverBaseUrl) {
        return buildEnabled && serverBaseUrl != null && !serverBaseUrl.trim().isEmpty();
    }

    /** 当前构建的远程 FCM 能力总开关。 */
    public static boolean isFeatureEnabled() {
        return isFeatureEnabled(BuildConfig.FCM_ENABLED, BuildConfig.FCM_SERVER_BASE_URL);
    }

    /** Firebase 是否已启用且完成初始化（须同时满足构建开关与 FirebaseApp 已就绪） */
    public static boolean isConfigured(Context context) {
        if (context == null || !isFeatureEnabled()) {
            return false;
        }
        try {
            return !FirebaseApp.getApps(context.getApplicationContext()).isEmpty();
        } catch (Throwable t) {
            // 未配置时部分 Firebase 版本会抛 IllegalStateException
            return false;
        }
    }

    /**
     * 获取并上报当前令牌。
     *
     * <p>调用时机：应用启动（{@link WikiApp#onCreate}）与登录态变化后。
     * 未启用远程推送时直接安静返回，不触发 Firebase 网络请求或 FIS_AUTH_ERROR。
     */
    public static void ensureToken(Context context) {
        if (context == null || !isFeatureEnabled()) {
            return;
        }
        final Context app = context.getApplicationContext();
        if (!isConfigured(app)) {
            Log.i(TAG, "Firebase 未配置（缺少 google-services.json），跳过令牌获取");
            return;
        }
        try {
            FirebaseMessaging.getInstance().getToken()
                    .addOnSuccessListener(token -> FcmTokenUploader.upload(app, token))
                    .addOnFailureListener(e -> Log.w(TAG, "获取 FCM 令牌失败", e));
        } catch (Throwable t) {
            Log.w(TAG, "FCM 初始化异常，已忽略", t);
        }
    }
}
