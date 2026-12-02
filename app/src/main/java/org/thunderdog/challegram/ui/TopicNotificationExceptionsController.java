package org.thunderdog.challegram.ui;

import android.content.Context;
import android.view.View;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.base.SettingView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TopicNotifications;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.v.CustomRecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class TopicNotificationExceptionsController extends RecyclerViewController<TopicNotificationExceptionsController.Args> implements View.OnClickListener {
  public static class Args {
    public final long chatId;
    public final boolean isPicker;

    public Args (long chatId, boolean isPicker) {
      this.chatId = chatId;
      this.isPicker = isPicker;
    }
  }

  private static final int PAGE_SIZE = 100;
  private static final long RELOAD_DELAY_MS = 300L;

  private SettingsAdapter adapter;
  private final List<TdApi.ForumTopic> topics = new ArrayList<>();
  private boolean isLoaded, reloadScheduled;
  private int loadGeneration;

  public TopicNotificationExceptionsController (Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override
  public int getId () {
    return R.id.controller_topicNotificationExceptions;
  }

  @Override
  public CharSequence getName () {
    return Lang.getString(isPicker() ? R.string.ChooseTopic : R.string.TopicNotificationExceptions);
  }

  private long chatId () {
    return getArgumentsStrict().chatId;
  }

  private boolean isPicker () {
    return getArgumentsStrict().isPicker;
  }

  @Override
  protected void onCreateView (Context context, CustomRecyclerView recyclerView) {
    adapter = new SettingsAdapter(this) {
      @Override
      protected void setValuedSetting (ListItem item, SettingView view, boolean isUpdate) {
        view.setData(item.getStringValue());
      }
    };
    recyclerView.setLayoutManager(new LinearLayoutManager(context, RecyclerView.VERTICAL, false));
    recyclerView.setAdapter(adapter);
    load();
  }

  @Override
  public void onFocus () {
    super.onFocus();
    if (isLoaded) {
      load();
    }
  }

  private void load () {
    requestPage(0, 0, 0, new ArrayList<>(), ++loadGeneration);
  }

  private void reloadOnUiThread () {
    runOnUiThreadOptional(() -> {
      if (reloadScheduled) {
        return;
      }
      reloadScheduled = true;
      runOnUiThreadOptional(() -> {
        reloadScheduled = false;
        load();
      }, null, RELOAD_DELAY_MS);
    });
  }

  private void requestPage (int offsetDate, long offsetMessageId, int offsetForumTopicId, List<TdApi.ForumTopic> result, int generation) {
    tdlib.topics().requestTopics(new TdApi.GetForumTopics(chatId(), "", 0, false, false, offsetDate, offsetMessageId, offsetForumTopicId, PAGE_SIZE), (forumTopics, error) -> runOnUiThreadOptional(() -> {
      if (generation != loadGeneration) {
        return;
      }
      if (error != null) {
        UI.showError(error);
        return;
      }
      Collections.addAll(result, forumTopics.topics);
      if (isEndReached(forumTopics)) {
        topics.clear();
        topics.addAll(result);
        isLoaded = true;
        buildItems();
      } else {
        requestPage(forumTopics.nextOffsetDate, forumTopics.nextOffsetMessageId, forumTopics.nextOffsetForumTopicId, result, generation);
      }
    }));
  }

  private static boolean isEndReached (TdApi.ForumTopics result) {
    return result.topics.length == 0 || (result.nextOffsetDate == 0 && result.nextOffsetMessageId == 0 && result.nextOffsetForumTopicId == 0);
  }

  private List<TdApi.ForumTopic> filterTopics (boolean customized) {
    List<TdApi.ForumTopic> result = new ArrayList<>();
    for (TdApi.ForumTopic topic : topics) {
      if (TopicNotifications.isCustomized(topic.notificationSettings) == customized) {
        result.add(topic);
      }
    }
    return result;
  }

  private void buildItems () {
    final List<ListItem> items = new ArrayList<>();
    if (isPicker()) {
      List<TdApi.ForumTopic> available = filterTopics(false);
      if (available.isEmpty()) {
        items.add(new ListItem(ListItem.TYPE_EMPTY, 0, 0, R.string.NoTopicsToChoose));
      } else {
        items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
        addTopicItems(items, available, false);
        items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
      }
    } else {
      List<TdApi.ForumTopic> exceptions = filterTopics(true);
      items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
      items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_addTopicException, R.drawable.baseline_add_24, R.string.AddTopicException).setTextColorId(ColorId.textNeutral));
      if (!exceptions.isEmpty()) {
        items.add(new ListItem(ListItem.TYPE_SEPARATOR_FULL));
        addTopicItems(items, exceptions, true);
      }
      items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
      items.add(new ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.TopicNotificationExceptionsHint));
      if (!exceptions.isEmpty()) {
        items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
        items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_deleteAllTopicExceptions, R.drawable.baseline_delete_24, R.string.DeleteAllTopicExceptions).setTextColorId(ColorId.textNegative));
        items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
      }
    }
    adapter.setItems(items, false);
  }

  private void addTopicItems (List<ListItem> items, List<TdApi.ForumTopic> topics, boolean needValue) {
    boolean first = true;
    for (TdApi.ForumTopic topic : topics) {
      if (!first) {
        items.add(new ListItem(ListItem.TYPE_SEPARATOR));
      }
      first = false;
      ListItem item = new ListItem(needValue ? ListItem.TYPE_VALUED_SETTING_COMPACT : ListItem.TYPE_SETTING, R.id.btn_topicException, R.drawable.baseline_forum_24, topic.info.name, false).setLongId(topic.info.forumTopicId);
      if (needValue) {
        item.setStringValue(exceptionValue(topic.notificationSettings));
      }
      items.add(item);
    }
  }

  private String exceptionValue (TdApi.ChatNotificationSettings settings) {
    if (!settings.useDefaultMuteFor) {
      return TdlibUi.getValueForSettings(settings.muteFor);
    }
    return Lang.getString(R.string.TopicNotificationsCustom);
  }

  @Override
  public void onClick (View v) {
    final int id = v.getId();
    if (id == R.id.btn_addTopicException) {
      TopicNotificationExceptionsController c = new TopicNotificationExceptionsController(context, tdlib);
      c.setArguments(new Args(chatId(), true));
      navigateTo(c);
    } else if (id == R.id.btn_deleteAllTopicExceptions) {
      showConfirm(Lang.getString(R.string.DeleteAllTopicExceptionsConfirm), Lang.getString(R.string.DeleteAllTopicExceptions), R.drawable.baseline_delete_24, OptionColor.RED, () -> {
        for (TdApi.ForumTopic topic : filterTopics(true)) {
          TopicNotifications.resetAll(tdlib, chatId(), topic.info.forumTopicId, this::reloadOnUiThread);
        }
      });
    } else if (id == R.id.btn_topicException) {
      ListItem item = (ListItem) v.getTag();
      final int forumTopicId = (int) item.getLongId();
      if (isPicker()) {
        TopicNotificationsController c = new TopicNotificationsController(context, tdlib);
        c.setArguments(new TopicNotificationsController.Args(chatId(), forumTopicId));
        c.addOneShotFocusListener(c::destroyPreviousStackItem);
        navigateTo(c);
      } else {
        tdlib.ui().showTopicMuteOptions(this, chatId(), forumTopicId, this::reloadOnUiThread);
      }
    }
  }
}
