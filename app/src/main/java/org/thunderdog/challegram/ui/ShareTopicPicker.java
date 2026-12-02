package org.thunderdog.challegram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.chat.TopicSwitcherCellView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.support.RippleSupport;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Keyboard;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.widget.NoScrollTextView;
import org.thunderdog.challegram.widget.PopupLayout;
import org.thunderdog.challegram.widget.RootFrameLayout;
import org.thunderdog.challegram.widget.ShadowView;

import java.util.ArrayList;
import java.util.List;

import me.vkryl.android.widget.FrameLayoutFix;

public class ShareTopicPicker {
  public interface Delegate {
    void onTopicPicked (TdApi.ForumTopicInfo info);
    void onDismiss ();
  }

  private static final int PAGE_SIZE = 50;
  private static final int MIN_SPAN_COUNT = 4;
  private static final float TILE_MIN_WIDTH = 90f;
  private static final float TILE_HEIGHT = 100f;
  private static final float HEADER_HEIGHT = 56f;
  private static final float SEARCH_HEIGHT = 42f;
  private static final float SEARCH_MARGIN = 12f;
  private static final float GRID_PADDING = 8f;
  private static final float SHADOW_HEIGHT = 7f;
  private static final float MAX_HEIGHT_FRACTION = .7f;
  private static final long SEARCH_DELAY_MS = 300L;

  private final ViewController<?> owner;
  private final Tdlib tdlib;
  private final long chatId;
  private final int selectedTopicId;
  private final Delegate delegate;

  private final List<TGTopic> topics = new ArrayList<>();
  private final List<View> themedViews = new ArrayList<>();
  private final TopicAdapter adapter = new TopicAdapter();
  private final GridLayoutManager layoutManager;
  private final PopupView popupView;
  private final LinearLayout contentView;
  private final EditText searchView;
  private final RecyclerView recyclerView;
  private final TextView emptyView;
  private final Runnable searchRunnable = () -> load(true);

  private @Nullable PopupLayout popupLayout;
  private String query = "";
  private int requestId;
  private boolean isLoading, hasMore, isDismissed;
  private int nextOffsetDate, nextOffsetForumTopicId;
  private long nextOffsetMessageId;

  public static void show (ViewController<?> owner, long chatId, @Nullable TdApi.MessageTopic selectedTopicId, Delegate delegate) {
    int forumTopicId = selectedTopicId instanceof TdApi.MessageTopicForum ? ((TdApi.MessageTopicForum) selectedTopicId).forumTopicId : 0;
    new ShareTopicPicker(owner, chatId, forumTopicId, delegate).load(true);
  }

  private ShareTopicPicker (ViewController<?> owner, long chatId, int selectedTopicId, Delegate delegate) {
    this.owner = owner;
    this.tdlib = owner.tdlib();
    this.chatId = chatId;
    this.selectedTopicId = selectedTopicId;
    this.delegate = delegate;

    Context context = owner.context();

    contentView = new LinearLayout(context);
    contentView.setOrientation(LinearLayout.VERTICAL);
    contentView.addView(newHeaderView(context), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(HEADER_HEIGHT)));

    SearchRow searchRow = new SearchRow(context);
    searchRow.setPadding(Screen.dp(14f), 0, Screen.dp(14f), 0);
    addThemeInvalidateListener(searchRow);

    ImageView searchIcon = new ImageView(context);
    searchIcon.setScaleType(ImageView.ScaleType.CENTER);
    searchIcon.setImageResource(R.drawable.baseline_search_24);
    searchIcon.setColorFilter(Theme.getColor(ColorId.icon));
    addThemeFilterListener(searchIcon, ColorId.icon);
    searchRow.addView(searchIcon, FrameLayoutFix.newParams(Screen.dp(24f), Screen.dp(24f), Lang.gravity() | Gravity.CENTER_VERTICAL));

    searchView = new EditText(context);
    searchView.setBackground(null);
    searchView.setSingleLine(true);
    searchView.setTypeface(Fonts.getRobotoRegular());
    searchView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
    searchView.setHint(Lang.getString(R.string.ShareSearchTopics));
    searchView.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    searchView.setGravity(Lang.gravity() | Gravity.CENTER_VERTICAL);
    searchView.setPadding(0, 0, 0, 0);
    searchView.setTextColor(Theme.getColor(ColorId.text));
    searchView.setHintTextColor(Theme.getColor(ColorId.textLight));
    addThemeTextColorListener(searchView, ColorId.text);
    owner.addThemeHintTextColorListener(searchView, ColorId.textLight);
    searchView.addTextChangedListener(new TextWatcher() {
      @Override
      public void beforeTextChanged (CharSequence s, int start, int count, int after) { }

      @Override
      public void onTextChanged (CharSequence s, int start, int before, int count) { }

      @Override
      public void afterTextChanged (Editable s) {
        onQueryChanged(s.toString().trim());
      }
    });
    FrameLayoutFix.LayoutParams searchParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    if (Lang.rtl()) {
      searchParams.rightMargin = Screen.dp(36f);
    } else {
      searchParams.leftMargin = Screen.dp(36f);
    }
    searchRow.addView(searchView, searchParams);

    LinearLayout.LayoutParams searchRowParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(SEARCH_HEIGHT));
    searchRowParams.setMargins(Screen.dp(SEARCH_MARGIN), 0, Screen.dp(SEARCH_MARGIN), 0);
    contentView.addView(searchRow, searchRowParams);

    layoutManager = new GridLayoutManager(context, computeSpanCount(Screen.currentWidth()));
    recyclerView = new RecyclerView(context);
    recyclerView.setLayoutManager(layoutManager);
    recyclerView.setAdapter(adapter);
    recyclerView.setItemAnimator(null);
    recyclerView.setOverScrollMode(View.OVER_SCROLL_NEVER);
    recyclerView.setPadding(Screen.dp(GRID_PADDING), Screen.dp(GRID_PADDING), Screen.dp(GRID_PADDING), Screen.dp(GRID_PADDING));
    recyclerView.setClipToPadding(false);
    recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrolled (@NonNull RecyclerView recyclerView, int dx, int dy) {
        checkLoadMore();
      }
    });

    emptyView = new NoScrollTextView(context);
    emptyView.setGravity(Gravity.CENTER);
    emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
    emptyView.setText(Lang.getString(R.string.TopicSwitcherEmpty));
    emptyView.setTextColor(Theme.getColor(ColorId.textLight));
    addThemeTextColorListener(emptyView, ColorId.textLight);
    emptyView.setVisibility(View.GONE);

    FrameLayoutFix listWrap = new FrameLayoutFix(context);
    listWrap.addView(recyclerView, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    listWrap.addView(emptyView, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    contentView.addView(listWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    ShadowView shadowView = new ShadowView(context);
    shadowView.setSimpleTopShadow(true);
    addThemeInvalidateListener(shadowView);

    LinearLayout sheetView = new LinearLayout(context);
    sheetView.setOrientation(LinearLayout.VERTICAL);
    sheetView.addView(shadowView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(SHADOW_HEIGHT)));
    sheetView.addView(contentView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    popupView = new PopupView(context);
    addThemeInvalidateListener(popupView);
    popupView.addView(sheetView, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    popupView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
  }

  private View newHeaderView (Context context) {
    FrameLayoutFix headerView = new FrameLayoutFix(context);
    ViewSupport.setThemedBackground(headerView, ColorId.filling, owner);
    themedViews.add(headerView);

    ImageView backButton = new ImageView(context);
    backButton.setScaleType(ImageView.ScaleType.CENTER);
    backButton.setImageResource(R.drawable.baseline_arrow_back_24);
    backButton.setScaleX(Lang.rtl() ? -1f : 1f);
    backButton.setColorFilter(Theme.getColor(ColorId.icon));
    addThemeFilterListener(backButton, ColorId.icon);
    Views.setClickable(backButton);
    RippleSupport.setTransparentSelector(backButton);
    backButton.setOnClickListener(v -> hide());
    headerView.addView(backButton, FrameLayoutFix.newParams(Screen.dp(HEADER_HEIGHT), Screen.dp(HEADER_HEIGHT), Lang.gravity() | Gravity.CENTER_VERTICAL));

    LinearLayout titleWrap = new LinearLayout(context);
    titleWrap.setOrientation(LinearLayout.VERTICAL);
    titleWrap.setGravity(Lang.gravity() | Gravity.CENTER_VERTICAL);

    TextView titleView = new NoScrollTextView(context);
    titleView.setSingleLine(true);
    titleView.setEllipsize(TextUtils.TruncateAt.END);
    titleView.setTypeface(Fonts.getRobotoMedium());
    titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f);
    titleView.setGravity(Lang.gravity());
    titleView.setText(tdlib.chatTitle(chatId));
    titleView.setTextColor(Theme.getColor(ColorId.text));
    addThemeTextColorListener(titleView, ColorId.text);
    titleWrap.addView(titleView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    TextView subtitleView = new NoScrollTextView(context);
    subtitleView.setSingleLine(true);
    subtitleView.setEllipsize(TextUtils.TruncateAt.END);
    subtitleView.setTypeface(Fonts.getRobotoRegular());
    subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    subtitleView.setGravity(Lang.gravity());
    subtitleView.setText(Lang.getString(R.string.ShareSelectTopic));
    subtitleView.setTextColor(Theme.getColor(ColorId.textLight));
    addThemeTextColorListener(subtitleView, ColorId.textLight);
    titleWrap.addView(subtitleView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    FrameLayoutFix.LayoutParams titleParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    if (Lang.rtl()) {
      titleParams.rightMargin = Screen.dp(HEADER_HEIGHT);
      titleParams.leftMargin = Screen.dp(16f);
    } else {
      titleParams.leftMargin = Screen.dp(HEADER_HEIGHT);
      titleParams.rightMargin = Screen.dp(16f);
    }
    headerView.addView(titleWrap, titleParams);
    return headerView;
  }

  private void addThemeInvalidateListener (View view) {
    owner.addThemeInvalidateListener(view);
    themedViews.add(view);
  }

  private void addThemeFilterListener (ImageView view, @ColorId int colorId) {
    owner.addThemeFilterListener(view, colorId);
    themedViews.add(view);
  }

  private void addThemeTextColorListener (TextView view, @ColorId int colorId) {
    owner.addThemeTextColorListener(view, colorId);
    themedViews.add(view);
  }

  private static int computeSpanCount (int width) {
    return Math.max(MIN_SPAN_COUNT, width / Screen.dp(TILE_MIN_WIDTH));
  }

  private void onQueryChanged (String newQuery) {
    if (query.equals(newQuery)) {
      return;
    }
    query = newQuery;
    UI.removePendingRunnable(searchRunnable);
    UI.post(searchRunnable, SEARCH_DELAY_MS);
  }

  private void load (boolean reset) {
    if (isDismissed || (!reset && (isLoading || !hasMore))) {
      return;
    }
    final int currentRequestId = ++requestId;
    isLoading = true;
    TdApi.GetForumTopics request = reset ?
      new TdApi.GetForumTopics(chatId, query, 0, false, false, 0, 0, 0, PAGE_SIZE) :
      new TdApi.GetForumTopics(chatId, query, 0, false, false, nextOffsetDate, nextOffsetMessageId, nextOffsetForumTopicId, PAGE_SIZE);
    tdlib.topics().requestTopics(request, (result, error) -> tdlib.ui().post(() -> {
      if (isDismissed || currentRequestId != requestId) {
        return;
      }
      isLoading = false;
      if (error != null) {
        UI.showError(error);
        if (popupLayout == null) {
          dismiss();
        } else if (reset) {
          topics.clear();
          hasMore = false;
          nextOffsetDate = 0;
          nextOffsetMessageId = 0;
          nextOffsetForumTopicId = 0;
          adapter.notifyDataSetChanged();
          updateEmptyState();
        }
        return;
      }
      if (reset) {
        topics.clear();
      }
      for (TdApi.ForumTopic topic : result.topics) {
        if (!tdlib.isForumTopicWriteBlocked(topic.info)) {
          topics.add(new TGTopic(tdlib, topic));
        }
      }
      hasMore = result.topics.length > 0 && (result.nextOffsetDate != 0 || result.nextOffsetMessageId != 0 || result.nextOffsetForumTopicId != 0);
      nextOffsetDate = result.nextOffsetDate;
      nextOffsetMessageId = result.nextOffsetMessageId;
      nextOffsetForumTopicId = result.nextOffsetForumTopicId;
      if (popupLayout == null && topics.isEmpty() && hasMore) {
        load(false);
        return;
      }
      adapter.notifyDataSetChanged();
      updateEmptyState();
      if (popupLayout == null) {
        showPopup();
      } else {
        checkLoadMore();
      }
    }));
  }

  private void updateEmptyState () {
    boolean isEmpty = topics.isEmpty() && !hasMore;
    emptyView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
    recyclerView.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
  }

  private void checkLoadMore () {
    if (hasMore && !isLoading && layoutManager.findLastVisibleItemPosition() >= adapter.getItemCount() - layoutManager.getSpanCount() * 2) {
      load(false);
    }
  }

  private int calculateContentHeight (int width) {
    int spanCount = computeSpanCount(width);
    int rowCount = Math.max(1, (topics.size() + spanCount - 1) / spanCount);
    int maxHeight = (int) (Screen.currentHeight() * MAX_HEIGHT_FRACTION);
    int fixedHeight = Screen.dp(HEADER_HEIGHT) + Screen.dp(SEARCH_HEIGHT);
    if (hasMore) {
      return maxHeight;
    }
    return Math.min(maxHeight, fixedHeight + rowCount * Screen.dp(TILE_HEIGHT) + Screen.dp(GRID_PADDING) * 2);
  }

  private void showPopup () {
    int contentHeight = calculateContentHeight(Screen.currentWidth());
    contentView.getLayoutParams().height = contentHeight;

    popupLayout = new PopupLayout(owner.context()) {
      @Override
      protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
        layoutManager.setSpanCount(computeSpanCount(MeasureSpec.getSize(widthMeasureSpec)));
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
      }
    };
    popupLayout.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    popupLayout.init(true);
    popupLayout.setAlwaysApplyIme(true);
    popupLayout.setHideKeyboard();
    popupLayout.setNeedRootInsets();
    popupLayout.setOverlayStatusBar(true);
    popupLayout.setDismissListener(popup -> dismiss());
    popupLayout.showSimplePopupView(popupView, contentHeight + Screen.dp(SHADOW_HEIGHT));
  }

  private void pick (TGTopic topic) {
    if (isDismissed) {
      return;
    }
    delegate.onTopicPicked(topic.topic().info);
    hide();
  }

  private void hide () {
    Keyboard.hide(searchView);
    if (popupLayout != null) {
      popupLayout.hideWindow(true);
    } else {
      dismiss();
    }
  }

  private void dismiss () {
    if (isDismissed) {
      return;
    }
    isDismissed = true;
    UI.removePendingRunnable(searchRunnable);
    for (View view : themedViews) {
      owner.removeThemeListenerByTarget(view);
    }
    themedViews.clear();
    delegate.onDismiss();
  }

  private static class PopupView extends FrameLayoutFix implements RootFrameLayout.MarginModifier {
    public PopupView (Context context) {
      super(context);
      setWillNotDraw(false);
    }

    @Override
    public void onApplyMarginInsets (View child, FrameLayout.LayoutParams params, Rect legacyInsets, Rect insets, Rect insetsWithoutIme) {
      int imeHeight = Math.max(0, insets.bottom - insetsWithoutIme.bottom);
      Views.setMargins(params, legacyInsets.left, 0, legacyInsets.right, imeHeight);
      int bottomPadding = imeHeight > 0 ? 0 : insetsWithoutIme.bottom;
      if (getPaddingBottom() != bottomPadding) {
        setPadding(0, 0, 0, bottomPadding);
      }
    }

    @Override
    protected void onDraw (Canvas c) {
      c.drawRect(0, Screen.dp(SHADOW_HEIGHT), getMeasuredWidth(), getMeasuredHeight(), Paints.fillingPaint(Theme.fillingColor()));
    }
  }

  private static class SearchRow extends FrameLayoutFix {
    private final RectF rect = new RectF();

    public SearchRow (Context context) {
      super(context);
      setWillNotDraw(false);
    }

    @Override
    protected void onDraw (Canvas c) {
      rect.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
      float radius = getMeasuredHeight() / 2f;
      c.drawRoundRect(rect, radius, radius, Paints.fillingPaint(Theme.getColor(ColorId.background)));
    }
  }

  private class TopicAdapter extends RecyclerView.Adapter<TopicAdapter.Holder> {
    class Holder extends RecyclerView.ViewHolder {
      final TopicSwitcherCellView tile;

      Holder (TopicSwitcherCellView tile) {
        super(tile);
        this.tile = tile;
      }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder (@NonNull ViewGroup parent, int viewType) {
      TopicSwitcherCellView tile = new TopicSwitcherCellView(parent.getContext(), tdlib);
      tile.setOnClickListener(v -> {
        TGTopic topic = ((TopicSwitcherCellView) v).getTopic();
        if (topic != null) {
          pick(topic);
        }
      });
      return new Holder(tile);
    }

    @Override
    public void onBindViewHolder (@NonNull Holder holder, int position) {
      TGTopic topic = topics.get(position);
      holder.tile.setTopic(topic);
      holder.tile.setCurrent(topic.forumTopicId() == selectedTopicId);
    }

    @Override
    public int getItemCount () {
      return topics.size();
    }

    @Override
    public void onViewAttachedToWindow (@NonNull Holder holder) {
      holder.tile.attach();
    }

    @Override
    public void onViewDetachedFromWindow (@NonNull Holder holder) {
      holder.tile.detach();
    }

    @Override
    public void onViewRecycled (@NonNull Holder holder) {
      holder.tile.setTopic(null);
    }
  }
}
