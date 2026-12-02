package org.thunderdog.challegram.ui;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.base.SettingView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.telegram.ChatListener;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.v.CustomRecyclerView;
import org.thunderdog.challegram.widget.NoScrollTextView;
import org.thunderdog.challegram.widget.TopicIconView;

import java.util.ArrayList;
import java.util.List;

public class ForumSettingsController extends RecyclerViewController<ForumSettingsController.Args> implements ChatListener {
  private static final int MAX_PINNED_TOPICS = 100;

  private static final int TYPE_TOGGLE = 0;
  private static final int TYPE_HEADER = 1;
  private static final int TYPE_HINT = 2;
  private static final int TYPE_PINNED = 3;
  private static final int TYPE_GAP = 4;

  public static class Args {
    public final long chatId;

    public Args (long chatId) {
      this.chatId = chatId;
    }
  }

  private static final class Item {
    final int type;
    final int id;
    final int iconRes;
    final int nameRes;
    final int dataRes;
    final int index;

    Item (int type) {
      this(type, 0, 0, 0, 0, 0);
    }

    Item (int type, int nameRes) {
      this(type, 0, 0, nameRes, 0, 0);
    }

    Item (int type, int id, int iconRes, int nameRes, int dataRes) {
      this(type, id, iconRes, nameRes, dataRes, 0);
    }

    Item (int type, int id, int iconRes, int nameRes, int dataRes, int index) {
      this.type = type;
      this.id = id;
      this.iconRes = iconRes;
      this.nameRes = nameRes;
      this.dataRes = dataRes;
      this.index = index;
    }
  }

  private final List<Item> items = new ArrayList<>();
  private final List<TdApi.ForumTopicInfo> pinnedTopics = new ArrayList<>();
  private final List<Integer> savedPinnedOrder = new ArrayList<>();
  private @Nullable TdApi.ForumTopicInfo generalTopic;
  private boolean isForum, isBusy;

  private ItemTouchHelper touchHelper;
  private RecyclerView.Adapter<Holder> adapter;

  public ForumSettingsController (Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override
  public int getId () {
    return R.id.controller_forumSettings;
  }

  @Override
  public CharSequence getName () {
    return Lang.getString(R.string.ForumSettings);
  }

  private long chatId () {
    return getArgumentsStrict().chatId;
  }

  @Override
  protected void onCreateView (Context context, CustomRecyclerView recyclerView) {
    isForum = tdlib.isForum(chatId());
    recyclerView.setLayoutManager(new LinearLayoutManager(context, RecyclerView.VERTICAL, false));
    recyclerView.setOverScrollMode(View.OVER_SCROLL_NEVER);
    adapter = new SettingsRowsAdapter();
    recyclerView.setAdapter(adapter);
    touchHelper = new ItemTouchHelper(new PinnedTouchCallback());
    touchHelper.attachToRecyclerView(recyclerView);
    rebuildItems();
    tdlib.listeners().subscribeToChatUpdates(chatId(), this);
    if (isForum) {
      loadTopics();
    }
  }

  @Override
  public void destroy () {
    super.destroy();
    tdlib.listeners().unsubscribeFromChatUpdates(chatId(), this);
  }

  @Override
  public void onChatPermissionsChanged (long chatId, TdApi.ChatPermissions permissions) {
    runOnUiThreadOptional(this::refreshItems);
  }

  private boolean canCreateTopicsByMembers () {
    TdApi.Chat chat = tdlib.chat(chatId());
    return chat != null && chat.permissions.canCreateTopics;
  }

  private boolean isCreator () {
    return TD.isCreator(tdlib.chatStatus(chatId()));
  }

  private boolean canManageTopics () {
    return tdlib.canManageTopics(chatId());
  }

  private void rebuildItems () {
    items.clear();
    items.add(new Item(TYPE_GAP));
    if (isCreator()) {
      items.add(new Item(TYPE_TOGGLE, R.id.btn_toggleForum, R.drawable.baseline_forum_24, R.string.Topics, R.string.TopicsEnabledHint));
    }
    if (isForum) {
      if (generalTopic != null && tdlib.canToggleGeneralTopicHidden(generalTopic)) {
        items.add(new Item(TYPE_HEADER, R.string.GeneralTopicSettingsTitle));
        items.add(new Item(TYPE_TOGGLE, R.id.btn_showGeneralTopic, R.drawable.baseline_visibility_24, R.string.ShowGeneralTopic, R.string.GeneralTopicHiddenHint));
      }
      if (!pinnedTopics.isEmpty() && canManageTopics()) {
        items.add(new Item(TYPE_HEADER, R.string.PinnedTopicsSettingsTitle));
        for (int i = 0; i < pinnedTopics.size(); i++) {
          items.add(new Item(TYPE_PINNED, 0, 0, 0, 0, i));
        }
        items.add(new Item(TYPE_HINT, R.string.PinnedTopicsOrderHint));
      }
      if (tdlib.canRestrictMembers(chatId())) {
        items.add(new Item(TYPE_HEADER, R.string.Permissions));
        items.add(new Item(TYPE_TOGGLE, R.id.btn_membersCreateTopics, R.drawable.baseline_group_24, R.string.MembersCanCreateTopics, R.string.MembersCanCreateTopicsHint));
      }
    }
    items.add(new Item(TYPE_GAP));
  }

  private void refreshItems () {
    rebuildItems();
    adapter.notifyDataSetChanged();
  }

  private void loadTopics () {
    tdlib.topics().requestTopics(new TdApi.GetForumTopics(chatId(), "", 0, false, false, 0, 0, 0, MAX_PINNED_TOPICS), (result, error) -> {
      if (error != null) {
        UI.showError(error);
        return;
      }
      runOnUiThreadOptional(() -> {
        generalTopic = null;
        pinnedTopics.clear();
        savedPinnedOrder.clear();
        for (TdApi.ForumTopic topic : result.topics) {
          if (topic.info.isGeneral) {
            generalTopic = topic.info;
          }
          if (topic.isPinned) {
            pinnedTopics.add(topic.info);
            savedPinnedOrder.add(topic.info.forumTopicId);
          }
        }
        refreshItems();
      });
    });
  }

  private boolean isToggleChecked (int id) {
    if (id == R.id.btn_toggleForum) {
      return isForum;
    }
    if (id == R.id.btn_showGeneralTopic) {
      return generalTopic != null && !generalTopic.isHidden;
    }
    return canCreateTopicsByMembers();
  }

  private void onToggleClick (SettingView view, int id) {
    if (isBusy) {
      return;
    }
    final boolean enabled = !isToggleChecked(id);
    if (id == R.id.btn_toggleForum) {
      if (enabled) {
        toggleForum(view, true);
      } else {
        showConfirm(Lang.getString(R.string.TopicsDisableConfirm), Lang.getString(R.string.TopicsDisable), R.drawable.baseline_forum_24, OptionColor.RED, () -> toggleForum(view, false));
      }
    } else if (id == R.id.btn_showGeneralTopic) {
      toggleGeneral(view, enabled);
    } else if (id == R.id.btn_membersCreateTopics) {
      toggleMembersCreateTopics(view, enabled);
    }
  }

  private void toggleForum (SettingView view, boolean enabled) {
    TdApi.Supergroup supergroup = tdlib.chatToSupergroup(chatId());
    if (supergroup == null) {
      return;
    }
    request(view, enabled, new TdApi.ToggleSupergroupIsForum(supergroup.id, enabled, supergroup.hasForumTabs, supergroup.hasForumSidebar), () -> {
      isForum = enabled;
      generalTopic = null;
      pinnedTopics.clear();
      savedPinnedOrder.clear();
      refreshItems();
      if (enabled) {
        loadTopics();
      }
    });
  }

  private void toggleGeneral (SettingView view, boolean visible) {
    request(view, visible, new TdApi.ToggleGeneralForumTopicIsHidden(chatId(), !visible), this::loadTopics);
  }

  private void toggleMembersCreateTopics (SettingView view, boolean allowed) {
    TdApi.Chat chat = tdlib.chat(chatId());
    if (chat == null) {
      return;
    }
    TdApi.ChatPermissions p = chat.permissions;
    TdApi.ChatPermissions updated = new TdApi.ChatPermissions(
      p.canSendBasicMessages, p.canSendAudios, p.canSendDocuments, p.canSendPhotos, p.canSendVideos,
      p.canSendVideoNotes, p.canSendVoiceNotes, p.canSendPolls, p.canSendOtherMessages, p.canAddLinkPreviews,
      p.canReactToMessages, p.canEditTag, p.canChangeInfo, p.canInviteUsers, p.canPinMessages, allowed
    );
    isBusy = true;
    view.getToggler().setRadioEnabled(allowed, true);
    tdlib.setChatPermissions(chatId(), updated, success -> runOnUiThreadOptional(() -> {
      isBusy = false;
      if (!success) {
        view.getToggler().setRadioEnabled(!allowed, true);
      }
    }));
  }

  private <T extends TdApi.Object> void request (SettingView view, boolean enabled, TdApi.Function<T> function, Runnable onSuccess) {
    isBusy = true;
    view.getToggler().setRadioEnabled(enabled, true);
    tdlib.send(function, (result, error) -> {
      if (error != null) {
        UI.showError(error);
      }
      runOnUiThreadOptional(() -> {
        isBusy = false;
        if (error != null) {
          view.getToggler().setRadioEnabled(!enabled, true);
        } else {
          onSuccess.run();
        }
      });
    });
  }

  private void savePinnedOrder () {
    if (!isPinnedOrderChanged()) {
      return;
    }
    final int[] ids = new int[pinnedTopics.size()];
    for (int i = 0; i < ids.length; i++) {
      ids[i] = pinnedTopics.get(i).forumTopicId;
    }
    tdlib.send(new TdApi.SetPinnedForumTopics(chatId(), ids), (ok, error) -> {
      if (error != null) {
        UI.showError(error);
      }
      runOnUiThreadOptional(() -> {
        if (error != null) {
          loadTopics();
        } else {
          savedPinnedOrder.clear();
          for (int id : ids) {
            savedPinnedOrder.add(id);
          }
        }
      });
    });
  }

  private boolean isPinnedOrderChanged () {
    if (pinnedTopics.size() != savedPinnedOrder.size()) {
      return true;
    }
    for (int i = 0; i < pinnedTopics.size(); i++) {
      if (pinnedTopics.get(i).forumTopicId != savedPinnedOrder.get(i)) {
        return true;
      }
    }
    return false;
  }

  private static class Holder extends RecyclerView.ViewHolder {
    Holder (View itemView) {
      super(itemView);
    }
  }

  private class SettingsRowsAdapter extends RecyclerView.Adapter<Holder> {
    @Override
    public int getItemViewType (int position) {
      return items.get(position).type;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder (@NonNull ViewGroup parent, int viewType) {
      Context context = parent.getContext();
      switch (viewType) {
        case TYPE_TOGGLE:
          return new Holder(createToggleRow(context));
        case TYPE_HEADER:
          return new Holder(createHeader(context));
        case TYPE_HINT:
          return new Holder(createHint(context));
        case TYPE_PINNED:
          return createPinnedHolder(context);
        default: {
          View gap = new View(context);
          gap.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(8f)));
          return new Holder(gap);
        }
      }
    }

    @Override
    public void onBindViewHolder (@NonNull Holder holder, int position) {
      Item item = items.get(position);
      View view = holder.itemView;
      switch (item.type) {
        case TYPE_TOGGLE: {
          SettingView row = (SettingView) view;
          row.setIcon(item.iconRes);
          row.setName(item.nameRes);
          row.setData(item.dataRes);
          row.getToggler().setRadioEnabled(isToggleChecked(item.id), false);
          row.setOnClickListener(v -> onToggleClick(row, item.id));
          break;
        }
        case TYPE_HEADER:
        case TYPE_HINT:
          ((TextView) view).setText(Lang.getString(item.nameRes));
          break;
        case TYPE_PINNED:
          ((PinnedRow) view).bind(pinnedTopics.get(item.index));
          break;
      }
    }

    @Override
    public int getItemCount () {
      return items.size();
    }
  }

  private SettingView createToggleRow (Context context) {
    SettingView view = new SettingView(context, tdlib);
    view.setType(SettingView.TYPE_INFO_COMPACT);
    view.setSwapDataAndName();
    view.addToggler();
    view.forcePadding(0, Screen.dp(56f));
    view.checkRtl(true);
    view.addThemeListeners(this);
    return view;
  }

  private TextView createHeader (Context context) {
    TextView label = new NoScrollTextView(context);
    label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
    label.setTypeface(Fonts.getRobotoMedium());
    label.setPadding(Screen.dp(16f), Screen.dp(16f), Screen.dp(16f), Screen.dp(8f));
    label.setGravity(Lang.gravity());
    label.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    label.setTextColor(Theme.getColor(ColorId.textLink));
    addThemeTextColorListener(label, ColorId.textLink);
    ViewSupport.setThemedBackground(label, ColorId.filling, this);
    return label;
  }

  private TextView createHint (Context context) {
    TextView hint = new NoScrollTextView(context);
    hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    hint.setTypeface(Fonts.getRobotoRegular());
    hint.setPadding(Screen.dp(16f), Screen.dp(4f), Screen.dp(16f), Screen.dp(16f));
    hint.setGravity(Lang.gravity());
    hint.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    hint.setTextColor(Theme.getColor(ColorId.textLight));
    addThemeTextColorListener(hint, ColorId.textLight);
    ViewSupport.setThemedBackground(hint, ColorId.filling, this);
    return hint;
  }

  private Holder createPinnedHolder (Context context) {
    PinnedRow row = new PinnedRow(context);
    Holder holder = new Holder(row);
    row.handle.setOnTouchListener((v, event) -> {
      if (event.getAction() == MotionEvent.ACTION_DOWN) {
        touchHelper.startDrag(holder);
      }
      return false;
    });
    return holder;
  }

  private class PinnedRow extends LinearLayout {
    final TopicIconView iconView;
    final TextView nameView;
    final ImageView handle;

    PinnedRow (Context context) {
      super(context);
      setOrientation(HORIZONTAL);
      setGravity(Gravity.CENTER_VERTICAL);
      setPadding(Screen.dp(16f), 0, Screen.dp(16f), 0);
      setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(52f)));
      ViewSupport.setThemedBackground(this, ColorId.filling, ForumSettingsController.this);

      iconView = new TopicIconView(context, tdlib, 4, 14f);
      addView(iconView, new LinearLayout.LayoutParams(Screen.dp(30f), Screen.dp(30f)));

      nameView = new NoScrollTextView(context);
      nameView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
      nameView.setTypeface(Fonts.getRobotoRegular());
      nameView.setSingleLine(true);
      nameView.setEllipsize(TextUtils.TruncateAt.END);
      nameView.setTextColor(Theme.getColor(ColorId.text));
      addThemeTextColorListener(nameView, ColorId.text);
      LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
      nameParams.leftMargin = nameParams.rightMargin = Screen.dp(16f);
      addView(nameView, nameParams);

      handle = new ImageView(context);
      handle.setScaleType(ImageView.ScaleType.CENTER);
      handle.setImageResource(R.drawable.baseline_drag_handle_24);
      handle.setColorFilter(Theme.getColor(ColorId.icon));
      addThemeFilterListener(handle, ColorId.icon);
      addView(handle, new LinearLayout.LayoutParams(Screen.dp(48f), ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void bind (TdApi.ForumTopicInfo info) {
      final long emojiId = info.icon != null ? info.icon.customEmojiId : 0;
      iconView.setBackgroundVisible(false);
      iconView.setEmoji(emojiId, null);
      iconView.setLetter(emojiId == 0 ? info.name : null);
      nameView.setText(info.name);
    }
  }

  private class PinnedTouchCallback extends ItemTouchHelper.Callback {
    @Override
    public int getMovementFlags (@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder holder) {
      return holder.getItemViewType() == TYPE_PINNED ? makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) : 0;
    }

    @Override
    public boolean isLongPressDragEnabled () {
      return false;
    }

    @Override
    public boolean canDropOver (@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder current, @NonNull RecyclerView.ViewHolder target) {
      return target.getItemViewType() == TYPE_PINNED;
    }

    @Override
    public boolean onMove (@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder holder, @NonNull RecyclerView.ViewHolder target) {
      final int from = holder.getBindingAdapterPosition();
      final int to = target.getBindingAdapterPosition();
      if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || target.getItemViewType() != TYPE_PINNED) {
        return false;
      }
      final int firstPosition = from - items.get(from).index;
      pinnedTopics.add(to - firstPosition, pinnedTopics.remove(from - firstPosition));
      for (int i = 0; i < pinnedTopics.size(); i++) {
        items.set(firstPosition + i, new Item(TYPE_PINNED, 0, 0, 0, 0, i));
      }
      adapter.notifyItemMoved(from, to);
      return true;
    }

    @Override
    public void clearView (@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder holder) {
      super.clearView(rv, holder);
      savePinnedOrder();
    }

    @Override
    public void onSwiped (@NonNull RecyclerView.ViewHolder holder, int direction) { }
  }
}
