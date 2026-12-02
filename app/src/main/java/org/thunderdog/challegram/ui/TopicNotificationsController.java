package org.thunderdog.challegram.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.base.SettingView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TopicNotifications;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibForumTopicManager;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.v.CustomRecyclerView;

import java.util.ArrayList;
import java.util.List;

import me.vkryl.core.StringUtils;

public class TopicNotificationsController extends RecyclerViewController<TopicNotificationsController.Args> implements View.OnClickListener, TdlibForumTopicManager.Observer {
  public static class Args {
    public final long chatId;
    public final int forumTopicId;

    public Args (long chatId, int forumTopicId) {
      this.chatId = chatId;
      this.forumTopicId = forumTopicId;
    }
  }

  private SettingsAdapter adapter;
  private TdlibForumTopicManager.Key key;
  private TdApi.ForumTopic topic;
  private ListItem muteItem, previewItem, mentionsItem, pinnedItem, mentionsInfo, pinnedInfo;

  public TopicNotificationsController (Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override
  public int getId () {
    return R.id.controller_topicNotifications;
  }

  @Override
  public CharSequence getName () {
    if (topic != null && !StringUtils.isEmpty(topic.info.name)) {
      return Lang.getString(R.string.TopicNotificationsFor, topic.info.name);
    }
    return Lang.getString(R.string.Notifications);
  }

  private long chatId () {
    return getArgumentsStrict().chatId;
  }

  private int topicId () {
    return getArgumentsStrict().forumTopicId;
  }

  @Override
  protected void onCreateView (Context context, CustomRecyclerView recyclerView) {
    adapter = new SettingsAdapter(this) {
      @Override
      protected void setValuedSetting (ListItem item, SettingView view, boolean isUpdate) {
        view.setData(item.getStringValue());
        if (item.getViewType() == ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER) {
          view.getToggler().setRadioEnabled(item.isSelected(), isUpdate);
        }
      }
    };
    recyclerView.setLayoutManager(new LinearLayoutManager(context, RecyclerView.VERTICAL, false));
    recyclerView.setAdapter(adapter);
    buildItems();

    key = new TdlibForumTopicManager.Key(chatId(), topicId());
    TdlibForumTopicManager.Entry entry = tdlib.topics().findAndObserve(key, this);
    if (entry != null && entry.value != null) {
      topic = entry.value;
      refresh();
    }
  }

  @Override
  public void destroy () {
    super.destroy();
    if (key != null) {
      tdlib.topics().stopObserving(key, this);
    }
  }

  private void buildItems () {
    final long chatId = chatId();
    final List<ListItem> items = new ArrayList<>();
    items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
    items.add(muteItem = new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.btn_topicMute, R.drawable.baseline_notifications_24, R.string.Notifications));
    items.add(new ListItem(ListItem.TYPE_SEPARATOR_FULL));
    items.add(previewItem = new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, R.id.btn_topicPreview, R.drawable.baseline_visibility_24, R.string.MessagePreview));
    items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
    items.add(new ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, Lang.getString(R.string.CustomNotificationsHint), false));
    if (tdlib.canDisableMentions(chatId) || tdlib.canDisablePinnedMessageNotifications(chatId)) {
      items.add(new ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.Prioritize));
    }
    if (tdlib.canDisableMentions(chatId)) {
      items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
      items.add(mentionsItem = new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, R.id.btn_topicMentions, 0, R.string.Mentions));
      items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
      items.add(mentionsInfo = new ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.MentionsOff));
    }
    if (tdlib.canDisablePinnedMessageNotifications(chatId)) {
      items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
      items.add(pinnedItem = new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, R.id.btn_topicPinnedMessages, 0, R.string.PinnedMessages));
      items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
      items.add(pinnedInfo = new ListItem(ListItem.TYPE_DESCRIPTION, 0, 0, R.string.PinnedMessagesOff));
    }
    adapter.setItems(items, false);
  }

  private void refresh () {
    final TdApi.ChatNotificationSettings settings = topic != null ? topic.notificationSettings : null;
    if (settings == null) {
      return;
    }
    if (headerView != null) {
      headerView.setTitle(this);
    }
    final long chatId = chatId();
    muteItem.setStringValue(muteHint(settings));
    previewItem.setSelected(TopicNotifications.showPreview(tdlib, chatId, settings));
    previewItem.setStringValue(Lang.getString(settings.useDefaultShowPreview ? R.string.MessagePreviewDefault : settings.showPreview ? R.string.MessagePreviewEnabled : R.string.MessagePreviewDisabled));
    adapter.updateValuedSetting(muteItem);
    adapter.updateValuedSetting(previewItem);
    if (mentionsItem != null) {
      final boolean disabled = TopicNotifications.disableMentions(tdlib, chatId, settings);
      mentionsItem.setSelected(!disabled);
      mentionsItem.setStringValue(Lang.getString(settings.useDefaultDisableMentionNotifications ? R.string.MentionsDefault : disabled ? R.string.MentionsDisabled : R.string.MentionsEnabled));
      mentionsInfo.setString(!disabled ? R.string.MentionsOff : R.string.MentionsOn);
      adapter.updateValuedSetting(mentionsItem);
      adapter.updateValuedSetting(mentionsInfo);
    }
    if (pinnedItem != null) {
      final boolean disabled = TopicNotifications.disablePinned(tdlib, chatId, settings);
      pinnedItem.setSelected(!disabled);
      pinnedItem.setStringValue(Lang.getString(settings.useDefaultDisablePinnedMessageNotifications ? R.string.PinnedDefault : disabled ? R.string.PinnedDisabled : R.string.PinnedEnabled));
      pinnedInfo.setString(!disabled ? R.string.PinnedMessagesOff : R.string.PinnedMessagesOn);
      adapter.updateValuedSetting(pinnedItem);
      adapter.updateValuedSetting(pinnedInfo);
    }
  }

  private String muteHint (TdApi.ChatNotificationSettings settings) {
    final int muteFor = settings.useDefaultMuteFor ? TopicNotifications.inheritedMuteFor(tdlib, chatId()) : settings.muteFor;
    return TdlibUi.getValueForSettings(muteFor, settings.useDefaultMuteFor);
  }

  @Override
  public void onClick (View v) {
    final TdApi.ChatNotificationSettings settings = topic != null ? topic.notificationSettings : null;
    if (settings == null) {
      return;
    }
    final long chatId = chatId();
    final int topicId = topicId();
    final int id = v.getId();
    if (id == R.id.btn_topicMute) {
      tdlib.ui().showTopicMuteOptions(this, chatId, topicId, null);
    } else if (id == R.id.btn_topicPreview) {
      TopicNotifications.setShowPreview(tdlib, chatId, topicId, !TopicNotifications.showPreview(tdlib, chatId, settings));
    } else if (id == R.id.btn_topicMentions) {
      TopicNotifications.setDisableMentions(tdlib, chatId, topicId, !TopicNotifications.disableMentions(tdlib, chatId, settings));
    } else if (id == R.id.btn_topicPinnedMessages) {
      TopicNotifications.setDisablePinned(tdlib, chatId, topicId, !TopicNotifications.disablePinned(tdlib, chatId, settings));
    }
  }

  private void reload () {
    TdlibForumTopicManager.Entry entry = tdlib.topics().findOrRequest(key, null);
    if (entry != null && entry.value != null) {
      runOnUiThreadOptional(() -> {
        topic = entry.value;
        refresh();
      });
    }
  }

  @Override
  public void onTopicFound (TdlibForumTopicManager.Key key, TdApi.ForumTopic topic, boolean inPlace) {
    runOnUiThreadOptional(() -> {
      this.topic = topic;
      refresh();
    });
  }

  @Override
  public void onTopicLoadFailed (TdlibForumTopicManager.Key key, TdApi.Error error) {
    runOnUiThreadOptional(() -> UI.showError(error));
  }

  @Override
  public void onTopicUpdated (TdlibForumTopicManager.Key key, TdApi.ForumTopic topic) {
    onTopicFound(key, topic, true);
  }

  @Override
  public void onTopicInfoUpdated (TdlibForumTopicManager.Key key, TdApi.ForumTopicInfo topicInfo) {
    reload();
  }
}
