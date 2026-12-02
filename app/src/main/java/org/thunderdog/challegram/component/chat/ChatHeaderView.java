/*
 * This file is a part of Telegram X
 * Copyright © 2014 (tgx-android@pm.me)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * File created on 10/08/2015 at 19:56
 */
package org.thunderdog.challegram.component.chat;

import android.content.Context;
import android.view.MotionEvent;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.data.ThreadInfo;
import org.thunderdog.challegram.loader.AvatarReceiver;
import org.thunderdog.challegram.navigation.ComplexHeaderView;
import org.thunderdog.challegram.navigation.HeaderView;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ThemeDeprecated;
import org.thunderdog.challegram.tool.Screen;

import me.vkryl.core.StringUtils;
import tgx.td.ChatId;

public class ChatHeaderView extends ComplexHeaderView {
  public interface Callback {
    void onChatHeaderClick ();
    default boolean onChatHeaderSlideOffPrepare () {
      return false;
    }
    default void onChatHeaderSlideOffStart (MotionEvent event) { }
    default void onChatHeaderSlideOffMovement (MotionEvent event) { }
    default void onChatHeaderSlideOffFinish (MotionEvent event, boolean apply) { }
  }

  private Callback callback;

  public ChatHeaderView (Context context, Tdlib tdlib, @Nullable ViewController<?> parent) {
    super(context, tdlib, parent);
    setPhotoOpenDisabled(true);
    setOnClickListener(v -> {
      if (callback != null) {
        callback.onChatHeaderClick();
      }
    });
    setUseDefaultClickListener(true);
    setBackgroundResource(ThemeDeprecated.headerSelector());
    setInnerMargins(Screen.dp(56f), Screen.dp(49f));
  }

  private CharSequence forcedSubtitle;

  public void setForcedSubtitle (CharSequence subtitle) {
    if (!StringUtils.equalsOrBothEmpty(forcedSubtitle, subtitle)) {
      this.forcedSubtitle = subtitle;
      setNoStatus(!StringUtils.isEmpty(subtitle));
      if (hasSubtitle()) {
        setSubtitle(subtitle);
      }
    }
  }

  private CharSequence forcedTitle;

  public void setForcedTitle (CharSequence title) {
    if (!StringUtils.equalsOrBothEmpty(forcedTitle, title)) {
      this.forcedTitle = title;
      if (!StringUtils.isEmpty(title)) {
        setTitle(title.toString());
      }
      invalidate();
    }
  }

  private boolean chatStatusEnabled = true;
  private @Nullable TdApi.MessageTopic chatStatusTopic;

  public void setChatStatusEnabled (boolean enabled) {
    this.chatStatusEnabled = enabled;
  }

  public void setChatStatusTopic (@Nullable TdApi.MessageTopic topic) {
    this.chatStatusTopic = topic;
  }

  private long forcedEmojiId;

  public void setForcedEmoji (long customEmojiId) {
    if (forcedEmojiId != customEmojiId) {
      forcedEmojiId = customEmojiId;
      if (tdlib != null) {
        setEmojiStatus(forcedEmojiUser());
      }
    }
  }

  private @Nullable TdApi.User forcedEmojiUser () {
    if (forcedEmojiId == 0) {
      return null;
    }
    TdApi.User user = new TdApi.User();
    user.isPremium = true;
    user.emojiStatus = new TdApi.EmojiStatus(new TdApi.EmojiStatusTypeCustomEmoji(forcedEmojiId), 0);
    return user;
  }

  public void setCallback (Callback callback) {
    this.callback = callback;
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(HeaderView.getSize(scaleFactor != 0f, true), MeasureSpec.EXACTLY));
  }

  @Override
  public void setScaleFactor (float scaleFactor, float fromFactor, float toScaleFactor, boolean byScroll) {
    if (this.scaleFactor != scaleFactor) {
      boolean layout = this.scaleFactor == 0f || scaleFactor == 0f;
      super.setScaleFactor(scaleFactor, fromFactor, toScaleFactor, byScroll);
      if (layout) {
        setEnabled(scaleFactor == 0f);
        requestLayout();
      }
    }
  }

  private float touchDownY;
  private boolean inSlideOff;

  @Override
  public boolean onTouchEvent (MotionEvent e) {
    if (callback == null) {
      return false;
    }
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        touchDownY = e.getY();
        break;
      case MotionEvent.ACTION_MOVE:
        if (!inSlideOff && e.getY() - touchDownY > Screen.getTouchSlop() && callback.onChatHeaderSlideOffPrepare()) {
          startSlideOff(e);
        }
        if (inSlideOff) {
          callback.onChatHeaderSlideOffMovement(e);
          return true;
        }
        break;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL:
        if (inSlideOff) {
          inSlideOff = false;
          callback.onChatHeaderSlideOffFinish(e, e.getActionMasked() == MotionEvent.ACTION_UP);
          return true;
        }
        break;
    }
    return super.onTouchEvent(e);
  }

  private void startSlideOff (MotionEvent e) {
    inSlideOff = true;
    if (getParent() != null) {
      getParent().requestDisallowInterceptTouchEvent(true);
    }
    MotionEvent cancel = MotionEvent.obtain(e);
    cancel.setAction(MotionEvent.ACTION_CANCEL);
    super.onTouchEvent(cancel);
    cancel.recycle();
    callback.onChatHeaderSlideOffStart(e);
  }

  public void setChat (Tdlib tdlib, TdApi.Chat chat, @Nullable ThreadInfo messageThread) {
    this.tdlib = tdlib;

    if (chat == null) {
      setText("Debug controller", "nobody should find this view");
      return;
    }

    getAvatarReceiver().requestChat(tdlib, chat.id, AvatarReceiver.Options.FULL_SIZE);
    setShowVerify(tdlib.chatVerified(chat));
    setShowScam(tdlib.chatScam(chat));
    setShowFake(tdlib.chatFake(chat));
    setShowMute(tdlib.chatNeedsMuteIcon(chat));
    setShowLock(ChatId.isSecret(chat.id));
    if (messageThread != null) {
      setEmojiStatus(null);
      setText(messageThread.chatHeaderTitle(), !StringUtils.isEmpty(forcedSubtitle) ? forcedSubtitle : messageThread.chatHeaderSubtitle());
      setExpandedSubtitle(null);
      setUseRedHighlight(false);
      attachChatStatus(messageThread.getChatId(), messageThread.getMessageTopicId());
    } else {
      setEmojiStatus(forcedEmojiId != 0 ? forcedEmojiUser() : tdlib.isSelfChat(chat) ? null : tdlib.chatUser(chat));
      setText(!StringUtils.isEmpty(forcedTitle) ? forcedTitle.toString() : tdlib.chatTitle(chat), !StringUtils.isEmpty(forcedSubtitle) ? forcedSubtitle : tdlib.status().chatStatus(chat));
      setExpandedSubtitle(tdlib.status().chatStatusExpanded(chat));
      setUseRedHighlight(tdlib.isRedTeam(chat.id));
      if (chatStatusEnabled) {
        attachChatStatus(chat.id, chatStatusTopic);
      } else {
        removeChatStatus();
      }
    }
  }

  // Updates (new)

  private Tdlib tdlib;

  public void updateUserStatus (TdApi.Chat chat) {
    if (StringUtils.isEmpty(forcedSubtitle)) {
      setSubtitle(tdlib.status().chatStatus(chat));
      setExpandedSubtitle(tdlib.status().chatStatusExpanded(chat));
    }
  }
}
