package org.thunderdog.challegram.component.chat;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.widget.BubbleLayout;

import java.util.ArrayList;
import java.util.List;

import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.MathUtils;

public class TopicSlideMenu extends FrameLayoutFix {
  public interface Listener {
    void onSlideMenuHidden (TopicSlideMenu menu);
  }

    private static final float SCREEN_MARGIN = 8f;
  private static final float MAX_HEIGHT_FRACTION = .6f;
  private static final float PADDING_TOP = 14f;
  private static final float PADDING_BOTTOM = 13f;
  private static final float MAX_WIDTH = 300f;
  private static final float AUTO_SCROLL_STEP = 12f;
  private static final float AUTO_SCROLL_ZONE_ROWS = .6f;

  private final Tdlib tdlib;
  private final long chatId;
  private final int currentTopicId;
  private final Listener listener;
  private final BubbleLayout bubble;
  private final RecyclerView listView;
  private final TopicAdapter adapter = new TopicAdapter();
  private final List<TGTopic> topics = new ArrayList<>();

  private float anchorRawX, pointerRawX, pointerRawY;
  private int highlightedTopicId = NO_TOPIC;
  private int scrollDirection;
  private boolean isReleased, isDestroyed, isScrollScheduled;

  private static final int NO_TOPIC = -1;

  public TopicSlideMenu (Context context, ViewController<?> parent, Tdlib tdlib, long chatId, int currentTopicId, Listener listener) {
    super(context);
    this.tdlib = tdlib;
    this.chatId = chatId;
    this.currentTopicId = currentTopicId;
    this.listener = listener;

    bubble = new BubbleLayout(context, parent, true);
    bubble.setPadding(bubble.getPaddingLeft(), bubble.getPaddingTop() + Screen.dp(PADDING_TOP), bubble.getPaddingRight(), bubble.getPaddingBottom() + Screen.dp(PADDING_BOTTOM));
    bubble.setVisibility(INVISIBLE);

    listView = new RecyclerView(context);
    listView.setLayoutManager(new LinearLayoutManager(context));
    listView.setAdapter(adapter);
    listView.setOverScrollMode(OVER_SCROLL_NEVER);
    bubble.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));

    addView(bubble, FrameLayoutFix.newParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
  }

  private int menuWidth () {
    int width = 0;
    for (TGTopic topic : topics) {
      width = Math.max(width, TopicMenuRowView.widthFor(topic));
    }
    return Math.min(width, Math.min(Screen.dp(MAX_WIDTH), Screen.currentWidth() - Screen.dp(SCREEN_MARGIN) * 2));
  }

  public void show (float anchorRawX) {
    this.anchorRawX = anchorRawX;
    this.pointerRawX = anchorRawX;
    for (TdApi.ForumTopic topic : tdlib.topics().cachedTopics(chatId)) {
      if (!topic.info.isClosed) {
        topics.add(new TGTopic(tdlib, topic));
      }
    }
    topics.sort(TopicSlideMenu::compareTopics);
    adapter.notifyDataSetChanged();
    reveal();
  }

  public void updatePointer (float rawX, float rawY) {
    pointerRawX = rawX;
    pointerRawY = rawY;
    updateHighlight();
  }

  public @Nullable TGTopic release (boolean apply) {
    TGTopic selected = null;
    if (apply) {
      for (TGTopic topic : topics) {
        if (topic.forumTopicId() == highlightedTopicId) {
          selected = topic;
          break;
        }
      }
    }
    isReleased = true;
    hide();
    return selected;
  }

  public void destroy () {
    isDestroyed = true;
    bubble.removeThemeListeners();
  }

  private void hide () {
    scrollDirection = 0;
    bubble.setBubbleVisible(false, this);
    postDelayed(() -> {
      if (!isDestroyed) {
        listener.onSlideMenuHidden(this);
      }
    }, BubbleLayout.DISMISS_DURATION);
  }

  private void reveal () {
    if (isReleased || isDestroyed) {
      return;
    }
    if (topics.isEmpty()) {
      hide();
      return;
    }
    if (!isLaidOut()) {
      post(this::reveal);
      return;
    }
    int[] location = new int[2];
    getLocationOnScreen(location);
    int width = menuWidth();
    bubble.setLayoutParams(FrameLayoutFix.newParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
    int margin = Screen.dp(SCREEN_MARGIN);
    float translationX = MathUtils.clamp(anchorRawX - location[0] - width / 2f, margin, Math.max(margin, getMeasuredWidth() - width - margin));
    bubble.setTranslationX(translationX);
    bubble.setCornerCenterX(Math.round(MathUtils.clamp(anchorRawX - location[0] - translationX, Screen.dp(18f), width - Screen.dp(18f))));
    int maxHeight = (int) (getMeasuredHeight() * MAX_HEIGHT_FRACTION) - bubble.getPaddingTop() - bubble.getPaddingBottom();
    listView.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(topics.size() * TopicMenuRowView.getRowHeight(), maxHeight)));
    bubble.setVisibility(VISIBLE);
    bubble.setBubbleVisible(true, this);
    post(this::updateHighlight);
  }

  private void updateHighlight () {
    if (isReleased || isDestroyed) {
      return;
    }
    int[] location = new int[2];
    listView.getLocationOnScreen(location);
    float x = pointerRawX - location[0];
    float y = pointerRawY - location[1];
    boolean inside = x >= 0 && x < listView.getWidth() && y >= 0 && y < listView.getHeight();
    View row = inside ? listView.findChildViewUnder(x, y) : null;
    TGTopic topic = row instanceof TopicMenuRowView ? ((TopicMenuRowView) row).getTopic() : null;
    setHighlightedTopic(topic != null ? topic.forumTopicId() : NO_TOPIC);
    scrollDirection = inside ? autoScrollDirection(y) : 0;
    scheduleAutoScroll();
  }

  private int autoScrollDirection (float y) {
    float zone = TopicMenuRowView.getRowHeight() * AUTO_SCROLL_ZONE_ROWS;
    if (y < zone && listView.canScrollVertically(-1)) {
      return -1;
    }
    if (y > listView.getHeight() - zone && listView.canScrollVertically(1)) {
      return 1;
    }
    return 0;
  }

  private void scheduleAutoScroll () {
    if (scrollDirection != 0 && !isScrollScheduled) {
      isScrollScheduled = true;
      listView.postOnAnimation(() -> {
        isScrollScheduled = false;
        if (scrollDirection != 0 && !isReleased && !isDestroyed) {
          listView.scrollBy(0, scrollDirection * Screen.dp(AUTO_SCROLL_STEP));
          updateHighlight();
        }
      });
    }
  }

  private void setHighlightedTopic (int topicId) {
    if (highlightedTopicId == topicId) {
      return;
    }
    highlightedTopicId = topicId;
    for (int i = 0; i < listView.getChildCount(); i++) {
      TopicMenuRowView row = (TopicMenuRowView) listView.getChildAt(i);
      TGTopic topic = row.getTopic();
      row.setHighlighted(topic != null && topic.forumTopicId() == topicId);
    }
  }

  private static int compareTopics (TGTopic a, TGTopic b) {
    int pinnedDiff = Boolean.compare(b.isPinned(), a.isPinned());
    return pinnedDiff != 0 ? pinnedDiff : Long.compare(b.topic().order, a.topic().order);
  }

  private class TopicAdapter extends RecyclerView.Adapter<TopicAdapter.Holder> {
    class Holder extends RecyclerView.ViewHolder {
      final TopicMenuRowView row;

      Holder (TopicMenuRowView row) {
        super(row);
        this.row = row;
      }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder (@NonNull ViewGroup parent, int viewType) {
      return new Holder(new TopicMenuRowView(parent.getContext(), tdlib));
    }

    @Override
    public void onBindViewHolder (@NonNull Holder holder, int position) {
      TGTopic topic = topics.get(position);
      holder.row.setTopic(topic);
      holder.row.setCurrent(topic.forumTopicId() == currentTopicId);
      holder.row.setHighlighted(topic.forumTopicId() == highlightedTopicId);
    }

    @Override
    public int getItemCount () {
      return topics.size();
    }

    @Override
    public void onViewAttachedToWindow (@NonNull Holder holder) {
      holder.row.attach();
    }

    @Override
    public void onViewDetachedFromWindow (@NonNull Holder holder) {
      holder.row.detach();
    }

    @Override
    public void onViewRecycled (@NonNull Holder holder) {
      holder.row.setTopic(null);
    }
  }
}
