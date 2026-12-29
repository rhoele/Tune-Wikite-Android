package com.auramusic.wiki.classic;

import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.ImageViewCompat;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

/**
 * 「我的贡献」列表适配器（补全 G1：原先 renderList() 为空实现）。
 *
 * 特性：
 *   - 基于 {@link ListAdapter} + DiffUtil，增量更新不闪烁
 *   - 状态徽标颜色取自 MD3 语义色令牌，深浅色主题自动适配
 *   - 封面走 {@link CoverLoader}，带内存缓存与域名白名单
 *   - 时间格式化安全兜底，0 值显示「时间未知」
 */
public class ContributionAdapter extends ListAdapter<Contribution, ContributionAdapter.VH> {

    private static final String TAG = "ContributionAdapter";

    public interface OnItemClick {
        void onItemClick(Contribution item);
    }

    /** 长按条目（第二阶段：长按场景的触感与行为入口） */
    public interface OnItemLongClick {
        void onItemLongClick(Contribution item);
    }

    /** 卡片手势命中后的回调：把手势与解析出的动作一起交给上层执行。 */
    public interface OnCardGesture {
        void onCardGesture(Contribution item, ContributionGesture gesture,
                           ContributionAction action);
    }

    /** 手势 → 动作的解析器（由设置页偏好驱动，每次手势实时读取）。 */
    public interface ActionResolver {
        ContributionAction resolve(ContributionGesture gesture);
    }

    private static final SimpleDateFormat TIME_FORMAT =
            new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    /**
     * 触发比例：卡片必须拖到滑动限度（{@link R.dimen#swipe_action_width}）才算数。
     * 留 2% 余量，避免浮点误差导致「明明拉满却不触发」。
     */
    private static final float TRIGGER_PROGRESS = 0.98f;
    /** 松手后卡片回弹的时长 */
    private static final long SETTLE_MS = 150L;

    private final OnItemClick clickListener;

    /** 长按回调，未设置时不响应长按 */
    private OnItemLongClick longClickListener;

    /** 手势动作回调（默认行为由 {@link #actionResolver} 决定） */
    private OnCardGesture gestureListener;

    /** 手势 → 动作解析器；默认映射来自 {@link ContributionAction#defaultFor} */
    private ActionResolver actionResolver = ContributionAction::defaultFor;

    /** 主线程消息队列，用于把刷新调度到当前布局/滚动周期之外 */
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    /** 用户开关（设置 → 显示 → 显示贡献卡片封面） */
    private boolean showCovers = true;
    /** 本页条目本身没有可用封面（歌词 / 翻译等）时全局隐藏图标 */
    private boolean coversUnavailable = false;

    /** 未读审核结果标记：命中 stableKey 的卡片展示「新」徽标 */
    private Set<String> unreadKeys = Collections.emptySet();

    public ContributionAdapter(OnItemClick clickListener) {
        super(DIFF);
        this.clickListener = clickListener;
    }

    public boolean isShowCovers() {
        return showCovers;
    }

    /** 设置是否展示封面；关闭后卡片不再请求封面也不显示图标 */
    public void setShowCovers(boolean show) {
        if (this.showCovers != show) {
            this.showCovers = show;
            notifyChangedSafely();
        }
    }

    /** 标记「本页条目没有可用封面」，置位后全局隐藏卡片图标 */
    public void setCoversUnavailable(boolean unavailable) {
        if (this.coversUnavailable != unavailable) {
            this.coversUnavailable = unavailable;
            notifyChangedSafely();
        }
    }

    /**
     * 刷新调度：{@code notifyDataSetChanged()} 若发生在 RecyclerView 计算布局 /
     * 滚动期间会抛 {@code IllegalStateException: Cannot call this method while
     * RecyclerView is computing a layout or scrolling}。此处统一切回主线程消息队列，
     * 保证刷新一定在本次布局/滚动周期结束后执行，从根本上消除该闪退。
     */
    private void notifyChangedSafely() {
        if (!mainHandler.post(this::notifyDataSetChangedInternal)) {
            // post 失败（极端情况，如 Looper 退出）时退化为直接刷新
            notifyDataSetChangedInternal();
        }
    }

    private void notifyDataSetChangedInternal() {
        try {
            if (isComputingLayout()) {
                // 仍处于布局计算中，再次延后，避免抛异常
                mainHandler.post(this::notifyDataSetChangedInternal);
                return;
            }
            notifyDataSetChanged();
        } catch (Exception e) {
            android.util.Log.w(TAG, "列表刷新失败，已忽略", e);
        }
    }

    private boolean isComputingLayout() {
        RecyclerView rv = attachedRecyclerView;
        try {
            return rv != null && rv.isComputingLayout();
        } catch (Exception e) {
            return false;
        }
    }

    private RecyclerView attachedRecyclerView;
    private boolean multiColumn;

    public void setMultiColumn(boolean multiColumn) {
        if (this.multiColumn != multiColumn) {
            this.multiColumn = multiColumn;
            notifyChangedSafely();
        }
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        attachedRecyclerView = recyclerView;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        if (attachedRecyclerView == recyclerView) {
            attachedRecyclerView = null;
        }
    }

    /** 更新未读集合；仅在集合真的变化时刷新，避免每次渲染都多一轮全量重绑。 */
    public void setUnreadKeys(Set<String> keys) {
        Set<String> next = keys == null ? Collections.emptySet() : keys;
        if (next.equals(this.unreadKeys)) {
            return;
        }
        this.unreadKeys = next;
        notifyChangedSafely();
    }

    public void setLongClickListener(OnItemLongClick listener) {
        this.longClickListener = listener;
    }

    public void setGestureListener(OnCardGesture listener) {
        this.gestureListener = listener;
    }

    public void setActionResolver(ActionResolver resolver) {
        this.actionResolver = resolver == null ? ContributionAction::defaultFor : resolver;
    }

    private static final DiffUtil.ItemCallback<Contribution> DIFF =
            new DiffUtil.ItemCallback<Contribution>() {
                @Override
                public boolean areItemsTheSame(@NonNull Contribution a, @NonNull Contribution b) {
                    // 必须用 stableKey 而不是 bizId：歌词与翻译同属一首歌曲、bizId 相同，
                    // 用 bizId 判等会让两者互相覆盖，表现为「歌词 / 翻译不显示」。
                    return a.stableKey().equals(b.stableKey());
                }

                @Override
                public boolean areContentsTheSame(@NonNull Contribution a, @NonNull Contribution b) {
                    return a.status == b.status
                            && a.routeType() == b.routeType()
                            && a.displayName().equals(b.displayName())
                            && a.displayArtist().equals(b.displayArtist())
                            && TextUtils.equals(a.coverUrl, b.coverUrl)
                            && a.createTime == b.createTime;
                }
            };

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_contribution, parent, false);
        // 列表项是运行时膨胀的，页面级遍历覆盖不到，这里单独施加 COUI 卡片几何
        CouiStyleHelper.applyCardsIn(parent.getContext(), v);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        holder.bind(getItem(position), clickListener, this);
    }

    @Override
    public void onViewRecycled(@NonNull VH holder) {
        super.onViewRecycled(holder);
        // 回收时清掉长按 / 单击延时任务与滑动状态，避免旧卡片的回调打到新数据上
        holder.cancelGestureTasks();
        holder.resetSwipe();
        if (openedHolder == holder) {
            openedHolder = null;
        }
    }

    /** 当前停在「显露操作区」状态的卡片；同一时刻最多一张。 */
    private VH openedHolder;

    void openExclusive(VH holder) {
        VH previous = openedHolder;
        openedHolder = holder;
        if (previous != null && previous != holder) {
            previous.closeSwipe(true);
        }
    }

    void clearOpened(VH holder) {
        if (openedHolder == holder) {
            openedHolder = null;
        }
    }

    static class VH extends RecyclerView.ViewHolder {

        private final MaterialCardView card;
        private final ImageView ivCover;
        private final TextView tvName;
        private final TextView tvArtist;
        private final TextView tvType;
        private final TextView tvStatus;
        private final TextView tvNew;
        private final TextView tvTime;
        private final LinearLayout swipeAudio;
        private final LinearLayout swipePlaylist;
        private final ImageView swipeAudioIcon;
        private final ImageView swipePlaylistIcon;
        private final TextView swipeAudioLabel;
        private final TextView swipePlaylistLabel;

        /** 每张卡片独立的手势状态：RecyclerView 复用不会串卡 */
        private final ContributionGestureState gestureState;
        private final Handler gestureHandler = new Handler(Looper.getMainLooper());
        private Runnable longPressTask;
        private Runnable tapCommitTask;

        /** 滑动限度（px）：卡片最多平移到这个距离，松手达到即触发 */
        private final int panelWidth;
        /** 允许的越界拖动距离（px），超出后阻尼 */
        private final int overdrag;
        /** 图标从卡片边缘「浮出」时朝外移动的距离（px） */
        private final int iconDrift;
        /** 是否正在水平拖动 */
        private boolean dragging;
        /** 拖动方向：-1 左滑（右侧音频），+1 右滑（左侧歌单），0 未锁定 */
        private int dragDirection;
        /**
         * 手指按下时的屏幕横坐标（{@link MotionEvent#getRawX()}）。
         *
         * <p>拖动时卡片自己在平移，子视图收到的 {@code getX()} 会被父容器按
         * {@code translationX} 反向换算；若拿局部坐标算位移，卡片位移越大下一帧算出的
         * 位移越小，来回修正就会表现为「卡片在两个水平位置之间闪」。改用屏幕坐标后
         * 位移严格跟手，不会自激。
         */
        private float downRawX;

        VH(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.card_root);
            ivCover = itemView.findViewById(R.id.iv_cover);
            tvName = itemView.findViewById(R.id.tv_name);
            tvArtist = itemView.findViewById(R.id.tv_artist);
            tvType = itemView.findViewById(R.id.tv_type);
            tvStatus = itemView.findViewById(R.id.tv_status);
            tvNew = itemView.findViewById(R.id.tv_new);
            tvTime = itemView.findViewById(R.id.tv_time);
            swipeAudio = itemView.findViewById(R.id.action_audio);
            swipePlaylist = itemView.findViewById(R.id.action_playlist);
            swipeAudioIcon = swipeAudio == null ? null
                    : (ImageView) ((ViewGroup) swipeAudio).getChildAt(0);
            swipePlaylistIcon = swipePlaylist == null ? null
                    : (ImageView) ((ViewGroup) swipePlaylist).getChildAt(0);
            swipeAudioLabel = itemView.findViewById(R.id.tv_action_audio);
            swipePlaylistLabel = itemView.findViewById(R.id.tv_action_playlist);

            ViewConfiguration configuration = ViewConfiguration.get(itemView.getContext());
            gestureState = new ContributionGestureState(configuration.getScaledTouchSlop(),
                    ViewConfiguration.getLongPressTimeout(),
                    ViewConfiguration.getDoubleTapTimeout());
            panelWidth = itemView.getResources().getDimensionPixelSize(R.dimen.swipe_action_width);
            overdrag = Math.round(16f * itemView.getResources().getDisplayMetrics().density);
            iconDrift = Math.round(10f * itemView.getResources().getDisplayMetrics().density);

            tintSwipePanels();
            hideSwipePanels();
        }

        /** 操作区配色：音频 = primaryContainer，歌单 = secondaryContainer，与卡片形成层次。 */
        private void tintSwipePanels() {
            tintPanel(swipeAudio, swipeAudioIcon, swipeAudioLabel, true, true);
            tintPanel(swipePlaylist, swipePlaylistIcon, swipePlaylistLabel, false, true);
        }

        /**
         * 给显露区上色。
         *
         * @param applicable 当前条目能否执行该动作；不可执行（例如艺人条目的音频预览）
         *                   时降为中性容器色，避免让人以为“滑开就能播”
         */
        private void tintPanel(View panel, ImageView icon, TextView label,
                               boolean audio, boolean applicable) {
            if (panel == null) {
                return;
            }
            int bgAttr;
            int fgAttr;
            if (!applicable) {
                bgAttr = com.google.android.material.R.attr.colorSurfaceContainerHighest;
                fgAttr = com.google.android.material.R.attr.colorOnSurfaceVariant;
            } else if (audio) {
                bgAttr = com.google.android.material.R.attr.colorPrimaryContainer;
                fgAttr = com.google.android.material.R.attr.colorOnPrimaryContainer;
            } else {
                bgAttr = com.google.android.material.R.attr.colorSecondaryContainer;
                fgAttr = com.google.android.material.R.attr.colorOnSecondaryContainer;
            }
            panel.setBackgroundTintList(ColorStateList.valueOf(
                    MaterialColors.getColor(panel, bgAttr)));
            if (icon != null) {
                ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(
                        MaterialColors.getColor(icon, fgAttr)));
            }
            if (label != null) {
                label.setTextColor(MaterialColors.getColor(label, fgAttr));
            }
        }

        /**
         * 按当前手势绑定的动作，刷新显露区里的图标与文字。
         *
         * <p>左右滑各绑哪个动作由设置页决定，随时可能变化，因此内容不能写死在布局里：
         * 每次开始拖动都按最新绑定刷新一次，改完设置立刻生效。
         * 当前条目执行不了该动作时（例如艺人条目的音频预览），色块降为中性色。
         */
        private void bindSwipePanel(boolean audio, ContributionAction action, Contribution item) {
            View panel = audio ? swipeAudio : swipePlaylist;
            ImageView icon = audio ? swipeAudioIcon : swipePlaylistIcon;
            TextView label = audio ? swipeAudioLabel : swipePlaylistLabel;
            if (icon != null) {
                icon.setImageResource(ContributionSettingsActivity.actionIconRes(action));
            }
            if (label != null) {
                label.setText(ContributionSettingsActivity.actionShortLabelRes(action));
            }
            if (panel != null && label != null) {
                panel.setContentDescription(label.getText());
            }
            tintPanel(panel, icon, label, audio,
                    ContributionActions.isApplicable(itemView.getContext(), item, action));
        }

        void bind(final Contribution item, final OnItemClick listener,
                  final ContributionAdapter adapter) {
            if (item == null) {
                return;
            }
            if (itemView instanceof ViewGroup) {
                boolean multi = adapter != null && adapter.multiColumn;
                ((ViewGroup) itemView).setClipChildren(multi);
                ViewGroup.LayoutParams rawLp = itemView.getLayoutParams();
                if (rawLp instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) rawLp;
                    int hMargin = Math.round((multi ? 8f : 14f) * itemView.getResources().getDisplayMetrics().density);
                    if (mlp.getMarginStart() != hMargin || mlp.getMarginEnd() != hMargin) {
                        mlp.setMarginStart(hMargin);
                        mlp.setMarginEnd(hMargin);
                        itemView.setLayoutParams(mlp);
                    }
                }
            }
            // 单条目渲染异常不得中断整页渲染，更不能冒泡成闪退
            try {
                tvName.setText(item.displayName());

                String artist = item.displayArtist();
                tvArtist.setText(artist);
                tvArtist.setVisibility(artist.isEmpty() ? View.GONE : View.VISIBLE);

                bindType(item.routeType());
                bindStatus(item.statusEnum());
                boolean unread = adapter != null
                        && adapter.unreadKeys.contains(item.stableKey());
                bindNew(unread);
                bindUnreadStroke(unread);
                tvTime.setText(formatTime(item.createTime));

                bindCover(item, adapter);

                bindGestures(item, adapter);
            } catch (Exception e) {
                android.util.Log.e(TAG, "条目渲染失败，已降级为默认样式", e);
            }
        }

        /** 当前绑定的适配器（用于独占打开状态的登记） */
        private ContributionAdapter adapterRef;

        /**
         * 本次触摸开始时锁定的条目。
         *
         * <p>后台轮询会触发列表刷新并重新绑定 ViewHolder；如果这时手指还按着，
         * 新绑定的 item 可能已经换成另一条贡献，松手后动作就会落到错误的条目上。
         * 因此按下时记下条目，整个手势过程都用它分发。
         */
        private Contribution activeItem;

        /** 手势接入：单击 / 双击 / 长按交给状态机，左右滑动进入「显露操作区」。 */
        private void bindGestures(final Contribution item, final ContributionAdapter adapter) {
            // 手势进行中（按下 / 拖动）不要清状态：否则长按永远不触发、待提交的单击也会丢
            boolean gestureActive = dragging || activeItem != null;
            if (!gestureActive) {
                cancelGestureTasks();
                gestureState.reset();
                resetSwipe();
            }
            adapterRef = adapter;
            // 触摸监听必须挂在卡片本体上：FrameLayout 的点击事件会先交给可点击的子卡片，
            // 挂在根布局上收不到 DOWN，双击 / 滑动都无法成立。
            View touchTarget = card != null ? card : itemView;
            touchTarget.setOnTouchListener((v, event) -> onCardTouch(v, event, item, adapter));
            configureSwipePanel(swipeAudio, swipeAudioIcon, swipeAudioLabel,
                    adapter, item, ContributionGesture.SWIPE_LEFT, true);
            configureSwipePanel(swipePlaylist, swipePlaylistIcon, swipePlaylistLabel,
                    adapter, item, ContributionGesture.SWIPE_RIGHT, false);
            // 松手即执行：色块只做视觉反馈，不再接受点击（避免“露出来等点击”的旧交互）
            if (swipeAudio != null) {
                swipeAudio.setClickable(false);
            }
            if (swipePlaylist != null) {
                swipePlaylist.setClickable(false);
            }
        }

        /** 把用户为该方向配置的动作映射到显露区（图标 + 文案）；不适用时保持低调。 */
        private void configureSwipePanel(View panel, ImageView icon, TextView label,
                                         ContributionAdapter adapter, Contribution item,
                                         ContributionGesture gesture, boolean audio) {
            if (panel == null || adapter == null) {
                return;
            }
            ContributionAction action = adapter.actionResolver.resolve(gesture);
            if (label != null) {
                int shortRes = ContributionSettingsActivity.actionShortLabelRes(action);
                if (shortRes != 0) {
                    label.setText(shortRes);
                } else {
                    label.setText(ContributionSettingsActivity.actionLabel(panel.getContext(), action));
                }
            }
            if (icon != null) {
                icon.setImageResource(ContributionSettingsActivity.actionIconRes(action));
            }
            boolean applicable = action != null && action != ContributionAction.NONE
                    && ContributionActions.isApplicable(panel.getContext(), item, action);
            // 不适用（例如艺人条目配置了音频预览）时仍允许滑开，但色块降为中性色，
            // 点击后由分发层给出「该类型没有可播放目标」的说明
            panel.setEnabled(true);
            tintPanel(panel, icon, label, audio, applicable);
        }

        /** 手势分发用按下时锁定的条目，避免刷新重绑后把动作落到别的贡献上。 */
        private Contribution gestureTarget(Contribution fallback) {
            return activeItem != null ? activeItem : fallback;
        }

        private boolean onCardTouch(View v, MotionEvent event, Contribution item,
                                    ContributionAdapter adapter) {
            if (adapter == null) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    // 上一次的松手动画可能还在跑，先停住，避免从中间位置继续漂移
                    if (card != null) {
                        card.animate().cancel();
                        card.setTranslationX(0f);
                        resetPanelContent();
                    }
                    // 双击窗口已结束但延时任务尚未执行的单击：先补发，避免丢点击
                    if (gestureState.awaitingTapCommit()
                            && gestureState.commitPendingTap(SystemClock.uptimeMillis())
                            == ContributionGestureState.Event.TAP) {
                        dispatch(gestureTarget(item), adapter, ContributionGesture.TAP);
                    }
                    cancelGestureTasks();
                    // 卡片内部的链接 / 按钮优先；卡片本身不参与该判断（否则手势永远拿不到事件）
                    if (card != null && hitsInteractiveChild(card,
                            event.getX(), event.getY())) {
                        return false;
                    }
                    // 注意：这里不能 reset，否则会清掉「等待双击」的状态，双击永远无法成立
                    activeItem = item;
                    ContributionGestureState.Event down = gestureState.onDown(
                            event.getX(), event.getY(), event.getEventTime());
                    downRawX = event.getRawX();
                    dragging = false;
                    dragDirection = 0;
                    if (down == ContributionGestureState.Event.DOUBLE_TAP) {
                        dispatch(gestureTarget(item), adapter, ContributionGesture.DOUBLE_TAP);
                        return true;
                    }
                    // 按下就先挡住外层横向容器（分类标签条等），否则它会先把横向拖动抢走，
                    // 表现为卡片在两个水平位置来回闪。纵向滚动在判定后立刻交还。
                    allowParentIntercept(v, false);
                    scheduleLongPress(item, adapter);
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (dragging) {
                        applySwipeDrag(event.getRawX());
                        return true;
                    }
                    ContributionGestureState.Event move = gestureState.onMove(
                            event.getX(), event.getY(), event.getEventTime());
                    if (move == ContributionGestureState.Event.SWIPE_LEFT
                            || move == ContributionGestureState.Event.SWIPE_RIGHT) {
                        cancelGestureTasks();
                        ContributionGesture gesture =
                                move == ContributionGestureState.Event.SWIPE_LEFT
                                        ? ContributionGesture.SWIPE_LEFT
                                        : ContributionGesture.SWIPE_RIGHT;
                        ContributionAction action = adapter.actionResolver.resolve(gesture);
                        if (action == null || action == ContributionAction.NONE) {
                            // 该方向配置为无操作：不显露，也不再触发点击
                            gestureState.reset();
                            return true;
                        }
                        dragging = true;
                        dragDirection = move == ContributionGestureState.Event.SWIPE_LEFT
                                ? -1 : 1;
                        allowParentIntercept(v, false);
                        if (adapterRef != null) {
                            adapterRef.openExclusive(this);
                        }
                        // 显露区的内容跟着设置里的绑定走：仅拖动瞬间把对应单侧色块对齐卡片高度并显露，静止态永不露底
                        bindSwipePanel(dragDirection < 0, action, item);
                        showActiveSwipePanel(dragDirection < 0);
                        applySwipeDrag(event.getRawX());
                    } else if (move == ContributionGestureState.Event.VERTICAL_SCROLL) {
                        // 纵向位移交还给列表：否则卡片会吞掉滚动
                        cancelGestureTasks();
                        allowParentIntercept(v, true);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    cancelGestureTasks();
                    allowParentIntercept(v, true);
                    if (dragging) {
                        settleSwipe(gestureTarget(item), adapter);
                        dragging = false;
                        activeItem = null;
                        return true;
                    }
                    if (gestureState.onUp(event.getX(), event.getY(), event.getEventTime())
                            == ContributionGestureState.Event.TAP_PENDING) {
                        scheduleTapCommit(gestureTarget(item), adapter);
                    }
                    activeItem = null;
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    cancelGestureTasks();
                    allowParentIntercept(v, true);
                    if (dragging) {
                        resetSwipe();
                        dragging = false;
                        activeItem = null;
                        return true;
                    }
                    gestureState.onCancel();
                    activeItem = null;
                    return true;
                }
                default:
                    return false;
            }
        }

        // ------------------------------------------------------------------
        // 滑动显露操作区
        // ------------------------------------------------------------------

        /**
         * 手指拖动：只平移卡片，并让显露出一侧的色块内容随进度淡入 / 放大。
         *
         * <p>两侧色块常驻在卡片下面（被卡片完全盖住），拖动时不需要改 visibility；
         * 只调整叶子视图的 alpha / scale / translation，代价极低，也不会拖影。
         */
        private void applySwipeDrag(float rawX) {
            if (card == null) {
                return;
            }
            float raw = rawX - downRawX;
            float max = panelWidth;
            float translation;
            if (dragDirection < 0) {
                translation = Math.max(-(max + overdrag), Math.min(0f, raw));
            } else {
                translation = Math.min(max + overdrag, Math.max(0f, raw));
            }
            // 超过滑动限度后阻力递增：越往外拖，同样的手指位移换来的卡片位移越小
            float abs = Math.abs(translation);
            if (abs > max) {
                float extra = abs - max;
                translation = Math.signum(translation)
                        * (max + max * 0.25f * (float) Math.log1p(extra / max));
            }
            card.setTranslationX(translation);
            float finalAbs = Math.abs(translation);
            float progress = Math.min(1f, finalAbs / panelWidth);
            // 越过滑动限度后显露区会变得更宽，内容要多外移半个超出量才仍落在可见区中央
            float overDrag = Math.max(0f, finalAbs - max) / 2f;
            boolean audio = dragDirection < 0;
            setPanelContent(audio ? swipeAudioIcon : swipePlaylistIcon,
                    audio ? swipeAudioLabel : swipePlaylistLabel, progress, audio, overDrag);
        }

        /**
         * 把显现进度（0~1）映射为图标 / 文字的透明度、缩放与外移量。
         *
         * <p>从完全透明、缩小状态开始，随拖动逐步放大到实心，最终停在色块靠外的一端。
         */
        private void setPanelContent(ImageView icon, TextView label,
                                     float eased, boolean audio, float overDrag) {
            float alpha = eased;
            float drift = (1f - eased) * iconDrift * (audio ? 1f : -1f);
            // 可见区随越界拖动变宽，内容跟着它的中心外移，避免看起来偏向卡片一侧
            drift += audio ? -overDrag : overDrag;
            // 图标与文字用同一段位移，拖动过程中两者中心始终对齐
            applyContent(icon, alpha, 0.45f + 0.55f * eased, drift);
            applyContent(label, alpha, 0.8f + 0.2f * eased, drift);
        }

        private void applyContent(View view, float alpha, float scale, float translationX) {
            if (view == null) {
                return;
            }
            view.setAlpha(alpha);
            view.setScaleX(scale);
            view.setScaleY(scale);
            view.setTranslationX(translationX);
        }

        /** 松手不触发：色块内容先淡出，再随卡片一起回位。 */
        private void fadeOutPanelContent(boolean audio, long duration) {
            fadeOutContent(audio ? swipeAudioIcon : swipePlaylistIcon, duration);
            fadeOutContent(audio ? swipeAudioLabel : swipePlaylistLabel, duration);
        }

        private void fadeOutContent(View view, long duration) {
            if (view == null) {
                return;
            }
            view.animate().cancel();
            view.animate()
                    .alpha(0f)
                    .scaleX(0.85f)
                    .scaleY(0.85f)
                    .setDuration(duration)
                    .setInterpolator(MotionManager.standard(itemView.getContext()))
                    .start();
        }

        private void hideSwipePanels() {
            if (swipeAudio != null) {
                swipeAudio.setVisibility(View.INVISIBLE);
            }
            if (swipePlaylist != null) {
                swipePlaylist.setVisibility(View.INVISIBLE);
            }
        }

        private void showActiveSwipePanel(boolean audio) {
            View active = audio ? swipeAudio : swipePlaylist;
            View inactive = audio ? swipePlaylist : swipeAudio;
            if (inactive != null) {
                inactive.setVisibility(View.INVISIBLE);
            }
            if (active != null) {
                if (card != null && card.getHeight() > 0) {
                    ViewGroup.LayoutParams lp = active.getLayoutParams();
                    if (lp != null && lp.height != card.getHeight()) {
                        lp.height = card.getHeight();
                        active.setLayoutParams(lp);
                    }
                }
                active.setVisibility(View.VISIBLE);
            }
        }

        private void resetPanelContent() {
            hideSwipePanels();
            resetContent(swipeAudioIcon);
            resetContent(swipeAudioLabel);
            resetContent(swipePlaylistIcon);
            resetContent(swipePlaylistLabel);
        }

        private void resetContent(View view) {
            if (view == null) {
                return;
            }
            view.animate().cancel();
            view.setAlpha(1f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setTranslationX(0f);
        }

        /**
         * 松手结算：只有拖到滑动限度才触发动作。
         *
         * <p>无论是否触发，都先播卡片回弹复位动画；触发时等复位动画结束再执行动作，
         * 避免抽屉 / 提示与回弹动画同帧出现。色块内容在回弹时同步淡出。
         */
        private void settleSwipe(final Contribution item, final ContributionAdapter adapter) {
            if (card == null) {
                return;
            }
            float progress = Math.abs(card.getTranslationX()) / panelWidth;
            boolean audio = dragDirection < 0;
            long duration = MotionManager.controlDuration(itemView.getContext());
            fadeOutPanelContent(audio, Math.min(duration, SETTLE_MS));
            if (progress >= TRIGGER_PROGRESS) {
                HapticsManager.swipe(itemView);
                final ContributionGesture gesture = audio
                        ? ContributionGesture.SWIPE_LEFT : ContributionGesture.SWIPE_RIGHT;
                animateCardTo(0f, SETTLE_MS, () -> {
                    resetPanelContent();
                    dispatch(item, adapter, gesture);
                });
                return;
            }
            animateCardTo(0f, duration, this::resetPanelContent);
        }

        void closeSwipe(boolean animate) {
            if (card == null) {
                return;
            }
            if (animate) {
                animateCardTo(0f, MotionManager.controlDuration(itemView.getContext()),
                        this::resetPanelContent);
            } else {
                card.animate().cancel();
                card.setTranslationX(0f);
                resetPanelContent();
            }
        }

        /** 复用到新数据时无条件复位，避免上一张卡片的位移串到下一条。 */
        void resetSwipe() {
            dragging = false;
            dragDirection = 0;
            if (card == null) {
                return;
            }
            card.animate().cancel();
            card.setTranslationX(0f);
            resetPanelContent();
        }

        private void animateCardTo(float translation, long duration, Runnable endAction) {
            if (card == null) {
                if (endAction != null) {
                    endAction.run();
                }
                return;
            }
            card.animate()
                    .translationX(translation)
                    .setDuration(duration)
                    .setInterpolator(MotionManager.standard(itemView.getContext()))
                    .withEndAction(endAction)
                    .start();
        }

        private void scheduleLongPress(final Contribution item, final ContributionAdapter adapter) {
            longPressTask = () -> {
                if (gestureState.checkLongPress(SystemClock.uptimeMillis())
                        == ContributionGestureState.Event.LONG_PRESS) {
                    dispatch(item, adapter, ContributionGesture.LONG_PRESS);
                }
            };
            // 多等一帧，确保状态机内部的「已按住时长」确实越过阈值
            gestureHandler.postDelayed(longPressTask,
                    ViewConfiguration.getLongPressTimeout() + 16L);
        }

        private void scheduleTapCommit(final Contribution item, final ContributionAdapter adapter) {
            tapCommitTask = () -> {
                if (gestureState.commitPendingTap(SystemClock.uptimeMillis())
                        == ContributionGestureState.Event.TAP) {
                    dispatch(item, adapter, ContributionGesture.TAP);
                }
            };
            gestureHandler.postDelayed(tapCommitTask,
                    ViewConfiguration.getDoubleTapTimeout() + 16L);
        }

        private void dispatch(Contribution item, ContributionAdapter adapter,
                              ContributionGesture gesture) {
            switch (gesture) {
                case LONG_PRESS:
                    HapticsManager.longPress(itemView);
                    break;
                case SWIPE_LEFT:
                case SWIPE_RIGHT:
                    HapticsManager.swipe(itemView);
                    break;
                default:
                    HapticsManager.tap(itemView);
                    break;
            }
            if (adapter.gestureListener != null) {
                ContributionAction action = adapter.actionResolver.resolve(gesture);
                if (action == null || action == ContributionAction.NONE) {
                    return;
                }
                adapter.gestureListener.onCardGesture(item, gesture, action);
                return;
            }
            // 未接入动作回调时保持旧行为（单击跳转 / 长按复制），便于局部降级
            if (gesture == ContributionGesture.TAP && adapter.clickListener != null) {
                adapter.clickListener.onItemClick(item);
            } else if (gesture == ContributionGesture.LONG_PRESS
                    && adapter.longClickListener != null) {
                adapter.longClickListener.onItemLongClick(item);
            }
        }

        void cancelGestureTasks() {
            if (longPressTask != null) {
                gestureHandler.removeCallbacks(longPressTask);
                longPressTask = null;
            }
            if (tapCommitTask != null) {
                gestureHandler.removeCallbacks(tapCommitTask);
                tapCommitTask = null;
            }
        }

        private void allowParentIntercept(View v, boolean allow) {
            ViewParent parent = v.getParent();
            if (parent != null) {
                parent.requestDisallowInterceptTouchEvent(!allow);
            }
        }

        /**
         * 触摸点是否落在可点击子控件上。
         *
         * <p>从卡片向外层逐级换算坐标，命中可点击 / 可长按的子控件时返回 true，
         * 由子控件处理事件，卡片手势不参与，避免吞掉「更多」按钮等内部控件的点击。
         */
        private static boolean hitsInteractiveChild(ViewGroup parent, float x, float y) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child == null || child.getVisibility() != View.VISIBLE) {
                    continue;
                }
                float localX = x - child.getLeft() + child.getScrollX();
                float localY = y - child.getTop() + child.getScrollY();
                if (localX < 0 || localY < 0
                        || localX > child.getWidth() || localY > child.getHeight()) {
                    continue;
                }
                if (child.isClickable() || child.isLongClickable()) {
                    return true;
                }
                if (child instanceof ViewGroup
                        && hitsInteractiveChild((ViewGroup) child, localX, localY)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * 封面显示策略（需求 4）：
         *   - 用户关闭开关、或本页条目本身没有封面 → 全局隐藏图标；
         *   - 否则先占位默认图标，封面读取成功后替换为封面图，失败保留默认图标。
         */
        private void bindCover(final Contribution item, final ContributionAdapter adapter) {
            if (adapter == null || !adapter.showCovers || adapter.coversUnavailable) {
                ivCover.setTag(null);
                ivCover.setImageDrawable(null);
                ivCover.setVisibility(View.GONE);
                return;
            }
            ivCover.setVisibility(View.VISIBLE);
            // 解码边长必须与布局中的实际尺寸一致：目标过大既多解出数倍像素，
            // 又会让「URL + 边长」组成的内存缓存键与预热时错开，使预热完全失效。
            int size = itemView.getResources().getDimensionPixelSize(R.dimen.list_cover_size);
            // 同一条目重绑（例如强调结束后刷新）时不要先退回占位图，
            // 否则封面会「闪一下再回来」，看起来像加载很慢。
            if (item.coverUrl == null || !item.coverUrl.equals(ivCover.getTag())) {
                ivCover.setImageResource(R.drawable.ic_album_muted);
            }
            if (item.coverUrl != null && CoverLoader.canLoad(item.coverUrl)) {
                CoverLoader.get().load(ivCover, item.coverUrl, size);
            } else {
                ivCover.setTag(null);
            }
        }

        /**
         * 类型标签（需求 1）：区分「全部」标签页里混排的歌曲 / 专辑 / 艺人 / 歌词 / 翻译。
         *
         * <p>歌词与翻译条目的 {@code type} 字段恒为 0 且名称与所属歌曲相同，只有类型标签
         * 才能让两者在视觉上可分辨。未收录的类型（如服务端未文档化的 4 / 103）不展示标签。
         */
        private void bindType(int type) {
            int res = NetEaseWikiClient.typeLabelRes(type);
            if (res == 0) {
                tvType.setVisibility(View.GONE);
                return;
            }
            tvType.setVisibility(View.VISIBLE);
            tvType.setText(res);
            int bg = MaterialColors.getColor(tvType,
                    com.google.android.material.R.attr.colorSurfaceContainerHighest);
            int fg = MaterialColors.getColor(tvType,
                    com.google.android.material.R.attr.colorOnSurfaceVariant);
            tvType.setBackgroundTintList(ColorStateList.valueOf(bg));
            tvType.setTextColor(fg);
        }

        private void bindStatus(Contribution.Status status) {
            int textRes;
            int bgAttr;
            int fgAttr;
            switch (status) {
                case APPROVED:
                    textRes = R.string.status_approved;
                    bgAttr = com.google.android.material.R.attr.colorTertiaryContainer;
                    fgAttr = com.google.android.material.R.attr.colorOnTertiaryContainer;
                    break;
                case PARTIAL:
                    textRes = R.string.status_partial;
                    bgAttr = com.google.android.material.R.attr.colorPrimaryContainer;
                    fgAttr = com.google.android.material.R.attr.colorOnPrimaryContainer;
                    break;
                case REJECTED:
                    textRes = R.string.status_rejected;
                    bgAttr = com.google.android.material.R.attr.colorErrorContainer;
                    fgAttr = com.google.android.material.R.attr.colorOnErrorContainer;
                    break;
                case PENDING:
                    textRes = R.string.status_pending;
                    bgAttr = com.google.android.material.R.attr.colorSecondaryContainer;
                    fgAttr = com.google.android.material.R.attr.colorOnSecondaryContainer;
                    break;
                case AUDITING:
                    textRes = R.string.status_auditing;
                    bgAttr = com.google.android.material.R.attr.colorSecondaryContainer;
                    fgAttr = com.google.android.material.R.attr.colorOnSecondaryContainer;
                    break;
                default:
                    textRes = R.string.status_unknown;
                    bgAttr = com.google.android.material.R.attr.colorSurfaceContainerHighest;
                    fgAttr = com.google.android.material.R.attr.colorOnSurfaceVariant;
                    break;
            }
            tvStatus.setText(textRes);
            int bg = MaterialColors.getColor(tvStatus, bgAttr);
            int fg = MaterialColors.getColor(tvStatus, fgAttr);
            tvStatus.setBackgroundTintList(ColorStateList.valueOf(bg));
            tvStatus.setTextColor(fg);
        }

        private void bindNew(boolean unread) {
            tvNew.setVisibility(unread ? View.VISIBLE : View.GONE);
            if (!unread) {
                return;
            }
            int bg = MaterialColors.getColor(tvNew,
                    com.google.android.material.R.attr.colorTertiaryContainer);
            int fg = MaterialColors.getColor(tvNew,
                    com.google.android.material.R.attr.colorOnTertiaryContainer);
            tvNew.setBackgroundTintList(ColorStateList.valueOf(bg));
            tvNew.setTextColor(fg);
        }

        /** 未读卡片加一圈描边，与「新」标签共同提高辨识度。 */
        private void bindUnreadStroke(boolean unread) {
            if (card == null) {
                return;
            }
            if (!unread) {
                card.setStrokeWidth(0);
                return;
            }
            card.setStrokeWidth(itemView.getResources()
                    .getDimensionPixelSize(R.dimen.stroke_emphasis));
            card.setStrokeColor(MaterialColors.getColor(card,
                    com.google.android.material.R.attr.colorTertiary));
        }

        private String formatTime(long millis) {
            if (millis <= 0L) {
                return itemView.getContext().getString(R.string.unknown_time);
            }
            // 兼容秒级时间戳
            long ms = millis < 100000000000L ? millis * 1000L : millis;
            try {
                return TIME_FORMAT.format(new Date(ms));
            } catch (Exception e) {
                return itemView.getContext().getString(R.string.unknown_time);
            }
        }
    }
}
