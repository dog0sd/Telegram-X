package org.thunderdog.challegram.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibForumTopicManager;
import org.thunderdog.challegram.tool.UI;

import java.util.HashMap;
import java.util.Map;

import me.vkryl.core.lambda.RunnableData;

public final class TopicNotifications {
  private static final Map<String, TdApi.ChatNotificationSettings> PENDING = new HashMap<>();

  private TopicNotifications () { }

  private static String pendingKey (Tdlib tdlib, long chatId, int forumTopicId) {
    return tdlib.id() + ":" + chatId + ":" + forumTopicId;
  }

  public static @Nullable TdApi.ChatNotificationSettings settings (Tdlib tdlib, long chatId, int forumTopicId) {
    TdApi.ForumTopic topic = tdlib.forumTopic(chatId, new TdApi.MessageTopicForum(forumTopicId));
    return topic != null ? topic.notificationSettings : null;
  }

  public static int inheritedMuteFor (Tdlib tdlib, long chatId) {
    TdApi.ChatNotificationSettings chat = tdlib.chatSettings(chatId);
    if (chat != null && !chat.useDefaultMuteFor) {
      return chat.muteFor;
    }
    TdApi.ScopeNotificationSettings scope = tdlib.scopeNotificationSettings(chatId);
    return scope != null ? scope.muteFor : 0;
  }

  public static boolean inheritedShowPreview (Tdlib tdlib, long chatId) {
    TdApi.ChatNotificationSettings chat = tdlib.chatSettings(chatId);
    return chat != null && !chat.useDefaultShowPreview ? chat.showPreview : tdlib.notifications().defaultShowPreview(chatId);
  }

  public static boolean inheritedDisablePinned (Tdlib tdlib, long chatId) {
    TdApi.ChatNotificationSettings chat = tdlib.chatSettings(chatId);
    return chat != null && !chat.useDefaultDisablePinnedMessageNotifications ? chat.disablePinnedMessageNotifications : tdlib.notifications().defaultDisablePinnedMessages(chatId);
  }

  public static boolean inheritedDisableMentions (Tdlib tdlib, long chatId) {
    TdApi.ChatNotificationSettings chat = tdlib.chatSettings(chatId);
    return chat != null && !chat.useDefaultDisableMentionNotifications ? chat.disableMentionNotifications : tdlib.notifications().defaultDisableMentions(chatId);
  }

  public static boolean showPreview (Tdlib tdlib, long chatId, @NonNull TdApi.ChatNotificationSettings settings) {
    return settings.useDefaultShowPreview ? inheritedShowPreview(tdlib, chatId) : settings.showPreview;
  }

  public static boolean disablePinned (Tdlib tdlib, long chatId, @NonNull TdApi.ChatNotificationSettings settings) {
    return settings.useDefaultDisablePinnedMessageNotifications ? inheritedDisablePinned(tdlib, chatId) : settings.disablePinnedMessageNotifications;
  }

  public static boolean disableMentions (Tdlib tdlib, long chatId, @NonNull TdApi.ChatNotificationSettings settings) {
    return settings.useDefaultDisableMentionNotifications ? inheritedDisableMentions(tdlib, chatId) : settings.disableMentionNotifications;
  }

  public static TdApi.ChatNotificationSettings copy (TdApi.ChatNotificationSettings s) {
    return new TdApi.ChatNotificationSettings(
      s.useDefaultMuteFor, s.muteFor,
      s.useDefaultSound, s.soundId,
      s.useDefaultShowPreview, s.showPreview,
      s.useDefaultMuteStories, s.muteStories,
      s.useDefaultStorySound, s.storySoundId,
      s.useDefaultShowStoryPoster, s.showStoryPoster,
      s.useDefaultDisablePinnedMessageNotifications, s.disablePinnedMessageNotifications,
      s.useDefaultDisableMentionNotifications, s.disableMentionNotifications
    );
  }

  public static void setMuteFor (Tdlib tdlib, long chatId, int forumTopicId, int muteFor, @Nullable Runnable after) {
    update(tdlib, chatId, forumTopicId, s -> {
      s.useDefaultMuteFor = false;
      s.muteFor = muteFor;
    }, after);
  }

  public static void resetMuteFor (Tdlib tdlib, long chatId, int forumTopicId, @Nullable Runnable after) {
    update(tdlib, chatId, forumTopicId, s -> s.useDefaultMuteFor = true, after);
  }

  public static boolean isCustomized (@Nullable TdApi.ChatNotificationSettings s) {
    return s != null && (
      !s.useDefaultMuteFor ||
      !s.useDefaultSound ||
      !s.useDefaultShowPreview ||
      !s.useDefaultDisablePinnedMessageNotifications ||
      !s.useDefaultDisableMentionNotifications
    );
  }

  public static void resetAll (Tdlib tdlib, long chatId, int forumTopicId, @Nullable Runnable after) {
    update(tdlib, chatId, forumTopicId, s -> {
      s.useDefaultMuteFor = true;
      s.useDefaultSound = true;
      s.useDefaultShowPreview = true;
      s.useDefaultDisablePinnedMessageNotifications = true;
      s.useDefaultDisableMentionNotifications = true;
    }, after);
  }

  public static void setShowPreview (Tdlib tdlib, long chatId, int forumTopicId, boolean show) {
    final boolean inherited = inheritedShowPreview(tdlib, chatId);
    update(tdlib, chatId, forumTopicId, s -> {
      s.useDefaultShowPreview = show == inherited;
      s.showPreview = show;
    }, null);
  }

  public static void setDisablePinned (Tdlib tdlib, long chatId, int forumTopicId, boolean disable) {
    final boolean inherited = inheritedDisablePinned(tdlib, chatId);
    update(tdlib, chatId, forumTopicId, s -> {
      s.useDefaultDisablePinnedMessageNotifications = disable == inherited;
      s.disablePinnedMessageNotifications = disable;
    }, null);
  }

  public static void setDisableMentions (Tdlib tdlib, long chatId, int forumTopicId, boolean disable) {
    final boolean inherited = inheritedDisableMentions(tdlib, chatId);
    update(tdlib, chatId, forumTopicId, s -> {
      s.useDefaultDisableMentionNotifications = disable == inherited;
      s.disableMentionNotifications = disable;
    }, null);
  }

  private static void update (Tdlib tdlib, long chatId, int forumTopicId, RunnableData<TdApi.ChatNotificationSettings> change, @Nullable Runnable after) {
    TdApi.ChatNotificationSettings current;
    synchronized (PENDING) {
      current = PENDING.get(pendingKey(tdlib, chatId, forumTopicId));
    }
    if (current == null) {
      current = settings(tdlib, chatId, forumTopicId);
    }
    if (current != null) {
      apply(tdlib, chatId, forumTopicId, current, change, after);
      return;
    }
    tdlib.topics().requestTopic(new TdlibForumTopicManager.Key(chatId, forumTopicId), (topic, error) -> {
      if (error != null) {
        UI.showError(error);
      } else {
        apply(tdlib, chatId, forumTopicId, topic.notificationSettings, change, after);
      }
    });
  }

  private static void apply (Tdlib tdlib, long chatId, int forumTopicId, TdApi.ChatNotificationSettings current, RunnableData<TdApi.ChatNotificationSettings> change, @Nullable Runnable after) {
    TdApi.ChatNotificationSettings updated = copy(current);
    change.runWithData(updated);
    final String key = pendingKey(tdlib, chatId, forumTopicId);
    synchronized (PENDING) {
      PENDING.put(key, updated);
    }
    tdlib.send(new TdApi.SetForumTopicNotificationSettings(chatId, forumTopicId, updated), (ok, error) -> {
      synchronized (PENDING) {
        if (PENDING.get(key) == updated) {
          PENDING.remove(key);
        }
      }
      if (error != null) {
        UI.showError(error);
      } else if (after != null) {
        tdlib.ui().post(after);
      }
    });
  }
}
