package com.auramusic.wiki.classic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 艺人选择面板。
 *
 * <p>空关键词时优先展示 {@code suggestions}（即用户刚移除 / 上轮提交的艺人），
 * 使「移除后作为首选项可被再次填回去」；输入关键词后改为服务端搜索。
 * 列表渲染与上传页的一级实时搜索共用 {@link ArtistResultAdapter}，头像走同一套缓存。
 *
 * <p>Stage 16：由 {@code AlertDialog} 改为 M3 {@link BottomSheetDialog} ——
 * 搜索框 + 结果列表属于「选择型」场景，底部抽屉能保留更多列表空间，
 * 也符合 Expressive 的模态层级（对话框只留给确认 / 破坏性操作）。
 */
final class ArtistPickerDialog {

    interface OnPick {
        void onPick(AlbumDraft.Artist artist);
    }

    private ArtistPickerDialog() {
    }

    static void show(Context context, List<AlbumDraft.Artist> suggestions, OnPick onPick) {
        View root = LayoutInflater.from(context).inflate(R.layout.dialog_artist_picker, null);
        TextInputEditText search = root.findViewById(R.id.et_artist_search);
        RecyclerView list = root.findViewById(R.id.rv_artist_results);
        TextView empty = root.findViewById(R.id.tv_artist_empty);
        TextView suggestTitle = root.findViewById(R.id.tv_artist_suggest);
        LinearProgressIndicator progress = root.findViewById(R.id.pb_artist_search);

        final BottomSheetDialog[] holder = new BottomSheetDialog[1];
        ArtistResultAdapter adapter = new ArtistResultAdapter(artist -> {
            if (holder[0] != null) {
                holder[0].dismiss();
            }
            onPick.onPick(artist);
        });
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setAdapter(adapter);
        adapter.submit(suggestions);
        suggestTitle.setVisibility(suggestions.isEmpty() ? View.GONE : View.VISIBLE);

        final int maxListPx = Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.42f);
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
            if ((b - t) > maxListPx) {
                android.view.ViewGroup.LayoutParams lp = list.getLayoutParams();
                if (lp != null && lp.height != maxListPx) {
                    lp.height = maxListPx;
                    list.setLayoutParams(lp);
                }
            }
        });

        BottomSheetDialog dialog = new BottomSheetDialog(context);
        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        SheetChrome.configureImeResize(dialog);
        SheetChrome.applyBottomInset(root, 16, 8);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        holder[0] = dialog;
        dialog.show();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler main = new Handler(Looper.getMainLooper());
        // 请求序号：异步结果返回时若用户已继续输入，直接丢弃，避免旧结果覆盖新输入
        final int[] seq = {0};
        final Runnable[] pending = new Runnable[1];
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String keyword = s == null ? "" : s.toString().trim();
                final int token = ++seq[0];
                if (pending[0] != null) {
                    main.removeCallbacks(pending[0]);
                    pending[0] = null;
                }
                if (keyword.isEmpty()) {
                    progress.setVisibility(View.GONE);
                    empty.setVisibility(View.GONE);
                    suggestTitle.setVisibility(suggestions.isEmpty() ? View.GONE : View.VISIBLE);
                    adapter.submit(suggestions);
                    return;
                }
                suggestTitle.setVisibility(View.GONE);
                // 仅粘贴明确的「分享歌手」口令 / 艺人链接时自动解析选中；
                // 纯数字艺人 ID 与普通关键词统一走 320ms 防抖搜索，将精确 ID 匹配置顶供手动点击，
                // 避免逐字输入数字时不断触发自动选中关窗。
                final long linkId = WikiIdParser.parseArtistLinkId(keyword);
                final long pureId = linkId > 0 ? -1L : WikiIdParser.parsePureArtistId(keyword);
                pending[0] = () -> {
                    progress.setVisibility(View.VISIBLE);
                    empty.setVisibility(View.GONE);
                    executor.execute(() -> {
                        AlbumDraft.Artist linked = null;
                        List<AlbumDraft.Artist> results = null;
                        String error = null;
                        try {
                            if (linkId > 0) {
                                linked = NetEaseWikiClient.fetchArtist(
                                        context.getApplicationContext(), linkId, null);
                                if (linked == null) {
                                    error = context.getString(R.string.au_artist_link_failed);
                                }
                            } else {
                                List<AlbumDraft.Artist> combined = new ArrayList<>();
                                if (pureId > 0) {
                                    try {
                                        AlbumDraft.Artist exact = NetEaseWikiClient.fetchArtist(
                                                context.getApplicationContext(), pureId, null);
                                        if (exact != null) {
                                            combined.add(exact);
                                        }
                                    } catch (Exception ignored) {
                                        // 忽略纯数字 ID 精准查无结果
                                    }
                                }
                                try {
                                    List<AlbumDraft.Artist> searched = NetEaseWikiClient.searchArtists(
                                            context.getApplicationContext(), keyword, null);
                                    if (searched != null) {
                                        for (AlbumDraft.Artist artist : searched) {
                                            if (!combined.contains(artist)) {
                                                combined.add(artist);
                                            }
                                        }
                                    }
                                } catch (Exception searchEx) {
                                    if (combined.isEmpty()) {
                                        throw searchEx;
                                    }
                                }
                                results = combined;
                            }
                        } catch (Exception e) {
                            int fallback = linkId > 0
                                    ? R.string.au_artist_link_failed
                                    : R.string.au_artist_search_failed;
                            // 异常文案可能是 null，兜底给一句可读提示
                            error = TextUtils.isEmpty(e.getMessage())
                                    ? context.getString(fallback)
                                    : e.getMessage();
                        }
                        final AlbumDraft.Artist picked = linked;
                        final List<AlbumDraft.Artist> data = results;
                        final String message = error;
                        main.post(() -> {
                            if (token != seq[0]) {
                                // 已有更新的输入，丢弃这次结果
                                return;
                            }
                            progress.setVisibility(View.GONE);
                            if (picked != null) {
                                // 链接解析成功：直接按解析到的艺人完成选择
                                if (holder[0] != null) {
                                    holder[0].dismiss();
                                }
                                onPick.onPick(picked);
                                return;
                            }
                            if (data != null) {
                                empty.setVisibility(View.GONE);
                                // 与原 APK / 网页版一致：只要用户有输入，就始终保留
                                // 「直接添加『关键词』」入口，搜索结果显示在其下方。
                                adapter.submit(data, keyword);
                            } else {
                                adapter.submit(new ArrayList<>());
                                empty.setVisibility(View.VISIBLE);
                            }
                            if (message != null) {
                                Feedback.show(root, message);
                            }
                        });
                    });
                };
                main.postDelayed(pending[0], 320L);
            }
        });

        dialog.setOnDismissListener(d -> {
            main.removeCallbacksAndMessages(null);
            executor.shutdownNow();
        });
    }
}
