package org.thunderdog.challegram.component.dialogs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.config.Config;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.ContentPreview;
import org.thunderdog.challegram.data.TGChat;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.loader.AvatarReceiver;
import org.thunderdog.challegram.loader.ComplexReceiver;
import org.thunderdog.challegram.support.RippleSupport;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.util.text.Highlight;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSet;
import org.thunderdog.challegram.util.text.TextColorSets;
import org.thunderdog.challegram.util.text.TextMedia;
import org.thunderdog.challegram.widget.BaseView;

import java.util.concurrent.TimeUnit;

import me.vkryl.android.util.SingleViewProvider;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.StringUtils;
import tgx.td.MessageId;
import tgx.td.Td;

public class ForumMessageView extends BaseView {
  private static final float BADGE_TEXT_SIZE = 13f;
  private static final long BADGE_MEDIA_KEY_COUNT = 1;
  private static final float BADGE_HEIGHT = 20f;
  private static final float BADGE_PADDING_H = 6f;
  private static final float BADGE_MARGIN_LEFT = 8f;
  private static final float BADGE_MAX_TEXT_WIDTH = 140f;
  private static final float BADGE_BACKGROUND_ALPHA = 0.12f;

  private final AvatarReceiver avatarReceiver;
  private final ComplexReceiver textReceiver;

  private @Nullable TdApi.Message message;
  private @Nullable String query;
  private @Nullable TdApi.ForumTopicInfo topicInfo;

  private @Nullable Text title, subtitle, badge;
  private String time = "";
  private int timeWidth;
  private int listMode = Settings.instance().getChatListMode();

  public ForumMessageView (Context context, Tdlib tdlib) {
    super(context, tdlib);
    avatarReceiver = new AvatarReceiver(this);
    textReceiver = new ComplexReceiver(this, Config.MAX_ANIMATED_EMOJI_REFRESH_RATE);
    RippleSupport.setTransparentSelector(this);
    setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
  }

  public void attach () {
    avatarReceiver.attach();
    textReceiver.attach();
  }

  public void detach () {
    avatarReceiver.detach();
    textReceiver.detach();
  }

  public void clear () {
    setMessage(null, null, null);
  }

  public void setMessage (@Nullable TdApi.Message message, @Nullable String query, @Nullable TdApi.ForumTopicInfo topicInfo) {
    this.message = message;
    this.query = query;
    this.topicInfo = topicInfo;
    if (message != null) {
      avatarReceiver.requestMessageSender(tdlib, message.senderId, AvatarReceiver.Options.NONE);
      setPreviewChatId(null, message.chatId, null, new MessageId(message.chatId, message.id), null);
      time = Lang.timeOrDateShort(message.date, TimeUnit.SECONDS);
      timeWidth = (int) U.measureText(time, ChatView.getTimePaint());
    } else {
      avatarReceiver.clear();
      clearPreviewChat();
      time = "";
      timeWidth = 0;
    }
    buildLayout();
    invalidate();
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(ChatView.getViewHeight(Settings.instance().getChatListMode()), MeasureSpec.EXACTLY));
    buildLayout();
  }

  private void buildLayout () {
    listMode = Settings.instance().getChatListMode();
    final int width = getMeasuredWidth();
    if (width <= 0 || message == null) {
      title = subtitle = badge = null;
      textReceiver.clear();
      return;
    }
    final int left = ChatView.getLeftPadding(listMode);
    final int right = ChatView.getRightPadding();

    badge = buildBadge();
    int reserved = right + (timeWidth > 0 ? timeWidth + ChatView.getTimePaddingLeft() : 0);
    if (badge != null) {
      reserved += badge.getWidth() + Screen.dp(BADGE_PADDING_H) * 2 + Screen.dp(BADGE_MARGIN_LEFT);
    }
    int titleAvail = width - left - reserved;
    title = titleAvail > 0 ?
      new Text.Builder(tdlib.senderName(message, true, false), titleAvail, TGChat.getTitleStyleProvider(listMode), TextColorSets.Regular.NORMAL)
        .singleLine()
        .allBold()
        .clipTextArea()
        .noClickable()
        .build() : null;

    subtitle = buildSubtitle(width - left - right);
  }

  private int badgeColor () {
    return TGTopic.displayIconColor();
  }

  private final TextColorSet badgeColorSet = new TextColorSet() {
    @Override
    public int defaultTextColor () {
      return badgeColor();
    }
  };

  private @Nullable Text buildBadge () {
    if (topicInfo == null || StringUtils.isEmpty(topicInfo.name)) {
      return null;
    }
    final int maxWidth = Screen.dp(BADGE_MAX_TEXT_WIDTH);
    final long emojiId = topicInfo.icon != null ? topicInfo.icon.customEmojiId : 0;
    final Text text;
    if (emojiId != 0) {
      String raw = "\uD83D\uDE00 " + topicInfo.name;
      TdApi.FormattedText formatted = new TdApi.FormattedText(raw, new TdApi.TextEntity[] {
        new TdApi.TextEntity(0, 2, new TdApi.TextEntityTypeCustomEmoji(emojiId))
      });
      text = new Text.Builder(tdlib, formatted, null, maxWidth, Paints.robotoStyleProvider(BADGE_TEXT_SIZE), badgeColorSet, this::invalidateBadgeMedia)
        .singleLine()
        .allBold()
        .noClickable()
        .build();
    } else {
      text = new Text.Builder(topicInfo.name, maxWidth, Paints.robotoStyleProvider(BADGE_TEXT_SIZE), badgeColorSet)
        .singleLine()
        .allBold()
        .noClickable()
        .build();
    }
    if (text.hasMedia()) {
      text.requestMedia(textReceiver, 0, BADGE_MEDIA_KEY_COUNT);
    }
    return text;
  }

  private void invalidateBadgeMedia (Text text, @Nullable TextMedia specificMedia) {
    if (badge == text && !text.invalidateMediaContent(textReceiver, specificMedia)) {
      text.requestMedia(textReceiver, 0, BADGE_MEDIA_KEY_COUNT);
    }
    invalidate();
  }

  private @Nullable Text buildSubtitle (int availWidth) {
    if (availWidth <= 0) {
      return null;
    }
    ContentPreview preview = ContentPreview.getChatListPreview(tdlib, message.chatId, message, true);
    TdApi.FormattedText text = preview != null ? preview.buildFormattedText(false) : null;
    if (Td.isEmpty(text)) {
      return null;
    }
    Highlight highlight = !StringUtils.isEmpty(query) ? Highlight.valueOf(text.text, query) : null;
    final boolean singleLine = listMode == Settings.CHAT_MODE_2LINE;
    Text subtitle = new Text.Builder(tdlib, text, null, availWidth, TGChat.getTextStyleProvider(listMode), TextColorSets.Regular.LIGHT, (changedText, specificMedia) -> {
      if (this.subtitle == changedText && !changedText.invalidateMediaContent(textReceiver, specificMedia)) {
        changedText.requestMedia(textReceiver, BADGE_MEDIA_KEY_COUNT, Integer.MAX_VALUE);
      }
    })
      .viewProvider(new SingleViewProvider(this))
      .maxLineCount(singleLine ? 1 : 2)
      .highlight(highlight)
      .textFlags(Text.FLAG_ELLIPSIZE_NEWLINE)
      .ignoreNewLines(singleLine)
      .ignoreContinuousNewLines()
      .noClickable()
      .build();
    if (subtitle.hasMedia()) {
      subtitle.requestMedia(textReceiver, BADGE_MEDIA_KEY_COUNT, Integer.MAX_VALUE);
    }
    return subtitle;
  }

  @Override
  protected void onDraw (Canvas c) {
    if (message == null) {
      return;
    }
    final boolean rtl = Lang.rtl();
    final int viewWidth = getMeasuredWidth();

    final int avatarSize = ChatView.getAvatarSize(listMode);
    final int avatarLeft = rtl ? viewWidth - ChatView.getAvatarLeft(listMode) - avatarSize : ChatView.getAvatarLeft(listMode);
    final int avatarTop = ChatView.getAvatarTop(listMode);
    avatarReceiver.setBounds(avatarLeft, avatarTop, avatarLeft + avatarSize, avatarTop + avatarSize);
    if (avatarReceiver.needPlaceholder()) {
      avatarReceiver.drawPlaceholder(c);
    }
    avatarReceiver.draw(c);

    final int left = ChatView.getLeftPadding(listMode);
    if (title != null) {
      int titleTop = ChatView.getTitleTop2(listMode);
      title.draw(c, left, titleTop);
      if (badge != null) {
        drawBadge(c, left + title.getWidth() + Screen.dp(BADGE_MARGIN_LEFT), titleTop, title.getLineHeight(false));
      }
    }
    if (subtitle != null) {
      int subtitleTop = ChatView.getTextTop(listMode);
      if (listMode != Settings.CHAT_MODE_2LINE && subtitle.getLineCount() == 1) {
        subtitleTop += ChatView.getSingleLineOffset(listMode);
      }
      subtitle.draw(c, left, subtitleTop, null, 1f, textReceiver);
    }
    if (!time.isEmpty()) {
      c.drawText(time, rtl ? ChatView.getTimePaddingRight() : viewWidth - ChatView.getTimePaddingRight() - timeWidth, ChatView.getTitleTop(listMode), ChatView.getTimePaint());
    }
  }

  private void drawBadge (Canvas c, int left, int titleTop, int titleLineHeight) {
    final int paddingH = Screen.dp(BADGE_PADDING_H);
    final int height = Screen.dp(BADGE_HEIGHT);
    final int top = titleTop + (titleLineHeight - height) / 2;
    RectF rect = Paints.getRectF();
    rect.set(left, top, left + badge.getWidth() + paddingH * 2, top + height);
    float radius = height / 2f;
    c.drawRoundRect(rect, radius, radius, Paints.fillingPaint(ColorUtils.alphaColor(BADGE_BACKGROUND_ALPHA, badgeColor())));
    badge.draw(c, left + paddingH, top + (height - badge.getHeight()) / 2, null, 1f, textReceiver);
  }
}
