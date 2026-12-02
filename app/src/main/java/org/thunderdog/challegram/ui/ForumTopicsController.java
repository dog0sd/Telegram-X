package org.thunderdog.challegram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import org.thunderdog.challegram.component.chat.ChatHeaderView;
import org.thunderdog.challegram.component.dialogs.ForumMessageView;
import org.thunderdog.challegram.component.dialogs.SearchHeaderView;
import org.thunderdog.challegram.widget.BaseView;
import org.thunderdog.challegram.widget.ForceTouchView;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.dialogs.ClosedTopicsRowView;
import org.thunderdog.challegram.component.dialogs.TopicView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.tool.Strings;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.data.TopicActions;
import org.thunderdog.challegram.navigation.HeaderView;
import org.thunderdog.challegram.navigation.Menu;
import org.thunderdog.challegram.navigation.MoreDelegate;
import org.thunderdog.challegram.telegram.ChatListener;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibForumTopicManager;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.util.StringList;
import org.thunderdog.challegram.util.text.Highlight;
import org.thunderdog.challegram.v.CustomRecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import me.vkryl.core.collection.IntList;

public class ForumTopicsController extends RecyclerViewController<ForumTopicsController.Args> implements ChatListener, TdlibForumTopicManager.Observer, Settings.ChatListModeChangeListener, View.OnClickListener, View.OnLongClickListener, Menu, MoreDelegate {
  public static class Args {
    public final long chatId;

    public Args (long chatId) {
      this.chatId = chatId;
    }
  }

  private static final int PAGE_SIZE = 30;
  private static final int SEARCH_MESSAGES_LIMIT = 30;
  private static final int MAX_REFRESH_SIZE = 100;
  private static final long REFRESH_DELAY_MS = 300L;
  private static final int APPLY_APPEND = 0;
  private static final int APPLY_REPLACE = 1;
  private static final int APPLY_MERGE = 2;
  private @Nullable TGTopic hiddenGeneralTopic;
  private boolean hiddenGeneralCollapsed = true;
  private int scrollState = RecyclerView.SCROLL_STATE_IDLE;
  private static final float SECTION_HEADER_HEIGHT = 40f;
  private static final float FLOATING_BUTTON_SPACE = 88f;

  private final List<TGTopic> allTopics = new ArrayList<>();
  private final List<TdApi.Message> searchMessages = new ArrayList<>();
  private List<Item> items = new ArrayList<>();
  private final Map<Integer, TGTopic> topicsById = new HashMap<>();
  private final Map<Integer, TdApi.ForumTopicInfo> searchMessageTopics = new HashMap<>();
  private final LinkedHashSet<Integer> recentTopicIds = new LinkedHashSet<>();
  private final LinkedHashSet<Integer> unknownTopicIds = new LinkedHashSet<>();
  private TopicsAdapter adapter;
  private ItemTouchHelper touchHelper;
  private boolean dragMoved;
  private List<Integer> pinnedOrder = new ArrayList<>();
  private ChatHeaderView headerCell;

  private boolean isLoading, isSearchingMessages, endReached, refreshScheduled, hasLoadedTopics;
  private int nextOffsetDate, nextOffsetForumTopicId, searchTopicsTotalCount, searchMessagesTotalCount;
  private boolean searchGeneralExcluded;
  private long nextOffsetMessageId;
  private long reportedUnreadLastMessageId;
  private String searchQuery = "";
  private int requestGeneration;
  private boolean closedExpanded, topicStatusesEnabled;

  public ForumTopicsController (Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  private long chatId () {
    return getArgumentsStrict().chatId;
  }

  @Override
  public int getId () {
    return R.id.controller_forumTopics;
  }

  @Override
  public CharSequence getName () {
    return tdlib.chatTitle(chatId());
  }

  @Override
  protected int getRecyclerBackground () {
    return ColorId.filling;
  }

  @Override
  protected void onCreateView (Context context, CustomRecyclerView recyclerView) {
    headerCell =new ChatHeaderView(context, tdlib, this);
    headerCell.setCallback(() -> tdlib.ui().openChatProfile(this, chatId(), null, null));
    headerCell.initWithController(this, true);
    headerCell.setChatStatusEnabled(false);
    headerCell.setChat(tdlib, tdlib.chat(chatId()), null);
    adapter = new TopicsAdapter();
    recyclerView.setLayoutManager(new LinearLayoutManager(context));
    recyclerView.addItemDecoration(new RecyclerView.ItemDecoration() {
      @Override
      public void onDraw (@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        for (int i = 0; i < parent.getChildCount(); i++) {
          final View child = parent.getChildAt(i);
          final int position = parent.getChildAdapterPosition(child);
          if (position == RecyclerView.NO_POSITION) {
            continue;
          }
          final int y = child.getBottom() + Math.round(child.getTranslationY()) - 1;
          final int height = Math.max(1, Screen.dp(.5f));
          if (!inSearchMode() && items.get(position).isHiddenGeneralRow()) {
            c.drawRect(0, y, parent.getWidth(), y + height, Paints.fillingPaint(Theme.getColor(ColorId.separator)));
          } else if (child instanceof TopicView) {
            final int separatorLeft = TopicView.getSeparatorLeft();
            if (Lang.rtl()) {
              c.drawRect(0, y, parent.getWidth() - separatorLeft, y + height, Paints.fillingPaint(Theme.separatorColor()));
            } else {
              c.drawRect(separatorLeft, y, parent.getWidth(), y + height, Paints.fillingPaint(Theme.separatorColor()));
            }
          }
        }
      }

      @Override
      public void getItemOffsets (@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        int position = parent.getChildAdapterPosition(view);
        if (position == RecyclerView.NO_POSITION) {
          return;
        }
        if (hiddenGeneralCollapsed && !inSearchMode() && items.get(position).isHiddenGeneralRow()) {
          outRect.top = -TopicView.getRowHeight();
        }
      }
    });
    recyclerView.setAdapter(adapter);
    if (recyclerView.getItemAnimator() instanceof SimpleItemAnimator) {
      ((SimpleItemAnimator) recyclerView.getItemAnimator()).setSupportsChangeAnimations(false);
    }
    touchHelper = new ItemTouchHelper(new ItemTouchHelper.Callback() {
      @Override
      public int getMovementFlags (@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder viewHolder) {
        return isPinnedDraggable(viewHolder.getItemViewType(), viewHolder.itemView) ? makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) : 0;
      }

      @Override
      public boolean isLongPressDragEnabled () {
        return false;
      }

      @Override
      public boolean canDropOver (@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder current, @NonNull RecyclerView.ViewHolder target) {
        return target.getItemViewType() == Item.TYPE_PINNED;
      }

      @Override
      public boolean onMove (@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
        final int from = viewHolder.getBindingAdapterPosition();
        final int to = target.getBindingAdapterPosition();
        if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || target.getItemViewType() != Item.TYPE_PINNED) {
          return false;
        }
        movePinned(from, to);
        dragMoved = true;
        return true;
      }

      @Override
      public void clearView (@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder viewHolder) {
        super.clearView(rv, viewHolder);
        finishPinnedDrag(viewHolder.itemView);
      }

      @Override
      public void onSwiped (@NonNull RecyclerView.ViewHolder viewHolder, int direction) { }
    });
    touchHelper.attachToRecyclerView(recyclerView);
    recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrollStateChanged (@NonNull RecyclerView rv, int newState) {
        onHiddenGeneralScrollStateChanged(rv, newState);
      }

      @Override
      public void onScrolled (@NonNull RecyclerView rv, int dx, int dy) {
        if (dy > 0 && !hiddenGeneralCollapsed && scrollState == RecyclerView.SCROLL_STATE_SETTLING && ((LinearLayoutManager) rv.getLayoutManager()).findFirstVisibleItemPosition() > 0) {
          setHiddenGeneralCollapsed(true);
        }
        LinearLayoutManager manager = (LinearLayoutManager) rv.getLayoutManager();
        if (dy > 0 && manager != null && manager.findLastVisibleItemPosition() >= items.size() - 5) {
          loadMore();
        }
      }
    });
    tdlib.listeners().subscribeToChatUpdates(chatId(), this);
    Settings.instance().addChatListModeListener(this);
    loadMore();
  }

  @Override
  public void onChatListModeChanged (int newChatListMode) {
    if (adapter != null) {
      adapter.notifyItemRangeChanged(0, adapter.getItemCount());
    }
  }

  @Override
  public void destroy () {
    setTopicStatusesEnabled(false);
    for (int topicId : topicsById.keySet()) {
      tdlib.topics().stopObserving(new TdlibForumTopicManager.Key(chatId(), topicId), this);
    }
    super.destroy();
    if (headerCell != null) {
      headerCell.performDestroy();
    }
    tdlib.listeners().unsubscribeFromChatUpdates(chatId(), this);
    Settings.instance().removeChatListModeListener(this);
  }

  @Override
  public void onFocus () {
    super.onFocus();
    setTopicStatusesEnabled(context.getActivityState() == UI.State.RESUMED);
    refreshIfLoaded();
  }

  @Override
  public void onBlur () {
    setTopicStatusesEnabled(false);
    super.onBlur();
  }

  @Override
  public void onActivityPause () {
    setTopicStatusesEnabled(false);
    super.onActivityPause();
  }

  private void setTopicStatusesEnabled (boolean enabled) {
    topicStatusesEnabled = enabled;
    RecyclerView recyclerView = getRecyclerView();
    if (recyclerView != null) {
      for (int i = 0; i < recyclerView.getChildCount(); i++) {
        View view = recyclerView.getChildAt(i);
        if (view instanceof TopicView) {
          ((TopicView) view).setStatusEnabled(enabled);
        }
      }
    }
  }

  @Override
  public void onActivityResume () {
    super.onActivityResume();
    if (isFocused()) {
      setTopicStatusesEnabled(true);
      refreshIfLoaded();
    }
  }

  private void refreshIfLoaded () {
    if (hasLoadedTopics) {
      scheduleRefresh();
    }
  }

  // Loading

  private void loadMore () {
    if (isLoading || endReached) {
      return;
    }
    isLoading = true;
    requestTopics(nextOffsetDate, nextOffsetMessageId, nextOffsetForumTopicId, PAGE_SIZE, APPLY_APPEND);
  }

  private void restartLoading () {
    requestGeneration++;
    nextOffsetDate = 0;
    nextOffsetMessageId = 0;
    nextOffsetForumTopicId = 0;
    endReached = false;
    isLoading = true;
    isSearchingMessages = false;
    allTopics.clear();
    searchMessages.clear();
    requestTopics(0, 0, 0, PAGE_SIZE, APPLY_REPLACE);
    if (!searchQuery.isEmpty()) {
      requestMessages(searchQuery, requestGeneration);
    }
  }

  private void scheduleRefresh () {
    runOnUiThreadOptional(this::scheduleRefreshOnUiThread);
  }

  private void scheduleRefreshOnUiThread () {
    if (refreshScheduled) {
      return;
    }
    refreshScheduled = true;
    runOnUiThreadOptional(() -> {
      refreshScheduled = false;
      if (isLoading) {
        scheduleRefreshOnUiThread();
        return;
      }
      isLoading = true;
      requestTopics(0, 0, 0, Math.min(Math.max(allTopics.size(), PAGE_SIZE), MAX_REFRESH_SIZE), APPLY_MERGE);
    }, null, REFRESH_DELAY_MS);
  }

  private void requestTopics (int offsetDate, long offsetMessageId, int offsetForumTopicId, int limit, int mode) {
    final long chatId = chatId();
    final int generation = requestGeneration;
    final String query = searchQuery;
    tdlib.topics().requestTopics(new TdApi.GetForumTopics(chatId, query, 0, false, false, offsetDate, offsetMessageId, offsetForumTopicId, limit), (result, error) -> runOnUiThreadOptional(() -> {
      if (generation != requestGeneration) {
        return;
      }
      isLoading = false;
      if (error != null) {
        UI.showError(error);
      } else {
        applyTopics(result, mode);
      }
      executeScheduledAnimation();
      processUnknownTopics();
    }));
  }

  @Override
  public boolean needAsynchronousAnimation () {
    return !hasLoadedTopics;
  }

  private void requestMessages (String query, int generation) {
    isSearchingMessages = true;
    tdlib.send(new TdApi.SearchChatMessages(chatId(), null, query, null, 0, 0, SEARCH_MESSAGES_LIMIT, null), (result, error) -> runOnUiThreadOptional(() -> {
      if (generation != requestGeneration || !query.equals(searchQuery)) {
        return;
      }
      isSearchingMessages = false;
      if (error != null) {
        UI.showError(error);
        return;
      }
      searchMessages.clear();
      searchMessagesTotalCount = result.totalCount;
      for (TdApi.Message message : result.messages) {
        searchMessages.add(message);
        requestSearchMessageTopic(message, generation);
      }
      rebuildItems();
    }));
  }

  private void requestSearchMessageTopic (TdApi.Message message, int generation) {
    if (!(message.topicId instanceof TdApi.MessageTopicForum)) {
      return;
    }
    int topicId = ((TdApi.MessageTopicForum) message.topicId).forumTopicId;
    TGTopic cachedTopic = topicsById.get(topicId);
    if (cachedTopic != null) {
      searchMessageTopics.put(topicId, cachedTopic.topic().info);
      return;
    }
    if (searchMessageTopics.containsKey(topicId)) {
      return;
    }
    searchMessageTopics.put(topicId, null);
    tdlib.topics().requestTopic(new TdlibForumTopicManager.Key(chatId(), topicId), (topic, error) -> runOnUiThreadOptional(() -> {
      if (generation != requestGeneration || error != null) {
        if (error != null) {
          UI.showError(error);
        }
        return;
      }
      searchMessageTopics.put(topicId, topic.info);
      rebuildItems();
    }));
  }

  private static boolean isEndReached (TdApi.ForumTopics result) {
    return result.topics.length == 0 || (result.nextOffsetDate == 0 && result.nextOffsetMessageId == 0 && result.nextOffsetForumTopicId == 0);
  }

  private List<TGTopic> findTopicsAfter (TdApi.ForumTopics result) {
    List<TGTopic> topics = new ArrayList<>();
    if (isEndReached(result)) {
      return topics;
    }
    Set<Integer> returnedTopicIds = new HashSet<>();
    for (TdApi.ForumTopic topic : result.topics) {
      returnedTopicIds.add(topic.info.forumTopicId);
    }
    TdApi.ForumTopic lastTopic = result.topics[result.topics.length - 1];
    for (TGTopic topic : allTopics) {
      if (!returnedTopicIds.contains(topic.forumTopicId()) && TGTopic.compare(topic.topic(), lastTopic) > 0) {
        topics.add(topic);
      }
    }
    return topics;
  }

  private void applyTopics (TdApi.ForumTopics result, int mode) {
    hasLoadedTopics = true;
    List<TGTopic> keptTopics = mode == APPLY_MERGE ? findTopicsAfter(result) : Collections.emptyList();
    if (keptTopics.isEmpty()) {
      nextOffsetDate = result.nextOffsetDate;
      nextOffsetMessageId = result.nextOffsetMessageId;
      nextOffsetForumTopicId = result.nextOffsetForumTopicId;
      endReached = isEndReached(result);
    }

    List<TGTopic> prevTopics = mode != APPLY_APPEND && searchQuery.isEmpty() ? new ArrayList<>(topicsById.values()) : null;
    if (mode != APPLY_APPEND) {
      allTopics.clear();
      searchGeneralExcluded = false;
    }
    for (TdApi.ForumTopic resultTopic : result.topics) {
      if (isUnmatchedSearchGeneral(resultTopic.info)) {
        searchGeneralExcluded = true;
        continue;
      }
      TdApi.ForumTopic topic = cachedTopic(resultTopic);
      TGTopic existing = topicsById.get(topic.info.forumTopicId);
      if (existing != null) {
        existing.setTopic(topic);
        if (!allTopics.contains(existing)) {
          allTopics.add(existing);
        }
      } else {
        addTopic(topic);
      }
    }
    allTopics.addAll(keptTopics);
    if (prevTopics != null) {
      for (TGTopic topic : prevTopics) {
        if (!allTopics.contains(topic)) {
          forgetTopic(topic);
        }
      }
    }
    searchTopicsTotalCount = Math.max(result.totalCount - (searchGeneralExcluded ? 1 : 0), 0);
    allTopics.sort(null);
    if (searchQuery.isEmpty()) {
      if (mode != APPLY_APPEND) {
        pinnedOrder = new ArrayList<>();
      }
      for (TdApi.ForumTopic topic : result.topics) {
        if (topic.isPinned && !pinnedOrder.contains(topic.info.forumTopicId)) {
          pinnedOrder.add(topic.info.forumTopicId);
        }
      }
    }
    rebuildItems();
    reportUnreadCountMismatch();
  }

  private void reportUnreadCountMismatch () {
    TdApi.Chat chat = tdlib.chat(chatId());
    if (chat == null || chat.unreadCount == 0 || chat.lastMessage == null || chat.lastMessage.id == reportedUnreadLastMessageId ||
      !hasLoadedTopics || isLoading || !searchQuery.isEmpty() || !isLastMessageLoaded(chat) || !areAllUnreadTopicsLoaded(chat)) {
      return;
    }
    for (TGTopic topic : allTopics) {
      if (topic.topic().unreadCount > 0) {
        return;
      }
    }
    reportedUnreadLastMessageId = chat.lastMessage.id;
    Log.w("Forum unread count is out of sync, chatId:%d, unreadCount:%d, lastReadInboxMessageId:%d, lastMessageId:%d", chat.id, chat.unreadCount, chat.lastReadInboxMessageId, chat.lastMessage.id);
  }

  private boolean isLastMessageLoaded (TdApi.Chat chat) {
    if (!(chat.lastMessage.topicId instanceof TdApi.MessageTopicForum forumTopic)) {
      return false;
    }
    TGTopic topic = topicsById.get(forumTopic.forumTopicId);
    return topic != null && allTopics.contains(topic) && topic.topic().lastMessage != null && topic.topic().lastMessage.id == chat.lastMessage.id;
  }

  private boolean areAllUnreadTopicsLoaded (TdApi.Chat chat) {
    if (endReached) {
      return true;
    }
    if (allTopics.isEmpty()) {
      return false;
    }
    TdApi.ForumTopic lastTopic = allTopics.get(allTopics.size() - 1).topic();
    return !lastTopic.isPinned && lastTopic.draftMessage == null && lastTopic.lastMessage != null && lastTopic.lastMessage.id <= chat.lastReadInboxMessageId;
  }

  private boolean isUnmatchedSearchGeneral (TdApi.ForumTopicInfo info) {
    return info.isGeneral && !searchQuery.isEmpty() && Highlight.valueOf(info.name, searchQuery) == null;
  }

  private void rebuildItems () {
    final List<Item> next = new ArrayList<>();
    final @Nullable String highlightQuery = inSearchMode() && !searchQuery.isEmpty() ? searchQuery : null;
    for (TGTopic topic : allTopics) {
      topic.setSearchHighlight(highlightQuery);
    }
    if (inSearchMode()) {
      if (searchQuery.isEmpty()) {
        if (!recentTopicIds.isEmpty()) {
          next.add(Item.header(R.string.Recent));
          for (int topicId : recentTopicIds) {
            TGTopic topic = topicsById.get(topicId);
            if (topic != null) {
              next.add(Item.recentTopic(topic));
            }
          }
        }
        next.add(Item.header(R.string.AllTopics));
        for (TGTopic topic : allTopics) {
          next.add(Item.topic(Item.TYPE_ROW, topic));
        }
      } else {
        if (!allTopics.isEmpty()) {
          next.add(Item.header(R.string.Topics, searchTopicsTotalCount));
          for (TGTopic topic : allTopics) {
            next.add(Item.topic(Item.TYPE_ROW, topic));
          }
        } else if (!isLoading && !isSearchingMessages && tdlib.canCreateTopics(chatId())) {
          next.add(Item.create(searchQuery));
        }
        if (!searchMessages.isEmpty()) {
          next.add(Item.header(R.string.general_Messages, searchMessagesTotalCount));
          for (TdApi.Message message : searchMessages) {
            next.add(Item.message(message));
          }
        }
        if (!isLoading && !isSearchingMessages && allTopics.isEmpty() && searchMessages.isEmpty()) {
          next.add(Item.empty());
        }
      }
    } else {
      final List<TGTopic> pinned = new ArrayList<>(), regular = new ArrayList<>(), closed = new ArrayList<>();
      hiddenGeneralTopic = null;
      for (TGTopic topic : allTopics) {
        if (topic.isHiddenGeneral()) {
          hiddenGeneralTopic = topic;
          next.add(Item.topic(Item.TYPE_ROW, topic));
        } else if (topic.isPinned()) {
          pinned.add(topic);
        } else if (topic.isClosed()) {
          closed.add(topic);
        } else {
          regular.add(topic);
        }
      }
      if (hiddenGeneralTopic == null) {
        hiddenGeneralCollapsed = true;
      }
      pinned.sort((a, b) -> Integer.compare(pinnedPosition(a), pinnedPosition(b)));
      if (!pinned.isEmpty()) {
        next.add(Item.header(R.string.PinnedTopics));
        for (TGTopic topic : pinned) {
          next.add(Item.topic(Item.TYPE_PINNED, topic));
        }
      }
      next.add(Item.header(R.string.Topics));
      for (TGTopic topic : regular) {
        next.add(Item.topic(Item.TYPE_ROW, topic));
      }
      if (!closed.isEmpty()) {
        next.add(Item.closed(closed.size()));
        if (closedExpanded) {
          for (TGTopic topic : closed) {
            next.add(Item.topic(Item.TYPE_ROW, topic));
          }
        }
      }
    }
    if (!inSearchMode() && tdlib.canCreateTopics(chatId())) {
      next.add(Item.space());
    }
    final List<Item> previous = items;
    final DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
      @Override
      public int getOldListSize () {
        return previous.size();
      }

      @Override
      public int getNewListSize () {
        return next.size();
      }

      @Override
      public boolean areItemsTheSame (int oldPosition, int newPosition) {
        return previous.get(oldPosition).id() == next.get(newPosition).id();
      }

      @Override
      public boolean areContentsTheSame (int oldPosition, int newPosition) {
        return previous.get(oldPosition).sameContent(next.get(newPosition));
      }
    });
    items = next;
    diff.dispatchUpdatesTo(adapter);
    updateCreateButton();
  }

  private void rebuildItemsInstantly () {
    final CustomRecyclerView recyclerView = getRecyclerView();
    final RecyclerView.ItemAnimator itemAnimator = recyclerView.getItemAnimator();
    recyclerView.setItemAnimator(null);
    hiddenGeneralCollapsed = true;
    rebuildItems();
    recyclerView.scrollToPosition(0);
    recyclerView.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
      @Override
      public boolean onPreDraw () {
        recyclerView.getViewTreeObserver().removeOnPreDrawListener(this);
        if (!isDestroyed()) {
          recyclerView.setItemAnimator(itemAnimator);
        }
        return true;
      }
    });
  }

  private void onHiddenGeneralScrollStateChanged (RecyclerView rv, int newState) {
    final int previousState = scrollState;
    scrollState = newState;
    if (hiddenGeneralTopic == null || inSearchMode()) {
      return;
    }
    final LinearLayoutManager manager = (LinearLayoutManager) rv.getLayoutManager();
    if (manager == null) {
      return;
    }
    final int first = manager.findFirstVisibleItemPosition();
    if (hiddenGeneralCollapsed) {
      if (previousState == RecyclerView.SCROLL_STATE_IDLE && newState != RecyclerView.SCROLL_STATE_IDLE && first == 1) {
        final View view = manager.findViewByPosition(1);
        if (view != null && manager.getDecoratedTop(view) == 0) {
          setHiddenGeneralCollapsed(false);
        }
      }
      return;
    }
    if (newState != RecyclerView.SCROLL_STATE_IDLE) {
      return;
    }
    if (first == 0) {
      final View view = manager.findViewByPosition(0);
      final int hidden = view != null ? -manager.getDecoratedTop(view) : 0;
      rv.smoothScrollBy(0, hidden < TopicView.getRowHeight() / 2 ? -hidden : TopicView.getRowHeight() - hidden);
    } else if (first == 1) {
      final View view = manager.findViewByPosition(1);
      setHiddenGeneralCollapsed(view == null || manager.getDecoratedTop(view) < 0);
    } else {
      setHiddenGeneralCollapsed(true);
    }
  }

  private void setHiddenGeneralCollapsed (boolean collapsed) {
    if (hiddenGeneralCollapsed == collapsed) {
      return;
    }
    hiddenGeneralCollapsed = collapsed;
    final CustomRecyclerView rv = getRecyclerView();
    rv.post(() -> {
      if (isDestroyed() || hiddenGeneralTopic == null) {
        return;
      }
      final int position = positionOf(hiddenGeneralTopic);
      if (position == -1) {
        return;
      }
      final RecyclerView.ItemAnimator itemAnimator = rv.getItemAnimator();
      rv.setItemAnimator(null);
      rv.invalidateItemDecorations();
      if (!collapsed) {
        ((LinearLayoutManager) rv.getLayoutManager()).scrollToPositionWithOffset(position + 1, 0);
      }
      rv.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
        @Override
        public boolean onPreDraw () {
          rv.getViewTreeObserver().removeOnPreDrawListener(this);
          if (!isDestroyed()) {
            rv.setItemAnimator(itemAnimator);
          }
          return true;
        }
      });
    });
  }

  private int positionOf (@Nullable TGTopic topic) {
    for (int i = 0; i < items.size(); i++) {
      if (topic != null && items.get(i).topic == topic) {
        return i;
      }
    }
    return -1;
  }

  private int pinnedPosition (TGTopic topic) {
    final int index = pinnedOrder.indexOf(topic.forumTopicId());
    return index != -1 ? index : Integer.MAX_VALUE;
  }

  private boolean canDragPinned (@Nullable TGTopic topic) {
    return topic != null && !inSearchMode() && topic.isPinned() && tdlib.canPinTopic(topic.topic().info);
  }

  private boolean isPinnedDraggable (int viewType, View view) {
    return viewType == Item.TYPE_PINNED && view instanceof TopicView && canDragPinned(((TopicView) view).getTopic());
  }

  private boolean startPinnedDrag (BaseView v, float x, float y) {
    if (!(v instanceof TopicView) || !canDragPinned(((TopicView) v).getTopic())) {
      return false;
    }
    final RecyclerView.ViewHolder holder = getRecyclerView().getChildViewHolder(v);
    if (holder == null) {
      return false;
    }
    dragMoved = false;
    v.dropPress(x, y);
    context.hideContextualPopups(true);
    touchHelper.startDrag(holder);
    return true;
  }

  private void movePinned (int from, int to) {
    items.add(to, items.remove(from));
    adapter.notifyItemMoved(from, to);
  }

  private void finishPinnedDrag (View view) {
    if (!dragMoved) {
      if (view instanceof TopicView && ((TopicView) view).getTopic() != null) {
        showTopicOptions(((TopicView) view).getTopic());
      }
      return;
    }
    dragMoved = false;
    final List<Integer> order = new ArrayList<>();
    for (Item item : items) {
      if (item.type == Item.TYPE_PINNED) {
        order.add(item.topic.forumTopicId());
      }
    }
    pinnedOrder = order;
    final int[] ids = new int[order.size()];
    for (int i = 0; i < ids.length; i++) {
      ids[i] = order.get(i);
    }
    tdlib.send(new TdApi.SetPinnedForumTopics(chatId(), ids), (ok, error) -> runOnUiThreadOptional(() -> {
      if (error != null) {
        UI.showError(error);
      }
      scheduleRefresh();
    }));
  }

  private TdApi.ForumTopic cachedTopic (TdApi.ForumTopic topic) {
    TdlibForumTopicManager.Entry entry = tdlib.topics().find(new TdlibForumTopicManager.Key(topic.info.chatId, topic.info.forumTopicId));
    return entry != null && entry.value != null ? entry.value : topic;
  }

  private void addTopic (TdApi.ForumTopic topic) {
    TGTopic created = new TGTopic(tdlib, topic);
    topicsById.put(topic.info.forumTopicId, created);
    allTopics.add(created);
    tdlib.topics().findAndObserve(new TdlibForumTopicManager.Key(chatId(), topic.info.forumTopicId), this);
  }

  private void forgetTopic (TGTopic topic) {
    tdlib.topics().stopObserving(new TdlibForumTopicManager.Key(topic.chatId(), topic.forumTopicId()), this);
    topicsById.remove(topic.forumTopicId());
  }

  private void removeTopic (TGTopic topic) {
    forgetTopic(topic);
    allTopics.remove(topic);
    rebuildItems();
  }

  private void onTopicMaybeUnknown (int forumTopicId) {
    runOnUiThreadOptional(() -> {
      if (!topicsById.containsKey(forumTopicId) && unknownTopicIds.add(forumTopicId) && !isLoading) {
        processUnknownTopics();
      }
    });
  }

  private void processUnknownTopics () {
    if (unknownTopicIds.isEmpty() || !hasLoadedTopics) {
      return;
    }
    final int generation = requestGeneration;
    for (int forumTopicId : unknownTopicIds) {
      if (!topicsById.containsKey(forumTopicId)) {
        requestUnknownTopic(forumTopicId, generation);
      }
    }
    unknownTopicIds.clear();
  }

  private void requestUnknownTopic (int forumTopicId, int generation) {
    tdlib.topics().requestTopic(new TdlibForumTopicManager.Key(chatId(), forumTopicId), (topic, error) -> runOnUiThreadOptional(() -> {
      if (error != null) {
        Log.e("Failed to load forum topic %d in chat %d: %s", forumTopicId, chatId(), TD.toErrorString(error));
        return;
      }
      if (generation != requestGeneration || topicsById.containsKey(forumTopicId) || !canInsertTopic(topic)) {
        return;
      }
      addTopic(cachedTopic(topic));
      allTopics.sort(null);
      if (topic.isPinned && !pinnedOrder.contains(forumTopicId)) {
        pinnedOrder.add(forumTopicId);
      }
      rebuildItems();
    }));
  }

  private boolean canInsertTopic (TdApi.ForumTopic topic) {
    if (!searchQuery.isEmpty()) {
      return false;
    }
    return endReached || (!allTopics.isEmpty() && TGTopic.compare(topic, allTopics.get(allTopics.size() - 1).topic()) <= 0);
  }

  // Updates

  @Override
  public void onTopicFound (TdlibForumTopicManager.Key key, TdApi.ForumTopic topic, boolean inPlace) {
    runOnUiThreadOptional(() -> {
      TGTopic existing = topicsById.get(key.forumTopicId);
      if (existing != null && existing.topic() != topic && allTopics.contains(existing)) {
        final boolean placementChanged = isPlacementChanged(existing.topic(), topic);
        existing.setTopic(topic);
        if (placementChanged) {
          allTopics.sort(null);
          rebuildItems();
        }
        reportUnreadCountMismatch();
      }
    });
  }

  private static boolean isPlacementChanged (TdApi.ForumTopic prev, TdApi.ForumTopic next) {
    return prev.order != next.order ||
      prev.isPinned != next.isPinned ||
      prev.info.isClosed != next.info.isClosed ||
      prev.info.isHidden != next.info.isHidden ||
      !Objects.equals(prev.info.name, next.info.name);
  }

  @Override
  public void onTopicUpdated (TdlibForumTopicManager.Key key, TdApi.ForumTopic topic) {
    onTopicFound(key, topic, true);
  }

  @Override
  public void onTopicInfoUpdated (TdlibForumTopicManager.Key key, TdApi.ForumTopicInfo info) {
    onCachedTopicChanged(key);
  }

  private void onCachedTopicChanged (TdlibForumTopicManager.Key key) {
    TdlibForumTopicManager.Entry entry = tdlib.topics().find(key);
    if (entry != null && entry.value != null) {
      onTopicFound(key, entry.value, true);
    }
  }

  @Override
  public void onTopicLoadFailed (TdlibForumTopicManager.Key key, TdApi.Error error) {
    runOnUiThreadOptional(() -> UI.showError(error));
  }

  @Override
  public void onChatTopMessageChanged (long chatId, TdApi.Message topMessage) {
    if (topMessage != null && topMessage.topicId instanceof TdApi.MessageTopicForum forumTopic) {
      onTopicMaybeUnknown(forumTopic.forumTopicId);
    }
  }

  @Override
  public void onChatReadInbox (long chatId, long lastReadInboxMessageId, int unreadCount, boolean availabilityChanged) {
    runOnUiThreadOptional(this::reportUnreadCountMismatch);
  }

  @Override
  public void onChatTitleChanged (long chatId, String title) {
    runOnUiThreadOptional(this::updateHeader);
  }

  @Override
  public void onForumTopicInfoChanged (TdApi.ForumTopicInfo info) {
    onTopicMaybeUnknown(info.forumTopicId);
  }

  @Override
  public void onForumTopicUpdated (long chatId, long messageThreadId, boolean isPinned, long lastReadInboxMessageId, long lastReadOutboxMessageId, TdApi.ChatNotificationSettings notificationSettings) {
    onTopicMaybeUnknown((int) messageThreadId);
  }

  private void updateHeader () {
    if (headerCell != null) {
      headerCell.setChat(tdlib, tdlib.chat(chatId()), null);
    }
  }

  @Override
  public View getCustomHeaderCell () {
    return headerCell;
  }

  // Navigation

  private void openTopic (TGTopic topic) {
    recentTopicIds.remove(topic.forumTopicId());
    recentTopicIds.add(topic.forumTopicId());
    TdlibUi.ChatOpenParameters params = new TdlibUi.ChatOpenParameters().keepStack();
    params.messageTopicId = new TdApi.MessageTopicForum(topic.forumTopicId());
    tdlib.ui().openChat(this, topic.chatId(), params);
  }

  @Override
  public void onClick (View v) {
    if (v instanceof TopicView && ((TopicView) v).getTopic() != null) {
      openTopic(((TopicView) v).getTopic());
    } else if (v instanceof ClosedTopicsRowView) {
      closedExpanded = !closedExpanded;
      ((ClosedTopicsRowView) v).setExpanded(closedExpanded, true);
      rebuildItems();
    } else if (v instanceof ForumMessageView) {
      Object tag = v.getTag();
      if (tag instanceof TdApi.Message) {
        openSearchMessage((TdApi.Message) tag);
      }
    } else if (v.getTag() instanceof String) {
      createTopic((String) v.getTag());
    }
  }

  private void openSearchMessage (TdApi.Message message) {
    TdlibUi.ChatOpenParameters parameters = new TdlibUi.ChatOpenParameters().keepStack().foundMessage(searchQuery, message).ensureHighlightAvailable();
    if (message.topicId instanceof TdApi.MessageTopicForum) {
      TdApi.MessageTopicForum topic = (TdApi.MessageTopicForum) message.topicId;
      recentTopicIds.remove(topic.forumTopicId);
      recentTopicIds.add(topic.forumTopicId);
      parameters.messageTopic(topic);
    }
    tdlib.ui().openChat(this, message.chatId, parameters);
  }

  @Override
  protected void onDoneClick () {
    createTopic();
  }

  private void updateCreateButton () {
    if (getValue() == null) {
      return;
    }
    setDoneIcon(R.drawable.baseline_add_24);
    setDoneVisible(!inSearchMode() && tdlib.canCreateTopics(chatId()), isFocused());
  }

  private void createTopic () {
    createTopic("");
  }

  private void createTopic (String initialName) {
    if (!tdlib.canCreateTopics(chatId())) {
      UI.showToast(R.string.TopicActionNotAllowed, Toast.LENGTH_SHORT);
      return;
    }
    EditForumTopicController controller = new EditForumTopicController(context, tdlib);
    controller.setArguments(new EditForumTopicController.Args(chatId(), this::scheduleRefresh, initialName));
    navigateTo(controller);
  }

  @Override
  public boolean onLongClick (View v) {
    if (!(v instanceof TopicView) || ((TopicView) v).getTopic() == null) {
      return false;
    }
    showTopicOptions(((TopicView) v).getTopic());
    return true;
  }

  private void showTopicOptions (TGTopic topic) {
    TopicActions.showOptions(this, topic.topic(), TopicActions.CONTEXT_LIST, () -> removeTopic(topic));
  }

  private final BaseView.ActionListProvider previewActionsProvider = (v, forceTouchContext, ids, icons, strings, target) -> {
    TGTopic topic = ((TopicView) v).getTopic();
    if (topic == null) {
      return null;
    }
    TopicActions.fill(TopicActions.actions(tdlib, topic.topic(), TopicActions.CONTEXT_PREVIEW), ids, icons, strings);
    return new ForceTouchView.ActionListener() {
      @Override
      public void onForceTouchAction (ForceTouchView.ForceTouchContext context, int actionId, Object arg) { }

      @Override
      public void onAfterForceTouchAction (ForceTouchView.ForceTouchContext context, int actionId, Object arg) {
        TopicActions.perform(ForumTopicsController.this, topic.topic(), actionId, () -> removeTopic(topic));
      }
    };
  };

  // Menu

  @Override
  protected int getMenuId () {
    return R.id.menu_forumTopics;
  }

  @Override
  protected int getSearchMenuId () {
    return R.id.menu_clear;
  }

  @Override
  protected int getSearchHint () {
    return R.string.SearchTopicsAndMessages;
  }

  @Override
  protected void onEnterSearchMode () {
    super.onEnterSearchMode();
    rebuildItemsInstantly();
  }

  @Override
  public void fillMenuItems (int id, HeaderView header, LinearLayout menu) {
    if (id == R.id.menu_forumTopics) {
      header.addMoreButton(menu, this);
    } else if (id == R.id.menu_clear) {
      header.addClearButton(menu, this);
    }
  }

  @Override
  protected void onSearchInputChanged (String query) {
    super.onSearchInputChanged(query);
    String cleaned = Strings.clean(query.trim());
    if (cleaned == null) {
      cleaned = "";
    }
    if (!searchQuery.equals(cleaned)) {
      searchQuery = cleaned;
      restartLoading();
    }
  }

  @Override
  protected void onLeaveSearchMode () {
    if (!searchQuery.isEmpty()) {
      searchQuery = "";
      requestGeneration++;
      isSearchingMessages = false;
      searchMessages.clear();
      allTopics.clear();
      allTopics.addAll(topicsById.values());
      allTopics.sort(null);
      isLoading = true;
      requestTopics(0, 0, 0, Math.min(Math.max(allTopics.size(), PAGE_SIZE), MAX_REFRESH_SIZE), APPLY_REPLACE);
    }
  }

  @Override
  protected void onAfterLeaveSearchMode () {
    super.onAfterLeaveSearchMode();
    rebuildItemsInstantly();
  }

  @Override
  public boolean performOnBackPressed (boolean fromTop, boolean commit) {
    if (inSearchMode()) {
      if (commit) {
        closeSearchMode(null);
      }
      return true;
    }
    return super.performOnBackPressed(fromTop, commit);
  }

  @Override
  public void onMenuItemPressed (int id, View view) {
    if (id == R.id.menu_btn_search) {
      openSearchMode();
    } else if (id == R.id.menu_btn_more) {
      IntList ids = new IntList(2);
      StringList strings = new StringList(2);
      IntList icons = new IntList(2);

      ids.append(R.id.menu_btn_search);
      strings.append(R.string.Search);
      icons.append(R.drawable.baseline_search_24);

      if (tdlib.canCreateTopics(chatId())) {
        ids.append(R.id.menu_btn_newTopic);
        strings.append(R.string.NewTopic);
        icons.append(R.drawable.baseline_add_24);
      }

      showMore(ids.get(), strings.get(), icons.get(), 0);
    } else if (id == R.id.menu_btn_clear) {
      clearSearchInput();
    } else if (id == R.id.menu_btn_newTopic) {
      createTopic();
    }
  }

  @Override
  public void onMoreItemPressed (int id) {
    onMenuItemPressed(id, null);
  }

  // Adapter

  private static final class Item {
    private static final long ID_RECENT_FLAG = 1L << 55;
    private static final long ID_KEY_MASK = ID_RECENT_FLAG - 1;

    static final int TYPE_HEADER = 0, TYPE_PINNED = 1, TYPE_ROW = 2, TYPE_CLOSED = 3, TYPE_SPACE = 4, TYPE_MESSAGE = 5, TYPE_CREATE = 6, TYPE_EMPTY = 7;

    final int type;
    final @Nullable TGTopic topic;
    final @Nullable TdApi.Message message;
    final @Nullable String text;
    final int value;
    final int count;
    final boolean recent;

    private Item (int type, @Nullable TGTopic topic, @Nullable TdApi.Message message, @Nullable String text, int value, int count) {
      this(type, topic, message, text, value, count, false);
    }

    private Item (int type, @Nullable TGTopic topic, @Nullable TdApi.Message message, @Nullable String text, int value, int count, boolean recent) {
      this.recent = recent;
      this.type = type;
      this.topic = topic;
      this.message = message;
      this.text = text;
      this.value = value;
      this.count = count;
    }

    static Item header (int stringRes) {
      return new Item(TYPE_HEADER, null, null, null, stringRes, -1);
    }

    static Item header (int stringRes, int count) {
      return new Item(TYPE_HEADER, null, null, null, stringRes, count);
    }

    static Item topic (int type, TGTopic topic) {
      return new Item(type, topic, null, null, topic.forumTopicId(), 0);
    }

    static Item recentTopic (TGTopic topic) {
      return new Item(TYPE_ROW, topic, null, null, topic.forumTopicId(), 0, true);
    }

    static Item closed (int count) {
      return new Item(TYPE_CLOSED, null, null, null, count, 0);
    }

    static Item space () {
      return new Item(TYPE_SPACE, null, null, null, 0, 0);
    }

    static Item message (TdApi.Message message) {
      return new Item(TYPE_MESSAGE, null, message, null, 0, 0);
    }

    static Item create (String query) {
      return new Item(TYPE_CREATE, null, null, query, 0, 0);
    }

    static Item empty () {
      return new Item(TYPE_EMPTY, null, null, null, 0, 0);
    }

    long id () {
      long key = type == TYPE_MESSAGE ? message.id : type == TYPE_CLOSED || type == TYPE_SPACE || type == TYPE_CREATE || type == TYPE_EMPTY ? 0 : value;
      return ((long) type << 56) | (recent ? ID_RECENT_FLAG : 0) | (key & ID_KEY_MASK);
    }

    boolean isHiddenGeneralRow () {
      return type == TYPE_ROW && topic != null && topic.isHiddenGeneral();
    }

    boolean sameContent (Item other) {
      return value == other.value && count == other.count && message == other.message && (text == other.text || text != null && text.equals(other.text));
    }
  }

  private class TopicsAdapter extends RecyclerView.Adapter<TopicsAdapter.Holder> {
    class Holder extends RecyclerView.ViewHolder {
      Holder (View itemView) {
        super(itemView);
      }
    }

    TopicsAdapter () {
      setHasStableIds(true);
    }

    @Override
    public long getItemId (int position) {
      return items.get(position).id();
    }

    @Override
    public int getItemViewType (int position) {
      return items.get(position).type;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder (@NonNull ViewGroup parent, int viewType) {
      final Context context = parent.getContext();
      switch (viewType) {
        case Item.TYPE_HEADER: {
          SearchHeaderView view = new SearchHeaderView(context);
          addThemeInvalidateListener(view);
          return new Holder(view);
        }
        case Item.TYPE_PINNED:
        case Item.TYPE_ROW: {
          TopicView view = new TopicView(context, tdlib);
          setupTopicView(view);
          return new Holder(view);
        }
        case Item.TYPE_CLOSED: {
          ClosedTopicsRowView view = new ClosedTopicsRowView(context);
          view.setOnClickListener(ForumTopicsController.this);
          addThemeInvalidateListener(view);
          return new Holder(view);
        }
        case Item.TYPE_MESSAGE: {
          ForumMessageView view = new ForumMessageView(context, tdlib);
          view.setOnClickListener(ForumTopicsController.this);
          addThemeInvalidateListener(view);
          return new Holder(view);
        }
        case Item.TYPE_CREATE:
        case Item.TYPE_EMPTY: {
          TextView view = new TextView(context);
          view.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(56f)));
          view.setGravity(Lang.gravity(Gravity.CENTER_VERTICAL));
          view.setPadding(Screen.dp(16f), 0, Screen.dp(16f), 0);
          view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
          view.setSingleLine(true);
          if (viewType == Item.TYPE_CREATE) {
            view.setTypeface(Fonts.getRobotoMedium());
            view.setTextColor(Theme.getColor(ColorId.textLink));
            view.setOnClickListener(ForumTopicsController.this);
            addThemeTextColorListener(view, ColorId.textLink);
          } else {
            view.setGravity(Gravity.CENTER);
            view.setTextColor(Theme.getColor(ColorId.textLight));
            addThemeTextColorListener(view, ColorId.textLight);
          }
          return new Holder(view);
        }
        default: {
          View view = new View(context);
          view.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(FLOATING_BUTTON_SPACE)));
          return new Holder(view);
        }
      }
    }

    private void setupTopicView (TopicView view) {
      view.setOnClickListener(ForumTopicsController.this);
      view.setOnLongClickListener(ForumTopicsController.this);
      view.setPreviewActionListProvider(previewActionsProvider);
      view.setLongPressInterceptor(ForumTopicsController.this::startPinnedDrag);
    }

    @Override
    public void onBindViewHolder (@NonNull Holder holder, int position) {
      final Item item = items.get(position);
      switch (item.type) {
        case Item.TYPE_HEADER:
          ((SearchHeaderView) holder.itemView).setHeader(Lang.getString(item.value), item.count);
          break;
        case Item.TYPE_PINNED:
        case Item.TYPE_ROW: {
          TGTopic topic = item.topic;
          TopicView view = (TopicView) holder.itemView;
          view.setStatusEnabled(topicStatusesEnabled);
          view.setTopic(topic);
          view.setPreviewChatId(new TdApi.ChatListMain(), topic.chatId(), null);
          view.setPreviewTopicId(new TdApi.MessageTopicForum(topic.forumTopicId()));
          break;
        }
        case Item.TYPE_CLOSED: {
          ClosedTopicsRowView view = (ClosedTopicsRowView) holder.itemView;
          view.setCount(item.value);
          view.setExpanded(closedExpanded, false);
          break;
        }
        case Item.TYPE_MESSAGE: {
          ForumMessageView view = (ForumMessageView) holder.itemView;
          view.setTag(item.message);
          view.setMessage(item.message, searchQuery, messageTopicInfo(item.message));
          break;
        }
        case Item.TYPE_CREATE:
          holder.itemView.setTag(item.text);
          ((TextView) holder.itemView).setText(Lang.getString(R.string.format_CreateTopicFromSearch, item.text));
          break;
        case Item.TYPE_EMPTY:
          ((TextView) holder.itemView).setText(Lang.getString(R.string.NothingFound));
          break;
      }
    }

    private @Nullable TdApi.ForumTopicInfo messageTopicInfo (TdApi.Message message) {
      if (message.topicId instanceof TdApi.MessageTopicForum) {
        return searchMessageTopics.get(((TdApi.MessageTopicForum) message.topicId).forumTopicId);
      }
      return null;
    }

    @Override
    public void onViewAttachedToWindow (@NonNull Holder holder) {
      if (holder.itemView instanceof TopicView) {
        TopicView view = (TopicView) holder.itemView;
        view.setStatusEnabled(topicStatusesEnabled);
        view.attach();
      } else if (holder.itemView instanceof ForumMessageView) {
        ((ForumMessageView) holder.itemView).attach();
      }
    }

    @Override
    public void onViewDetachedFromWindow (@NonNull Holder holder) {
      if (holder.itemView instanceof TopicView) {
        ((TopicView) holder.itemView).detach();
      } else if (holder.itemView instanceof ForumMessageView) {
        ((ForumMessageView) holder.itemView).detach();
      }
    }

    @Override
    public void onViewRecycled (@NonNull Holder holder) {
      if (holder.itemView instanceof ForumMessageView) {
        ((ForumMessageView) holder.itemView).clear();
      }
    }

    @Override
    public int getItemCount () {
      return items.size();
    }
  }
}
