package org.thunderdog.challegram.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.util.text.Highlight;

import me.vkryl.core.StringUtils;

public class TGFoundTopic {
  private final Tdlib tdlib;
  private final TdApi.ForumTopicInfo info;
  private final @Nullable Highlight highlight;

  public TGFoundTopic (Tdlib tdlib, @NonNull TdApi.ForumTopicInfo info, @Nullable String query) {
    this.tdlib = tdlib;
    this.info = info;
    this.highlight = !StringUtils.isEmpty(query) && !StringUtils.isEmpty(info.name) ? Highlight.valueOf(info.name, query) : null;
  }

  public TdApi.ForumTopicInfo info () {
    return info;
  }

  public long chatId () {
    return info.chatId;
  }

  public int forumTopicId () {
    return info.forumTopicId;
  }

  public TdApi.MessageTopicForum messageTopic () {
    return new TdApi.MessageTopicForum(info.forumTopicId);
  }

  public String name () {
    return info.name;
  }

  public @Nullable Highlight highlight () {
    return highlight;
  }

  public String chatTitle () {
    return tdlib.chatTitle(info.chatId);
  }

  public boolean isClosed () {
    return info.isClosed;
  }

  public long customEmojiId () {
    return info.icon != null ? info.icon.customEmojiId : 0;
  }

  public String iconGlyph () {
    return customEmojiId() != 0 ? "" : TGTopic.iconGlyph(info);
  }

}
