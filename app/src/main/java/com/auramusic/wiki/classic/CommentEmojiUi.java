package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 原版 MD3E 评论与固定评论界面的官方表情面板与内联 {@link ImageSpan} 渲染工具。
 *
 * <p>与 COUI 侧共用 {@link CommentEmojiRegistry} 与 {@link CoverLoader} 三级缓存，
 * 保证两套界面在表情分组、发送协议、内联显示与原子退格行为上完全一致。
 */
final class CommentEmojiUi {

    private static final AtomicInteger RENDER_GEN = new AtomicInteger(1);

    private CommentEmojiUi() {
    }

    // ------------------------------------------------------------------
    // 内联表情 ImageSpan 渲染（API 26+ 垂直居中）
    // ------------------------------------------------------------------

    static void bindEmojiText(TextView tv, String prefix,
                              @Nullable String richContent,
                              @Nullable String plainContent,
                              @Nullable Map<String, CommentEmojiRegistry.EmojiEntry> cloudCatalog) {
        String safePrefix = prefix == null ? "" : prefix;
        String safePlain = plainContent == null ? "" : plainContent;
        if (!CommentEmojiRegistry.hasRenderableCandidate(richContent, safePlain)) {
            tv.setTag(R.id.comment_emoji_render_gen, null);
            tv.setText(safePrefix + safePlain);
            return;
        }
        List<CommentEmojiRegistry.TextSegment> segments =
                CommentEmojiRegistry.parseInlineSegments(richContent, safePlain, cloudCatalog);
        boolean hasEmoji = false;
        for (CommentEmojiRegistry.TextSegment seg : segments) {
            if (seg.isEmoji) {
                hasEmoji = true;
                break;
            }
        }
        if (!hasEmoji) {
            tv.setTag(R.id.comment_emoji_render_gen, null);
            tv.setText(safePrefix + safePlain);
            return;
        }
        int gen = RENDER_GEN.incrementAndGet();
        tv.setTag(R.id.comment_emoji_render_gen, gen);
        int emojiHeightPx = Math.max(28, Math.round(tv.getTextSize() * 1.50f));
        int decodeTargetPx = Math.max(64, Math.min(128, emojiHeightPx));
        Set<String> pendingUrls = applySpansSync(tv, safePrefix, segments, emojiHeightPx, decodeTargetPx);
        if (!pendingUrls.isEmpty()) {
            for (String url : pendingUrls) {
                CoverLoader.get().loadBitmapAsync(url, decodeTargetPx, loaded -> {
                    if (loaded == null || loaded.isRecycled()) {
                        return;
                    }
                    Object tag = tv.getTag(R.id.comment_emoji_render_gen);
                    if (tag instanceof Integer && ((Integer) tag) == gen) {
                        applySpansSync(tv, safePrefix, segments, emojiHeightPx, decodeTargetPx);
                    }
                });
            }
        }
    }

    private static Set<String> applySpansSync(TextView tv,
                                              String prefix,
                                              List<CommentEmojiRegistry.TextSegment> segments,
                                              int emojiHeightPx,
                                              int decodeTargetPx) {
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        if (!prefix.isEmpty()) {
            ssb.append(prefix);
        }
        Set<String> missingUrls = null;
        int padH = Math.max(2, dp(tv.getContext(), 1));
        int classicHeightPx = Math.max(24, Math.round(tv.getTextSize() * 1.34f));
        for (CommentEmojiRegistry.TextSegment seg : segments) {
            if (!seg.isEmoji) {
                ssb.append(seg.text);
                continue;
            }
            int start = ssb.length();
            ssb.append(seg.text);
            int end = ssb.length();
            Bitmap bmp = CoverLoader.get().cachedBitmapOrFallback(seg.imageUrl, decodeTargetPx);
            if (bmp != null && !bmp.isRecycled()) {
                BitmapDrawable drawable = new BitmapDrawable(tv.getResources(), bmp);
                int h = seg.isClassic ? classicHeightPx : emojiHeightPx;
                int w = Math.max(h, Math.round(h * seg.aspectRatio));
                drawable.setBounds(0, 0, w, h);
                ssb.setSpan(new CenteredImageSpan(drawable, padH), start, end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (CoverLoader.canLoad(seg.imageUrl)) {
                if (missingUrls == null) {
                    missingUrls = new LinkedHashSet<>();
                }
                missingUrls.add(seg.imageUrl);
            }
        }
        tv.setText(ssb);
        return missingUrls == null ? Collections.<String>emptySet() : missingUrls;
    }

    /** 兼容 API 26–37 的行内垂直居中表情 ImageSpan。 */
    private static final class CenteredImageSpan extends ImageSpan {
        private final int horizontalPad;

        CenteredImageSpan(@NonNull Drawable drawable, int horizontalPad) {
            super(drawable);
            this.horizontalPad = horizontalPad;
        }

        @Override
        public int getSize(@NonNull Paint paint, CharSequence text, int start, int end,
                           @Nullable Paint.FontMetricsInt fm) {
            Rect rect = getDrawable().getBounds();
            if (fm != null) {
                Paint.FontMetricsInt pfm = paint.getFontMetricsInt();
                int opticalDownPx = Math.round(paint.getTextSize() * 0.06f);
                int center = (pfm.ascent + pfm.descent) / 2 + opticalDownPx;
                int half = rect.height() / 2;
                int topNeed = center - half;
                int bottomNeed = center + half;
                if (topNeed < pfm.ascent) {
                    fm.ascent = topNeed;
                    fm.top = Math.min(pfm.top, topNeed);
                }
                if (bottomNeed > pfm.descent) {
                    fm.descent = bottomNeed;
                    fm.bottom = Math.max(pfm.bottom, bottomNeed);
                }
            }
            return rect.right + horizontalPad * 2;
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, @NonNull Paint paint) {
            Drawable d = getDrawable();
            canvas.save();
            Paint.FontMetricsInt fm = paint.getFontMetricsInt();
            int opticalDownPx = Math.round(paint.getTextSize() * 0.06f);
            int centerY = y + (fm.ascent + fm.descent) / 2 + opticalDownPx;
            int transY = centerY - d.getBounds().height() / 2;
            canvas.translate(x + horizontalPad, transY);
            d.draw(canvas);
            canvas.restore();
        }
    }

    // ------------------------------------------------------------------
    // 输入框原地内联表情装饰器（零重复预览条 + 系统输入法原子退格）
    // ------------------------------------------------------------------

    static final class InlineInputDecorator implements TextWatcher {
        private final TextInputEditText edit;
        private final int padH;
        private final Set<String> failedUrls = new LinkedHashSet<>();
        private Map<String, CommentEmojiRegistry.EmojiEntry> cloudCatalog = Collections.emptyMap();
        private boolean applying = false;
        private String preEditText = "";
        private int preSelStart = -1;
        private int preSelEnd = -1;
        private boolean pendingSingleDelete = false;

        InlineInputDecorator(TextInputEditText edit) {
            this.edit = edit;
            this.padH = Math.max(1, dp(edit.getContext(), 1));
            edit.addTextChangedListener(this);
        }

        void updateCatalog(@Nullable Map<String, CommentEmojiRegistry.EmojiEntry> catalog) {
            this.cloudCatalog = catalog == null ? Collections.<String, CommentEmojiRegistry.EmojiEntry>emptyMap()
                    : catalog;
            decorate(edit.getEditableText());
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            if (applying) {
                return;
            }
            pendingSingleDelete = (count == 1 && after == 0);
            if (pendingSingleDelete && s != null) {
                preEditText = s.toString();
                preSelStart = edit.getSelectionStart();
                preSelEnd = edit.getSelectionEnd();
            } else {
                preEditText = "";
                preSelStart = -1;
                preSelEnd = -1;
            }
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
            // 不需要
        }

        @Override
        public void afterTextChanged(Editable s) {
            if (s == null || applying) {
                return;
            }
            if (pendingSingleDelete && !preEditText.isEmpty()) {
                pendingSingleDelete = false;
                int compStart = BaseInputConnection.getComposingSpanStart(s);
                int compEnd = BaseInputConnection.getComposingSpanEnd(s);
                if (compStart < 0 || compEnd <= compStart) {
                    int newStart = edit.getSelectionStart();
                    int newEnd = edit.getSelectionEnd();
                    CommentEmojiRegistry.EditResult resolved =
                            CommentEmojiRegistry.resolveAtomicTextEdit(
                                    preEditText, preSelStart, preSelEnd,
                                    s.toString(), newStart, newEnd, cloudCatalog);
                    if (resolved != null) {
                        applying = true;
                        try {
                            s.replace(0, s.length(), resolved.text);
                            edit.setSelection(Math.max(0, Math.min(resolved.cursor, s.length())));
                        } finally {
                            applying = false;
                        }
                    }
                }
            }
            decorate(s);
        }

        void decorate(@Nullable Editable s) {
            if (s == null || applying) {
                return;
            }
            applying = true;
            try {
                CenteredImageSpan[] oldImgs = s.getSpans(0, s.length(), CenteredImageSpan.class);
                for (CenteredImageSpan sp : oldImgs) {
                    s.removeSpan(sp);
                }
                String raw = s.toString();
                List<CommentEmojiRegistry.TokenMatch> matches =
                        CommentEmojiRegistry.findTokenMatches(raw, cloudCatalog);
                if (matches.isEmpty()) {
                    return;
                }
                int compStart = BaseInputConnection.getComposingSpanStart(s);
                int compEnd = BaseInputConnection.getComposingSpanEnd(s);
                int cloudHeightPx = Math.max(28, Math.round(edit.getTextSize() * 1.48f));
                int classicHeightPx = Math.max(24, Math.round(edit.getTextSize() * 1.32f));
                int decodeTargetPx = Math.max(64, Math.min(128, cloudHeightPx));
                Set<String> pendingUrls = null;
                for (CommentEmojiRegistry.TokenMatch m : matches) {
                    if (m.start < 0 || m.end > s.length() || m.start >= m.end) {
                        continue;
                    }
                    if (compStart >= 0 && compEnd > compStart
                            && m.start < compEnd && m.end > compStart) {
                        continue;
                    }
                    if (!m.entry.imageUrl.isEmpty()) {
                        Bitmap bmp = CoverLoader.get().cachedBitmapOrFallback(m.entry.imageUrl, decodeTargetPx);
                        int h = m.entry.isClassic() ? classicHeightPx : cloudHeightPx;
                        int w = Math.max(h, Math.round(h * m.entry.aspectRatio()));
                        if (bmp != null && !bmp.isRecycled()) {
                            BitmapDrawable drawable = new BitmapDrawable(edit.getResources(), bmp);
                            drawable.setBounds(0, 0, w, h);
                            s.setSpan(new CenteredImageSpan(drawable, padH), m.start, m.end,
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        } else if (CoverLoader.canLoad(m.entry.imageUrl)
                                && !failedUrls.contains(m.entry.imageUrl)) {
                            // 加载期间使用轻量圆角占位图，避免先闪出 [短码] 纯文本再变成表情
                            android.graphics.drawable.GradientDrawable ph =
                                    new android.graphics.drawable.GradientDrawable();
                            ph.setCornerRadius(h * 0.35f);
                            ph.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(
                                    MaterialColors.getColor(edit,
                                            com.google.android.material.R.attr.colorOnSurfaceVariant),
                                    48));
                            ph.setBounds(0, 0, w, h);
                            s.setSpan(new CenteredImageSpan(ph, padH), m.start, m.end,
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            if (pendingUrls == null) {
                                pendingUrls = new LinkedHashSet<>();
                            }
                            pendingUrls.add(m.entry.imageUrl);
                        }
                    }
                }
                if (pendingUrls != null) {
                    for (String url : pendingUrls) {
                        CoverLoader.get().loadBitmapAsync(url, decodeTargetPx, loaded -> {
                            if (loaded != null && !loaded.isRecycled()) {
                                failedUrls.remove(url);
                            } else {
                                failedUrls.add(url);
                            }
                            if (edit.isAttachedToWindow()) {
                                decorate(edit.getEditableText());
                            }
                        });
                    }
                }
            } finally {
                applying = false;
            }
        }
    }

    // ------------------------------------------------------------------
    // 原版 MD3E 折叠式表情面板
    // ------------------------------------------------------------------

    static final class PickerController {
        final LinearLayout toggleChip;
        final LinearLayout panelView;

        private final Activity activity;
        private final TextInputEditText edit;
        private final ImageView toggleIcon;
        private final TextView toggleLabel;
        private final LinearLayout tabStrip;
        private final ImageView backspaceBtn;
        private final TextView hintView;
        private final RecyclerView gridView;
        private final EmojiGridAdapter adapter;
        private final int cellTargetPx;
        @Nullable
        private final Runnable onVisibilityChanged;

        private List<CommentEmojiRegistry.EmojiGroup> groups = Collections.emptyList();
        private Map<String, CommentEmojiRegistry.EmojiEntry> cloudCatalog = Collections.emptyMap();
        private String selectedGroupId = "";
        private boolean loadingCloud = false;
        private boolean visible = false;

        PickerController(Activity activity, TextInputEditText edit,
                         @Nullable Runnable onVisibilityChanged) {
            this.activity = activity;
            this.edit = edit;
            this.onVisibilityChanged = onVisibilityChanged;
            this.cellTargetPx = Math.max(64, Math.min(144, dp(activity, 40)));

            // 1. 开关胶囊按钮
            toggleChip = new LinearLayout(activity);
            toggleChip.setOrientation(LinearLayout.HORIZONTAL);
            toggleChip.setGravity(Gravity.CENTER_VERTICAL);
            toggleChip.setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4));

            toggleIcon = new ImageView(activity);
            toggleIcon.setImageResource(R.drawable.ic_comment_emoji);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                    dp(activity, 15), dp(activity, 15));
            iconLp.rightMargin = dp(activity, 4);
            toggleChip.addView(toggleIcon, iconLp);

            toggleLabel = new TextView(activity);
            toggleLabel.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
            toggleChip.addView(toggleLabel);
            toggleChip.setOnClickListener(v -> {
                HapticsManager.tap(v);
                toggle();
            });

            // 2. 折叠表情面板
            panelView = new LinearLayout(activity);
            panelView.setOrientation(LinearLayout.VERTICAL);
            panelView.setBackground(SheetChrome.rounded(panelView,
                    com.google.android.material.R.attr.colorSurfaceContainerHigh, 14));
            panelView.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));
            panelView.setVisibility(View.GONE);

            LinearLayout header = new LinearLayout(activity);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            panelView.addView(header, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            HorizontalScrollView tabScroll = new HorizontalScrollView(activity);
            tabScroll.setHorizontalScrollBarEnabled(false);
            tabStrip = new LinearLayout(activity);
            tabStrip.setOrientation(LinearLayout.HORIZONTAL);
            tabStrip.setGravity(Gravity.CENTER_VERTICAL);
            tabScroll.addView(tabStrip);
            header.addView(tabScroll, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            backspaceBtn = new ImageView(activity);
            backspaceBtn.setImageResource(R.drawable.ic_comment_backspace);
            backspaceBtn.setContentDescription(activity.getString(R.string.comment_emoji_backspace));
            backspaceBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            backspaceBtn.setBackground(SheetChrome.rounded(backspaceBtn,
                    com.google.android.material.R.attr.colorSurfaceContainerHighest, 10));
            backspaceBtn.setPadding(dp(activity, 9), dp(activity, 5), dp(activity, 9), dp(activity, 5));
            backspaceBtn.setColorFilter(MaterialColors.getColor(backspaceBtn,
                    com.google.android.material.R.attr.colorOnSurface));
            LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(
                    dp(activity, 36), dp(activity, 28));
            bsLp.leftMargin = dp(activity, 6);
            backspaceBtn.setOnClickListener(v -> {
                HapticsManager.tap(v);
                performBackspace();
            });
            header.addView(backspaceBtn, bsLp);

            hintView = new TextView(activity);
            hintView.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
            hintView.setTextColor(MaterialColors.getColor(hintView,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hintLp.topMargin = dp(activity, 4);
            hintView.setVisibility(View.GONE);
            panelView.addView(hintView, hintLp);

            gridView = new RecyclerView(activity);
            gridView.setOverScrollMode(View.OVER_SCROLL_NEVER);
            gridView.setNestedScrollingEnabled(true);
            adapter = new EmojiGridAdapter(activity, cellTargetPx, entry -> {
                HapticsManager.tap(panelView);
                insertEmoji(entry);
            });
            boolean landscape = isLandscape(activity);
            gridView.setLayoutManager(new GridLayoutManager(activity, landscape ? 10 : 7));
            gridView.setAdapter(adapter);
            LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, landscape ? 124 : 196));
            gridLp.topMargin = dp(activity, 6);
            panelView.addView(gridView, gridLp);

            // 点击输入框时立即恢复软键盘并收起表情面板，光标准确落到点击处
            edit.setOnTouchListener((v, event) -> {
                if (visible && event.getAction() == MotionEvent.ACTION_DOWN) {
                    hide();
                }
                return false;
            });

            syncToggleStyle();
        }

        boolean isVisible() {
            return visible;
        }

        void toggle() {
            if (visible) {
                hide();
                showIme();
            } else {
                show();
            }
        }

        void show() {
            if (visible) {
                return;
            }
            // 抑制软键盘但保留焦点与闪烁光标，选择表情时直接插入当前光标位置
            edit.setShowSoftInputOnFocus(false);
            hideImeKeepingCursor();
            if (!edit.hasFocus()) {
                edit.requestFocus();
                Editable text = edit.getText();
                if (text != null && edit.getSelectionStart() < 0) {
                    edit.setSelection(text.length());
                }
            }
            edit.setCursorVisible(true);
            visible = true;
            panelView.setVisibility(View.VISIBLE);
            syncToggleStyle();
            preloadActiveGroup();
            if (onVisibilityChanged != null) {
                onVisibilityChanged.run();
            }
        }

        void hide() {
            edit.setShowSoftInputOnFocus(true);
            if (!visible) {
                return;
            }
            visible = false;
            panelView.setVisibility(View.GONE);
            syncToggleStyle();
            if (onVisibilityChanged != null) {
                onVisibilityChanged.run();
            }
        }

        void updateGroups(@Nullable Map<String, CommentEmojiRegistry.EmojiEntry> cloudCatalog,
                          boolean loadingCloud) {
            this.cloudCatalog = cloudCatalog == null
                    ? Collections.<String, CommentEmojiRegistry.EmojiEntry>emptyMap()
                    : cloudCatalog;
            this.loadingCloud = loadingCloud;
            this.groups = CommentEmojiRegistry.buildPickerGroups(cloudCatalog);
            if (!groups.isEmpty() && findGroup(selectedGroupId) == null) {
                selectedGroupId = groups.get(0).id;
            }
            rebuildTabsAndGrid();
        }

        private void rebuildTabsAndGrid() {
            tabStrip.removeAllViews();
            CommentEmojiRegistry.EmojiGroup active = findGroup(selectedGroupId);
            if (active == null && !groups.isEmpty()) {
                active = groups.get(0);
                selectedGroupId = active.id;
            }
            for (int i = 0; i < groups.size(); i++) {
                final CommentEmojiRegistry.EmojiGroup g = groups.get(i);
                boolean selected = active != null && g.id.equals(active.id);
                TextView tab = new TextView(activity);
                tab.setText(g.title);
                tab.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
                int bgAttr = selected
                        ? com.google.android.material.R.attr.colorSecondaryContainer
                        : com.google.android.material.R.attr.colorSurfaceContainerHighest;
                int fgAttr = selected
                        ? com.google.android.material.R.attr.colorOnSecondaryContainer
                        : com.google.android.material.R.attr.colorOnSurfaceVariant;
                tab.setBackground(SheetChrome.rounded(tab, bgAttr, 10));
                tab.setTextColor(MaterialColors.getColor(tab, fgAttr));
                tab.setPadding(dp(activity, 10), dp(activity, 5), dp(activity, 10), dp(activity, 5));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i > 0) {
                    lp.leftMargin = dp(activity, 6);
                }
                tab.setOnClickListener(v -> {
                    HapticsManager.tap(v);
                    if (!g.id.equals(selectedGroupId)) {
                        selectedGroupId = g.id;
                        rebuildTabsAndGrid();
                        gridView.scrollToPosition(0);
                        preloadActiveGroup();
                    }
                });
                tabStrip.addView(tab, lp);
            }
            if (active != null) {
                int cols = isLandscape(activity)
                        ? Math.min(10, active.spanCount + 3) : active.spanCount;
                RecyclerView.LayoutManager lm = gridView.getLayoutManager();
                if (lm instanceof GridLayoutManager) {
                    ((GridLayoutManager) lm).setSpanCount(cols);
                } else {
                    gridView.setLayoutManager(new GridLayoutManager(activity, cols));
                }
                adapter.submit(active.items, cols, "classic".equals(active.id));
                if (loadingCloud && groups.size() <= 1) {
                    hintView.setText(R.string.comment_emoji_loading_cloud);
                    hintView.setVisibility(View.VISIBLE);
                } else if (active.vipHint) {
                    hintView.setText(R.string.comment_emoji_vip_hint);
                    hintView.setVisibility(View.VISIBLE);
                } else {
                    hintView.setVisibility(View.GONE);
                }
                if (visible) {
                    preloadActiveGroup();
                }
            }
        }

        private void preloadActiveGroup() {
            CommentEmojiRegistry.EmojiGroup active = findGroup(selectedGroupId);
            if (active == null || active.items.isEmpty()) {
                return;
            }
            int limit = Math.min(28, active.items.size());
            List<String> urls = new ArrayList<>(limit);
            for (int i = 0; i < limit; i++) {
                CommentEmojiRegistry.EmojiEntry item = active.items.get(i);
                if (!item.imageUrl.isEmpty()) {
                    urls.add(item.imageUrl);
                }
            }
            if (!urls.isEmpty()) {
                CoverLoader.get().preload(urls, cellTargetPx);
            }
        }

        @Nullable
        private CommentEmojiRegistry.EmojiGroup findGroup(String id) {
            for (CommentEmojiRegistry.EmojiGroup g : groups) {
                if (g.id.equals(id)) {
                    return g;
                }
            }
            return null;
        }

        private void insertEmoji(CommentEmojiRegistry.EmojiEntry entry) {
            Editable editable = edit.getText();
            String current = editable == null ? "" : editable.toString();
            int start = edit.getSelectionStart();
            int end = edit.getSelectionEnd();
            if (start > end) {
                int tmp = start;
                start = end;
                end = tmp;
            }
            if (editable != null && start >= 0 && end <= editable.length()) {
                String token = entry.shortcode();
                editable.replace(start, end, token);
                edit.setSelection(Math.min(start + token.length(), editable.length()));
            } else {
                CommentEmojiRegistry.EditResult res =
                        CommentEmojiRegistry.insertEmojiToken(current, start, end, entry.name);
                edit.setText(res.text);
                edit.setSelection(res.cursor);
            }
            if (!edit.hasFocus()) {
                edit.requestFocus();
            }
            edit.setCursorVisible(true);
        }

        private void performBackspace() {
            Editable editable = edit.getText();
            String current = editable == null ? "" : editable.toString();
            if (current.isEmpty()) {
                return;
            }
            int start = edit.getSelectionStart();
            int end = edit.getSelectionEnd();
            if (start >= 0 && end > start && editable != null) {
                editable.delete(start, end);
                edit.setSelection(Math.min(start, editable.length()));
                return;
            }
            CommentEmojiRegistry.EditResult res =
                    CommentEmojiRegistry.deleteLastTokenOrChar(current, start, cloudCatalog);
            if (editable != null) {
                editable.replace(0, editable.length(), res.text);
                edit.setSelection(Math.min(res.cursor, editable.length()));
            } else {
                edit.setText(res.text);
                edit.setSelection(res.cursor);
            }
        }

        private void syncToggleStyle() {
            toggleLabel.setText(visible ? R.string.comment_emoji_hide : R.string.comment_emoji_toggle);
            int bgAttr = visible
                    ? com.google.android.material.R.attr.colorSecondaryContainer
                    : com.google.android.material.R.attr.colorSurfaceContainerHighest;
            int fgColor = MaterialColors.getColor(toggleChip, visible
                    ? androidx.appcompat.R.attr.colorPrimary
                    : com.google.android.material.R.attr.colorOnSurfaceVariant);
            toggleChip.setBackground(SheetChrome.rounded(toggleChip, bgAttr, 8));
            toggleLabel.setTextColor(fgColor);
            toggleIcon.setColorFilter(fgColor);
        }

        private void hideImeKeepingCursor() {
            InputMethodManager imm = (InputMethodManager)
                    activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && edit.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(edit.getWindowToken(), 0);
            }
        }

        private void showIme() {
            edit.requestFocus();
            InputMethodManager imm = (InputMethodManager)
                    activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT);
            }
        }
    }

    private static boolean isLandscape(Context context) {
        Configuration cfg = context.getResources().getConfiguration();
        return cfg.orientation == Configuration.ORIENTATION_LANDSCAPE
                || cfg.screenHeightDp < 480;
    }

    private interface OnEmojiPick {
        void onPick(CommentEmojiRegistry.EmojiEntry entry);
    }

    private static final class EmojiGridAdapter extends RecyclerView.Adapter<EmojiGridAdapter.Holder> {
        private final Context context;
        private final int cellTargetPx;
        private final OnEmojiPick onPick;
        private List<CommentEmojiRegistry.EmojiEntry> items = Collections.emptyList();
        private int spanCount = 7;
        private boolean classicGroup = false;

        EmojiGridAdapter(Context context, int cellTargetPx, OnEmojiPick onPick) {
            this.context = context;
            this.cellTargetPx = cellTargetPx;
            this.onPick = onPick;
        }

        void submit(List<CommentEmojiRegistry.EmojiEntry> next, int spanCount, boolean classicGroup) {
            this.items = next == null ? Collections.<CommentEmojiRegistry.EmojiEntry>emptyList() : next;
            this.spanCount = spanCount;
            this.classicGroup = classicGroup;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            FrameLayout cell = new FrameLayout(context);
            int height = dp(context, spanCount >= 7 ? 40 : 44);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, height);
            int margin = dp(context, 1);
            lp.setMargins(margin, dp(context, 2), margin, dp(context, 2));
            cell.setLayoutParams(lp);
            int pad = dp(context, spanCount >= 7 ? 4 : 3);
            cell.setPadding(pad, pad, pad, pad);

            android.util.TypedValue ripple = new android.util.TypedValue();
            if (context.getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
                Drawable bg = ContextCompat.getDrawable(context, ripple.resourceId);
                cell.setForeground(bg);
            }

            TextView fallback = new TextView(context);
            fallback.setTextSize(10f);
            fallback.setGravity(Gravity.CENTER);
            fallback.setMaxLines(1);
            fallback.setEllipsize(android.text.TextUtils.TruncateAt.END);
            fallback.setTextColor(MaterialColors.getColor(fallback,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            cell.addView(fallback, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            ImageView iv = new ImageView(context);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cell.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            return new Holder(cell, iv, fallback);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            CommentEmojiRegistry.EmojiEntry entry = items.get(position);
            holder.itemView.setContentDescription(entry.name);
            int pad = dp(context, classicGroup ? 8 : (spanCount >= 7 ? 4 : 3));
            holder.itemView.setPadding(pad, pad, pad, pad);
            holder.image.setVisibility(View.VISIBLE);
            holder.fallback.setTextSize(10f);
            holder.fallback.setText(entry.name);
            Bitmap cached = CoverLoader.get().cachedBitmapOrFallback(entry.imageUrl, cellTargetPx);
            if (cached != null && !cached.isRecycled()) {
                holder.fallback.setVisibility(View.INVISIBLE);
                holder.image.setTag(entry.imageUrl);
                holder.image.setImageBitmap(cached);
            } else {
                holder.fallback.setVisibility(View.VISIBLE);
                CoverLoader.get().load(holder.image, entry.imageUrl, cellTargetPx, ok -> {
                    if (ok && entry.imageUrl.equals(holder.image.getTag())) {
                        holder.fallback.setVisibility(View.INVISIBLE);
                    }
                });
            }
            holder.itemView.setOnClickListener(v -> onPick.onPick(entry));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ImageView image;
            final TextView fallback;

            Holder(View itemView, ImageView image, TextView fallback) {
                super(itemView);
                this.image = image;
                this.fallback = fallback;
            }
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
