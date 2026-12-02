package org.thunderdog.challegram.component.dialogs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.data.TGChat;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.loader.ComplexReceiver;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibStatusManager;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.DrawAlgorithms;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Icons;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.PorterDuffPaint;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.util.text.Counter;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSets;
import org.thunderdog.challegram.util.text.TextMedia;
import org.thunderdog.challegram.widget.BaseView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.support.RippleSupport;

import me.vkryl.core.ColorUtils;
import me.vkryl.core.StringUtils;
import me.vkryl.core.collection.IntList;

public class TopicView extends BaseView implements TdlibStatusManager.HelperTarget {
  public static int getRowHeight () {
    return ChatView.getViewHeight(Settings.instance().getChatListMode());
  }
  public static int getSeparatorLeft () {
    return ChatView.getLeftPadding(Settings.instance().getChatListMode());
  }

  private static final float HIDDEN_BADGE_PADDING_H = 6f;
  private static final float HIDDEN_BADGE_MARGIN_LEFT = 8f;

  protected final ComplexReceiver iconReceiver;
  private @Nullable TGTopic topic;
  private final TdlibStatusManager.Helper statusHelper;
  private boolean attached, statusEnabled;

  public TopicView (Context context, Tdlib tdlib) {
    super(context, tdlib);
    RippleSupport.setTransparentSelector(this);
    iconReceiver = new ComplexReceiver(this);
    statusHelper = new TdlibStatusManager.Helper(UI.getContext(context), tdlib, this, null);
    setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
  }

  public void attach () {
    attached = true;
    iconReceiver.attach();
    updateStatusSubscription();
    layoutChatAction();
  }

  public void detach () {
    attached = false;
    iconReceiver.detach();
    statusHelper.detachFromAnyChat();
  }

  public void invalidateIcon (Text text, @Nullable TextMedia specificMedia) {
    if (!text.invalidateMediaContent(iconReceiver, specificMedia)) {
      text.requestMedia(iconReceiver);
    }
    invalidate();
  }

  private int listMode () {
    return topic != null ? topic.listMode() : Settings.instance().getChatListMode();
  }

  public @Nullable TGTopic getTopic () {
    return topic;
  }

  public void setTopic (@Nullable TGTopic topic) {
    if (this.topic != topic) {
      if (this.topic != null) {
        this.topic.detach(this);
      }
      this.topic = topic;
      if (topic != null) {
        topic.attach(this);
      }
    }
    if (topic != null) {
      topic.checkLayout(getMeasuredWidth());
    }
    requestIcon();
    updateStatusSubscription();
    layoutChatAction();
    invalidate();
  }

  public void onTopicChanged () {
    layoutChatAction();
    invalidate();
  }

  public void requestIcon () {
    Text iconText = topic != null ? topic.iconText() : null;
    if (iconText != null) {
      iconText.requestMedia(iconReceiver);
    } else {
      iconReceiver.clear();
    }
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(getRowHeight(), MeasureSpec.EXACTLY));
    if (topic != null) {
      topic.checkLayout(getMeasuredWidth());
    }
    layoutChatAction();
  }

  public void setStatusEnabled (boolean enabled) {
    if (statusEnabled != enabled) {
      statusEnabled = enabled;
      updateStatusSubscription();
      layoutChatAction();
      invalidate();
    }
  }

  private void updateStatusSubscription () {
    if (attached && statusEnabled && topic != null) {
      statusHelper.attachToChat(topic.chatId(), new TdApi.MessageTopicForum(topic.forumTopicId()));
    } else {
      statusHelper.detachFromAnyChat();
    }
  }

  protected int getPreviewWidth () {
    return topic != null ? getMeasuredWidth() - ChatView.getLeftPadding(listMode()) - ChatView.getRightPadding() - Math.round(
      topic.counter().getScaledWidth(ChatView.getTimePaddingLeft()) + topic.mentionCounter().getScaledWidth(ChatView.getTimePaddingLeft()) + topic.reactionCounter().getScaledWidth(ChatView.getTimePaddingLeft())
    ) : 0;
  }

  @Override
  public void layoutChatAction () {
    String text = statusHelper.fullText();
    int width = getPreviewWidth();
    int iconWidth = statusHelper.actionIconWidth();
    statusHelper.setDrawingText(width > 0 && !StringUtils.isEmpty(text) ?
      new Text.Builder(text, width, TGChat.getTextStyleProvider(listMode()), TextColorSets.Regular.LINK)
        .singleLine()
        .addFlags(Lang.rtl() ? Text.FLAG_ALIGN_RIGHT : 0)
        .lineMarginProvider((lineIndex, y, defaultMaxWidth, lineHeight) -> iconWidth)
        .noClickable()
        .build() : null);
  }

  @Override
  public void invalidateTypingPart (boolean onlyIcon) {
    if (!onlyIcon) {
      layoutChatAction();
    }
    invalidate();
  }

  @Override
  public boolean canLoop () {
    return attached && statusEnabled;
  }

  @Override
  public boolean canAnimate () {
    return canLoop() && isParentVisible();
  }

  protected void drawPreview (Canvas c, @Nullable Text preview, int left, int top) {
    drawPreview(c, preview, null, null, left, top);
  }

  private void drawPreview (Canvas c, @Nullable Text preview, @Nullable Text prefix, @Nullable IntList icons, int left, int top) {
    TdlibStatusManager.ChatState state = statusHelper.drawingState();
    float visibility = state != null ? state.visibility() : 0f;
    int right = getMeasuredWidth() - left;
    final int listMode = listMode();
    final boolean inlinePrefix = listMode == Settings.CHAT_MODE_2LINE;
    if (visibility < 1f) {
      int prefixWidth = prefix != null && inlinePrefix ? prefix.getWidth() : 0;
      int previewTop = top;
      if (prefix != null) {
        prefix.draw(c, left, right, 0, top, null, 1f - visibility);
        if (!inlinePrefix) {
          previewTop += prefix.getNextLineHeight();
        }
      } else if (!inlinePrefix && preview != null && preview.getLineCount() == 1) {
        previewTop += ChatView.getSingleLineOffset(listMode);
      }
      if (preview != null) {
        if (icons != null) {
          drawPreviewIcons(c, preview, icons, left + prefixWidth, previewTop, 1f - visibility);
        }
        preview.draw(c, Lang.rtl() ? left : left + prefixWidth, Lang.rtl() ? right - prefixWidth : right, 0, previewTop, null, 1f - visibility);
      }
    }
    Text statusText = statusHelper.drawingText();
    if (visibility > 0f && statusText != null) {
      int statusTop = inlinePrefix ? top : top + ChatView.getSingleLineOffset(listMode);
      DrawAlgorithms.drawStatus(c, state, Lang.rtl() ? getMeasuredWidth() - left : left, statusTop + statusText.getLineHeight() / 2f,
        ColorUtils.alphaColor(visibility, statusText.getTextColor()), this, ColorId.textLink);
      statusText.draw(c, left, right, 0, statusTop, null, visibility);
    }
  }

  private void drawPreviewIcons (Canvas c, Text preview, IntList icons, int left, int top, float alpha) {
    final boolean rtl = Lang.rtl();
    final int viewWidth = getMeasuredWidth();
    Paint paint = PorterDuffPaint.get(ColorId.chatListIcon, alpha);
    int x = left;
    for (int i = 0; i < icons.size(); i++) {
      Drawable d = getSparseDrawable(icons.get(i), ColorId.NONE);
      int y = top + preview.getLineHeight(false) / 2 - d.getMinimumHeight() / 2;
      Drawables.drawRtl(c, d, x, y, paint, viewWidth, rtl);
      x += Screen.dp(18f);
    }
  }

  @Override
  protected void onDraw (Canvas c) {
    if (topic == null) {
      return;
    }
    final boolean rtl = Lang.rtl();
    final int viewWidth = getMeasuredWidth();
    final int listMode = listMode();
    final int leftPadding = ChatView.getLeftPadding(listMode);

    c.drawText(topic.time(), rtl ? ChatView.getTimePaddingRight() : viewWidth - ChatView.getTimePaddingRight() - topic.timeWidth(), ChatView.getTitleTop(listMode), ChatView.getTimePaint());

    Text title = topic.title();
    if (title != null) {
      title.draw(c, leftPadding, ChatView.getTitleTop2(listMode));
      int markLeft = leftPadding + title.getWidth() + ChatView.getMutePadding();
      if (topic.isHiddenGeneral()) {
        Text hiddenBadge = topic.hiddenBadge();
        if (hiddenBadge != null) {
          drawHiddenBadge(c, markLeft, ChatView.getTitleTop2(listMode), title.getLineHeight(false), viewWidth, rtl);
          markLeft += topic.hiddenBadgeWidth() + Screen.dp(HIDDEN_BADGE_MARGIN_LEFT);
        }
      }
      if (topic.isClosed()) {
        Drawable lock = Drawables.get(R.drawable.baseline_lock_16);
        Drawables.drawRtl(c, lock, markLeft, ChatView.getMuteTop(listMode), Paints.getIconLightPorterDuffPaint(), viewWidth, rtl);
        markLeft += lock.getMinimumWidth() + ChatView.getMutePadding();
      }
      if (topic.isMuted()) {
        Icons.drawBitmapRtl(c, R.drawable.deproko_baseline_notifications_off_24, markLeft, ChatView.getMuteTop(listMode), Paints.getChatsMutePaint(), viewWidth, rtl);
      }
    }

    drawPreview(c, topic.preview(), topic.prefix(), topic.previewIcons(), leftPadding, ChatView.getTextTop(listMode));

    float counterRight = viewWidth - ChatView.getRightPadding();
    float radius = ChatView.getCounterRadius();
    float centerY = ChatView.getCounterTop(listMode);
    Counter counter = topic.counter();
    counter.draw(c, counterRight - radius, centerY, Gravity.RIGHT, 1f);
    counterRight -= counter.getScaledWidth(ChatView.getTimePaddingLeft());
    topic.mentionCounter().draw(c, counterRight - radius, centerY, Gravity.RIGHT, 1f, this, ColorId.badgeText);
    counterRight -= topic.mentionCounter().getScaledWidth(ChatView.getTimePaddingLeft());
    topic.reactionCounter().draw(c, counterRight - radius, centerY, Gravity.RIGHT, 1f, this, ColorId.badgeFailedText);

    drawIcon(c, listMode, rtl, viewWidth);
  }

  private void drawHiddenBadge (Canvas c, int markLeft, int titleTop, int titleLineHeight, int viewWidth, boolean rtl) {
    final int paddingH = Screen.dp(HIDDEN_BADGE_PADDING_H);
    final int height = topic.hiddenBadgeHeight();
    final int top = titleTop + (titleLineHeight - height) / 2;
    final int badgeWidth = topic.hiddenBadgeWidth();
    final int left = rtl ? viewWidth - markLeft - badgeWidth : markLeft;
    RectF rect = Paints.getRectF();
    rect.set(left, top, left + badgeWidth, top + height);
    float radius = height / 2f;
    c.drawRoundRect(rect, radius, radius, Paints.fillingPaint(ColorUtils.alphaColor(topic.hiddenBadgeBackgroundAlpha(), Theme.getColor(ColorId.separator))));
    Text hiddenBadge = topic.hiddenBadge();
    if (hiddenBadge != null) {
      hiddenBadge.draw(c, left + paddingH, top + (height - hiddenBadge.getHeight()) / 2, null, 1f, iconReceiver);
    }
  }

  private void drawIcon (Canvas c, int listMode, boolean rtl, int viewWidth) {
    int size = ChatView.getAvatarSize(listMode);
    int left = rtl ? viewWidth - ChatView.getAvatarLeft(listMode) - size : ChatView.getAvatarLeft(listMode);
    int top = ChatView.getAvatarTop(listMode);
    Text iconText = topic.iconText();
    if (iconText != null) {
      iconText.draw(c, left + (size - iconText.getWidth()) / 2, top + (size - iconText.getHeight()) / 2, null, 1f, iconReceiver);
    }
  }
}
