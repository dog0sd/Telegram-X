package org.thunderdog.challegram.data;

import android.widget.Toast;

import androidx.annotation.DrawableRes;
import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibForumTopicManager;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.ui.MessagesController;
import org.thunderdog.challegram.ui.ShareController;
import org.thunderdog.challegram.ui.TopicInfoController;
import org.thunderdog.challegram.ui.TopicNotificationsController;
import org.thunderdog.challegram.util.StringList;

import java.util.ArrayList;
import java.util.List;

import me.vkryl.core.collection.IntList;
import me.vkryl.core.lambda.RunnableData;

public final class TopicActions {
  public static final int CONTEXT_LIST = 1;
  public static final int CONTEXT_PREVIEW = 1 << 1;
  public static final int CONTEXT_CHAT = 1 << 2;
  public static final int CONTEXT_INFO = 1 << 3;

  private static final int CONTEXT_ANY = CONTEXT_LIST | CONTEXT_PREVIEW | CONTEXT_CHAT | CONTEXT_INFO;

  private static final int[] ORDER = {
    R.id.btn_topicInfo,
    R.id.btn_markChatAsRead,
    R.id.btn_pinUnpinChat,
    R.id.btn_mute,
    R.id.btn_notificationSettings,
    R.id.btn_toggleTopicClosed,
    R.id.btn_toggleGeneralHidden,
    R.id.btn_copyLink,
    R.id.btn_shareLink,
    R.id.btn_searchInTopic,
    R.id.btn_unpinAll,
    R.id.btn_delete
  };

  public static final class Action {
    public final @IdRes int id;
    public final @DrawableRes int icon;
    public final String title;
    public final int color;

    private Action (@IdRes int id, @DrawableRes int icon, String title, int color) {
      this.id = id;
      this.icon = icon;
      this.title = title;
      this.color = color;
    }
  }

  private TopicActions () { }

  public static boolean hasUnread (@NonNull TdApi.ForumTopic topic) {
    return topic.unreadCount > 0 || topic.unreadMentionCount > 0 || topic.unreadReactionCount > 0 || topic.unreadPollVoteCount > 0;
  }

  public static List<Action> actions (Tdlib tdlib, @NonNull TdApi.ForumTopic topic, int context) {
    final List<Action> actions = new ArrayList<>();
    for (int id : ORDER) {
      if ((contextsOf(id) & context) != 0 && isAvailable(tdlib, topic, id)) {
        actions.add(newAction(tdlib, topic, id));
      }
    }
    return actions;
  }

  public static boolean isAvailable (Tdlib tdlib, @NonNull TdApi.ForumTopic topic, @IdRes int id) {
    final TdApi.ForumTopicInfo info = topic.info;
    if (id == R.id.btn_topicInfo || id == R.id.btn_notificationSettings || id == R.id.btn_searchInTopic || id == R.id.btn_mute || id == R.id.btn_unmute) {
      return true;
    } else if (id == R.id.btn_markChatAsRead) {
      return hasUnread(topic);
    } else if (id == R.id.btn_pinUnpinChat) {
      return tdlib.canPinTopic(info);
    } else if (id == R.id.btn_toggleTopicClosed) {
      return tdlib.canEditTopic(info) && !(info.isGeneral && info.isHidden);
    } else if (id == R.id.btn_toggleGeneralHidden) {
      return tdlib.canToggleGeneralTopicHidden(info);
    } else if (id == R.id.btn_copyLink || id == R.id.btn_shareLink) {
      return tdlib.isSupergroup(info.chatId);
    } else if (id == R.id.btn_unpinAll) {
      return tdlib.canPinMessages(tdlib.chat(info.chatId));
    } else if (id == R.id.btn_delete) {
      return tdlib.canDeleteTopic(info);
    }
    return false;
  }

  public static boolean isTopicAction (@IdRes int id) {
    if (id == R.id.btn_unmute) {
      return true;
    }
    for (int actionId : ORDER) {
      if (actionId == id) {
        return true;
      }
    }
    return false;
  }

  private static int contextsOf (@IdRes int id) {
    if (id == R.id.btn_topicInfo) {
      return CONTEXT_LIST;
    } else if (id == R.id.btn_markChatAsRead) {
      return CONTEXT_ANY;
    } else if (id == R.id.btn_pinUnpinChat || id == R.id.btn_mute || id == R.id.btn_toggleTopicClosed) {
      return CONTEXT_LIST | CONTEXT_PREVIEW;
    } else if (id == R.id.btn_notificationSettings || id == R.id.btn_shareLink) {
      return CONTEXT_LIST | CONTEXT_INFO;
    } else if (id == R.id.btn_toggleGeneralHidden || id == R.id.btn_copyLink) {
      return CONTEXT_LIST;
    } else if (id == R.id.btn_searchInTopic) {
      return CONTEXT_LIST | CONTEXT_INFO;
    } else if (id == R.id.btn_unpinAll) {
      return CONTEXT_CHAT | CONTEXT_INFO;
    } else if (id == R.id.btn_delete) {
      return CONTEXT_LIST | CONTEXT_PREVIEW;
    }
    return 0;
  }

  private static Action newAction (Tdlib tdlib, TdApi.ForumTopic topic, @IdRes int id) {
    final TdApi.ForumTopicInfo info = topic.info;
    if (id == R.id.btn_topicInfo) {
      return new Action(id, R.drawable.baseline_info_24, Lang.getString(R.string.TopicInfo), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_markChatAsRead) {
      return new Action(id, R.drawable.baseline_done_all_24, Lang.getString(R.string.MarkAsRead), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_pinUnpinChat) {
      return new Action(id, topic.isPinned ? R.drawable.deproko_baseline_pin_undo_24 : R.drawable.deproko_baseline_pin_24, Lang.getString(topic.isPinned ? R.string.Unpin : R.string.Pin), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_mute) {
      final boolean muted = tdlib.isForumTopicMuted(info.chatId, topic);
      return new Action(muted ? R.id.btn_unmute : R.id.btn_mute, muted ? R.drawable.baseline_notifications_24 : R.drawable.baseline_notifications_off_24, Lang.getString(muted ? R.string.Unmute : R.string.Mute), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_notificationSettings) {
      return new Action(id, R.drawable.baseline_settings_24, Lang.getString(R.string.TopicNotificationSettings), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_toggleTopicClosed) {
      return new Action(id, info.isClosed ? R.drawable.baseline_lock_open_24 : R.drawable.baseline_lock_24, Lang.getString(info.isClosed ? R.string.ReopenTopic : R.string.CloseTopic), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_toggleGeneralHidden) {
      return new Action(id, R.drawable.baseline_visibility_24, Lang.getString(info.isHidden ? R.string.ShowGeneralTopic : R.string.HideGeneralTopic), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_copyLink) {
      return new Action(id, R.drawable.baseline_link_24, Lang.getString(R.string.CopyLink), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_shareLink) {
      return new Action(id, R.drawable.baseline_share_24, Lang.getString(R.string.ShareLink), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_searchInTopic) {
      return new Action(id, R.drawable.baseline_search_24, Lang.getString(R.string.SearchInTopic), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_unpinAll) {
      return new Action(id, R.drawable.deproko_baseline_pin_undo_24, Lang.getString(R.string.UnpinAll), ViewController.OptionColor.NORMAL);
    } else if (id == R.id.btn_delete) {
      return new Action(id, R.drawable.baseline_delete_24, Lang.getString(R.string.DeleteTopic), ViewController.OptionColor.RED);
    }
    throw new IllegalArgumentException(Lang.getResourceEntryName(id));
  }

  public static void fill (List<Action> actions, IntList ids, @Nullable IntList icons, StringList strings) {
    for (Action action : actions) {
      ids.append(action.id);
      if (icons != null) {
        icons.append(action.icon);
      }
      strings.append(action.title);
    }
  }

  public static void showOptions (ViewController<?> controller, @NonNull TdApi.ForumTopic topic, int context, @Nullable Runnable onDeleted) {
    final List<Action> actions = actions(controller.tdlib(), topic, context);
    if (actions.isEmpty()) {
      return;
    }
    final int[] ids = new int[actions.size()], icons = new int[actions.size()], colors = new int[actions.size()];
    final String[] titles = new String[actions.size()];
    for (int i = 0; i < ids.length; i++) {
      Action action = actions.get(i);
      ids[i] = action.id;
      icons[i] = action.icon;
      colors[i] = action.color;
      titles[i] = action.title;
    }
    controller.showOptions(topic.info.name, ids, titles, colors, icons, (itemView, id) -> {
      perform(controller, topic, id, onDeleted);
      return true;
    });
  }

  public static void perform (ViewController<?> controller, @NonNull TdApi.ForumTopic topic, @IdRes int id, @Nullable Runnable onDeleted) {
    final Tdlib tdlib = controller.tdlib();
    if (!isAvailable(tdlib, topic, id)) {
      UI.showToast(R.string.TopicActionNotAllowed, Toast.LENGTH_SHORT);
      return;
    }
    final TdApi.ForumTopicInfo info = topic.info;
    final long chatId = info.chatId;
    final int forumTopicId = info.forumTopicId;
    if (id == R.id.btn_topicInfo) {
      openInfo(controller, chatId, forumTopicId);
    } else if (id == R.id.btn_markChatAsRead) {
      tdlib.markForumTopicAsRead(topic);
    } else if (id == R.id.btn_pinUnpinChat) {
      tdlib.toggleForumTopicIsPinned(chatId, forumTopicId, !topic.isPinned);
    } else if (id == R.id.btn_mute || id == R.id.btn_unmute) {
      tdlib.ui().toggleTopicMute(controller, chatId, forumTopicId);
    } else if (id == R.id.btn_notificationSettings) {
      TopicNotificationsController c = new TopicNotificationsController(controller.context(), tdlib);
      c.setArguments(new TopicNotificationsController.Args(chatId, forumTopicId));
      controller.navigateTo(c);
    } else if (id == R.id.btn_toggleTopicClosed) {
      tdlib.toggleForumTopicIsClosed(chatId, forumTopicId, !info.isClosed);
    } else if (id == R.id.btn_toggleGeneralHidden) {
      tdlib.toggleGeneralForumTopicIsHidden(chatId, !info.isHidden);
    } else if (id == R.id.btn_copyLink) {
      requestLink(controller, info, link -> UI.copyText(link.link, R.string.CopiedLink));
    } else if (id == R.id.btn_shareLink) {
      requestLink(controller, info, link -> shareLink(controller, link.link));
    } else if (id == R.id.btn_searchInTopic) {
      searchInTopic(controller, chatId, forumTopicId);
    } else if (id == R.id.btn_unpinAll) {
      controller.showConfirm(Lang.getString(R.string.UnpinAllTopicMessagesConfirm, info.name), Lang.getString(R.string.UnpinAll), R.drawable.deproko_baseline_pin_undo_24, ViewController.OptionColor.RED, () ->
        tdlib.send(new TdApi.UnpinAllForumTopicMessages(chatId, forumTopicId), tdlib.typedOkHandler())
      );
    } else if (id == R.id.btn_delete) {
      controller.showConfirm(Lang.getString(R.string.DeleteTopicConfirm, info.name), Lang.getString(R.string.DeleteTopic), R.drawable.baseline_delete_24, ViewController.OptionColor.RED, () ->
        tdlib.deleteForumTopic(chatId, forumTopicId, () -> {
          closeTopicScreens(controller, chatId, forumTopicId);
          if (onDeleted != null) {
            onDeleted.run();
          }
        })
      );
    }
  }

  public static void requestLink (ViewController<?> controller, @NonNull TdApi.ForumTopicInfo info, @NonNull RunnableData<TdApi.MessageLink> callback) {
    controller.tdlib().topics().requestTopicLink(new TdlibForumTopicManager.Key(info.chatId, info.forumTopicId), (link, error) -> controller.runOnUiThreadOptional(() -> {
      if (error != null) {
        UI.showError(error);
      } else {
        callback.runWithData(link);
      }
    }));
  }

  public static void shareLink (ViewController<?> controller, @NonNull String link) {
    ShareController c = new ShareController(controller.context(), controller.tdlib());
    c.setArguments(new ShareController.Args(link).setShare(link, null));
    c.show();
  }

  public static void openInfo (ViewController<?> controller, long chatId, int forumTopicId) {
    TopicInfoController c = new TopicInfoController(controller.context(), controller.tdlib());
    c.setArguments(new TopicInfoController.Args(chatId, forumTopicId));
    controller.navigateTo(c);
  }

  private static void searchInTopic (ViewController<?> controller, long chatId, int forumTopicId) {
    if (controller instanceof MessagesController && isTopicScreen(controller, chatId, forumTopicId)) {
      ((MessagesController) controller).startSearch();
      return;
    }
    final int previousIndex = controller.stackSize() - 2;
    final ViewController<?> previous = previousIndex >= 0 ? controller.stackItemAt(previousIndex) : null;
    if (previous instanceof MessagesController && isTopicScreen(previous, chatId, forumTopicId)) {
      previous.addOneShotFocusListener(((MessagesController) previous)::startSearch);
      controller.navigateBack();
      return;
    }
    controller.tdlib().ui().openChat(controller, chatId, new TdlibUi.ChatOpenParameters()
      .keepStack()
      .messageTopic(new TdApi.MessageTopicForum(forumTopicId))
      .afterFocus(() -> {
        ViewController<?> current = controller.context().navigation().getCurrentStackItem();
        if (current instanceof MessagesController && isTopicScreen(current, chatId, forumTopicId)) {
          ((MessagesController) current).startSearch();
        }
      })
    );
  }

  public static boolean isTopicScreen (@Nullable ViewController<?> controller, long chatId, int forumTopicId) {
    if (controller instanceof MessagesController) {
      MessagesController messages = (MessagesController) controller;
      return !messages.inPreviewMode() && messages.getChatId() == chatId
        && messages.getMessageTopicId() instanceof TdApi.MessageTopicForum
        && ((TdApi.MessageTopicForum) messages.getMessageTopicId()).forumTopicId == forumTopicId;
    }
    if (controller instanceof TopicInfoController) {
      TopicInfoController.Args args = ((TopicInfoController) controller).getArguments();
      return args != null && args.chatId == chatId && args.forumTopicId == forumTopicId;
    }
    return false;
  }

  private static void closeTopicScreens (ViewController<?> controller, long chatId, int forumTopicId) {
    if (controller.isDestroyed()) {
      return;
    }
    for (int index = controller.stackSize() - 2; index >= 0; index--) {
      if (isTopicScreen(controller.stackItemAt(index), chatId, forumTopicId)) {
        controller.destroyStackItemAt(index);
      }
    }
    if (isTopicScreen(controller, chatId, forumTopicId)) {
      controller.navigateBack();
    }
  }
}
