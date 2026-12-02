package org.thunderdog.challegram.data;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.component.dialogs.ChatView;
import org.thunderdog.challegram.component.dialogs.TopicView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Icons;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.util.text.Counter;
import org.thunderdog.challegram.util.text.Highlight;
import org.thunderdog.challegram.util.text.TextColorSet;
import org.thunderdog.challegram.util.text.TextColorSets;
import org.thunderdog.challegram.util.text.TextMedia;
import org.thunderdog.challegram.util.text.TextStyleProvider;
import org.thunderdog.challegram.util.text.Text;

import java.util.concurrent.TimeUnit;

import me.vkryl.core.ColorUtils;
import me.vkryl.core.collection.IntList;
import me.vkryl.core.StringUtils;
import tgx.td.Td;

public class TGTopic implements Counter.Callback, Comparable<TGTopic> {
  public static final int[] ICON_COLOR_IDS = {
    ColorId.topicIconBlue,
    ColorId.topicIconYellow,
    ColorId.topicIconViolet,
    ColorId.topicIconGreen,
    ColorId.topicIconPink,
    ColorId.topicIconRed
  };

  public static int defaultIconColor () {
    return iconColorAt(0);
  }

  public static int displayIconColor () {
    return Theme.getColor(ColorId.iconActive);
  }

  public static int iconColorAt (int index) {
    return ColorUtils.color(0, Theme.getColor(ICON_COLOR_IDS[index]));
  }

  private final Tdlib tdlib;
  private TdApi.ForumTopic topic;

  private final Counter counter = new Counter.Builder().callback(this).build();
  private final Counter mentionCounter = new Counter.Builder()
    .drawable(R.drawable.baseline_at_16, 16f, 0f, android.view.Gravity.CENTER)
    .callback(this)
    .build();

  private final Counter reactionCounter = new Counter.Builder()
    .drawable(R.drawable.baseline_favorite_14, 16f, 0f, android.view.Gravity.CENTER)
    .colorSet(new TextColorSet() {
      @Override
      public int defaultTextColor () {
        return Theme.getColor(ColorId.badgeFailedText);
      }

      @Override
      public int backgroundColor (boolean isPressed) {
        return Theme.getColor(ColorId.badgeFailed);
      }
    })
    .callback(this)
    .build();

  private @Nullable Text title, preview, iconText, prefix, hiddenBadge;
  private @Nullable IntList previewIcons;
  private @Nullable Highlight searchHighlight;
  private long iconTextEmojiId = -1;
  private String iconGlyph = "";
  private String time = "";
  private int timeWidth;
  private int width, listMode;
  private boolean layoutInvalidated;
  private @Nullable View attachedView;

  public TGTopic (Tdlib tdlib, TdApi.ForumTopic topic) {
    this.tdlib = tdlib;
    setTopic(topic);
  }

  public void setTopic (TdApi.ForumTopic topic) {
    if (this.topic == topic) {
      return;
    }
    this.topic = topic;
    TdApi.Message last = topic.lastMessage;
    int date = textDraft() != null ? topic.draftMessage.date : last != null ? last.date : 0;
    time = date != 0 ? Lang.timeOrDateShort(date, TimeUnit.SECONDS) : "";
    timeWidth = (int) U.measureText(time, ChatView.getTimePaint());
    boolean hasMentions = topic.unreadMentionCount > 0;
    boolean animated = needAnimateChanges(counter);
    counter.setCount(hasMentions && topic.unreadCount == 1 ? 0 : topic.unreadCount, isMuted(), animated);
    mentionCounter.setCount(hasMentions ? Tdlib.CHAT_MARKED_AS_UNREAD : 0, false, animated);
    reactionCounter.setCount(topic.unreadReactionCount > 0 ? Tdlib.CHAT_MARKED_AS_UNREAD : 0, false, animated);
    buildIcon();
    invalidateLayout();
  }

  private void invalidateLayout () {
    if (attachedView instanceof TopicView && width > 0) {
      buildLayout(width);
      ((TopicView) attachedView).onTopicChanged();
    } else {
      layoutInvalidated = true;
    }
  }

  private void buildIcon () {
    long emojiId = customEmojiId();
    String glyph = emojiId != 0 ? "" : iconGlyph();
    if (iconText != null && iconTextEmojiId == emojiId && iconGlyph.equals(glyph)) {
      return;
    }
    iconTextEmojiId = emojiId;
    iconGlyph = glyph;
    iconText = newIconText(tdlib, emojiId, glyph, 22, 24, this::onInvalidateIcon);
    if (attachedView instanceof TopicView) {
      ((TopicView) attachedView).requestIcon();
    }
  }

  public static Text newIconText (Tdlib tdlib, long emojiId, String glyph, float emojiSize, float glyphSize, Text.TextMediaListener listener) {
    if (emojiId != 0) {
      TdApi.FormattedText emoji = new TdApi.FormattedText("\uD83D\uDE00", new TdApi.TextEntity[] {
        new TdApi.TextEntity(0, 2, new TdApi.TextEntityTypeCustomEmoji(emojiId))
      });
      return new Text.Builder(tdlib, emoji, null, Screen.dp(64f), Paints.robotoStyleProvider(emojiSize), TextColorSets.Regular.NORMAL, listener)
        .singleLine()
        .noClickable()
        .build();
    }
    return new Text.Builder(glyph, Screen.dp(64f), Paints.robotoStyleProvider(glyphSize), TextColorSets.Regular.LIGHT)
      .singleLine()
      .allBold()
      .noClickable()
      .build();
  }

  private void onInvalidateIcon (Text text, @Nullable TextMedia specificMedia) {
    if (iconText == text && attachedView instanceof TopicView) {
      ((TopicView) attachedView).invalidateIcon(text, specificMedia);
    }
  }

  private String iconGlyph () {
    return iconGlyph(topic.info);
  }

  public static String iconGlyph (TdApi.ForumTopicInfo info) {
    String name = info.name != null ? info.name.trim() : "";
    if (info.isGeneral || name.isEmpty()) {
      return "#";
    }
    return new String(Character.toChars(Character.toUpperCase(name.codePointAt(0))));
  }

  public long customEmojiId () {
    return topic.info.icon != null ? topic.info.icon.customEmojiId : 0;
  }

  public @Nullable Text iconText () {
    return iconText;
  }

  private @Nullable TdApi.FormattedText textDraft () {
    if (topic.draftMessage != null && topic.draftMessage.content instanceof TdApi.DraftMessageContentText content && !Td.isEmpty(content.text)) {
      return content.text;
    }
    return null;
  }

  public TdApi.ForumTopic topic () {
    return topic;
  }

  public long chatId () {
    return topic.info.chatId;
  }

  public int forumTopicId () {
    return topic.info.forumTopicId;
  }

  public String name () {
    return topic.info.name;
  }

  public boolean isPinned () {
    return topic.isPinned;
  }

  public boolean isClosed () {
    return topic.info.isClosed;
  }

  public boolean isHidden () {
    return topic.info.isHidden;
  }

  public boolean isHiddenGeneral () {
    return topic.info.isGeneral && topic.info.isHidden;
  }

  public @Nullable Text hiddenBadge () {
    return hiddenBadge;
  }

  private void buildHiddenBadge () {
    if (!isHiddenGeneral()) {
      hiddenBadge = null;
      return;
    }
    hiddenBadge = new Text.Builder(Lang.getString(R.string.GeneralTopicHiddenLabel), Screen.dp(120f), Paints.robotoStyleProvider(13), TextColorSets.Regular.LIGHT)
      .singleLine()
      .allBold()
      .noClickable()
      .build();
  }

  public boolean hasUnread () {
    return TopicActions.hasUnread(topic);
  }

  public boolean isMuted () {
    return tdlib.isForumTopicMuted(chatId(), topic);
  }

  public void attach (@NonNull View view) {
    this.attachedView = view;
  }

  public void detach (@NonNull View view) {
    if (attachedView == view) {
      attachedView = null;
    }
  }

  public void setSearchHighlight (@Nullable String query) {
    Highlight highlight = !StringUtils.isEmpty(query) && !StringUtils.isEmpty(name()) ? Highlight.valueOf(name(), query) : null;
    if (!Highlight.equals(searchHighlight, highlight)) {
      searchHighlight = highlight;
      invalidateLayout();
    }
  }

  public int listMode () {
    return listMode;
  }

  public boolean checkLayout (int width) {
    int listMode = Settings.instance().getChatListMode();
    if (this.width != width || this.listMode != listMode || layoutInvalidated) {
      this.width = width;
      this.listMode = listMode;
      buildLayout(width);
      return true;
    }
    return false;
  }

  private static final float HIDDEN_BADGE_TEXT_SIZE = 13f;
  private static final float HIDDEN_BADGE_HEIGHT = 20f;
  private static final float HIDDEN_BADGE_PADDING_H = 6f;
  private static final float HIDDEN_BADGE_MARGIN_LEFT = 8f;
  private static final float HIDDEN_BADGE_BACKGROUND_ALPHA = 0.12f;

  public int hiddenBadgeWidth () {
    return hiddenBadge != null ? hiddenBadge.getWidth() + Screen.dp(HIDDEN_BADGE_PADDING_H) * 2 : 0;
  }

  public int hiddenBadgeHeight () {
    return Screen.dp(HIDDEN_BADGE_HEIGHT);
  }

  public float hiddenBadgeBackgroundAlpha () {
    return HIDDEN_BADGE_BACKGROUND_ALPHA;
  }

  private void buildLayout (int width) {
    layoutInvalidated = false;
    buildHiddenBadge();
    boolean inlinePrefix = listMode == Settings.CHAT_MODE_2LINE;
    int left = ChatView.getLeftPadding(listMode);
    int right = ChatView.getRightPadding();
    int titleAvail = width - left - right - timeWidth - ChatView.getTimePaddingLeft();
    if (isClosed()) {
      titleAvail -= Drawables.get(R.drawable.baseline_lock_16).getMinimumWidth() + ChatView.getMutePadding();
    }
    if (isMuted()) {
      titleAvail -= Icons.getChatMuteDrawableWidth() + ChatView.getMutePadding();
    }
    if (isHiddenGeneral()) {
      titleAvail -= hiddenBadgeWidth() + Screen.dp(HIDDEN_BADGE_MARGIN_LEFT);
    }
    title = titleAvail > 0 && !StringUtils.isEmpty(name()) ?
      new Text.Builder(name(), titleAvail, TGChat.getTitleStyleProvider(listMode), TextColorSets.Regular.NORMAL)
        .singleLine()
        .allBold()
        .highlight(searchHighlight)
        .clipTextArea()
        .build() : null;

    TdApi.FormattedText draft = textDraft();
    int previewAvail = width - left - right - Math.round(
      counter.getScaledWidth(ChatView.getTimePaddingLeft()) + mentionCounter.getScaledWidth(ChatView.getTimePaddingLeft()) + reactionCounter.getScaledWidth(ChatView.getTimePaddingLeft())
    );
    previewIcons = null;
    if (draft != null) {
      prefix = previewAvail > 0 ? buildPrefix(Lang.getString(R.string.Draft), TextColorSets.Regular.NEGATIVE, previewAvail) : null;
      if (inlinePrefix && prefix != null) {
        previewAvail -= prefix.getWidth();
      }
      preview = previewAvail > 0 ?
        new Text.Builder(tdlib, withoutCustomEmoji(draft), null, previewAvail, TGChat.getTextStyleProvider(listMode), TextColorSets.Regular.LIGHT, null)
          .singleLine()
          .ignoreNewLines(true)
          .noClickable()
          .build() : null;
    } else {
      String sender = previewPrefix();
      prefix = StringUtils.isEmpty(sender) || previewAvail <= 0 ? null : buildPrefix(sender, TextColorSets.Regular.NORMAL, previewAvail);
      if (inlinePrefix && prefix != null) {
        previewAvail -= prefix.getWidth();
      }
      ContentPreview contentPreview = contentPreview();
      if (contentPreview != null) {
        previewIcons = TGChat.buildPreviewIcons(contentPreview, topic.lastMessage, null);
      }
      int iconsPadding = previewIcons != null && previewIcons.size() > 0 ? Screen.dp(2f) + Screen.dp(18f) * previewIcons.size() : 0;
      preview = buildPreview(contentPreview != null ? contentPreview.buildText(true) : "", previewAvail, TGChat.getTextStyleProvider(listMode), inlinePrefix || prefix != null ? 1 : 2, iconsPadding);
    }
  }

  private Text buildPrefix (String text, TextColorSet colorSet, int availWidth) {
    Text.Builder b = new Text.Builder(text, listMode == Settings.CHAT_MODE_2LINE ? Screen.dp(120f) : availWidth, TGChat.getTextStyleProvider(listMode), colorSet)
      .singleLine()
      .textFlags(Text.FLAG_ELLIPSIZE_NO_FILL)
      .noClickable();
    if (listMode == Settings.CHAT_MODE_2LINE) {
      b.suffix(": ");
    }
    return b.build();
  }

  private static TdApi.FormattedText withoutCustomEmoji (TdApi.FormattedText text) {
    if (text.entities == null || text.entities.length == 0) {
      return text;
    }
    boolean hasCustomEmoji = false;
    for (TdApi.TextEntity entity : text.entities) {
      if (entity.type instanceof TdApi.TextEntityTypeCustomEmoji) {
        hasCustomEmoji = true;
        break;
      }
    }
    if (!hasCustomEmoji) {
      return text;
    }
    java.util.List<TdApi.TextEntity> entities = new java.util.ArrayList<>(text.entities.length);
    for (TdApi.TextEntity entity : text.entities) {
      if (!(entity.type instanceof TdApi.TextEntityTypeCustomEmoji)) {
        entities.add(entity);
      }
    }
    return new TdApi.FormattedText(text.text, entities.toArray(new TdApi.TextEntity[0]));
  }

  public @Nullable Text prefix () {
    return prefix;
  }

  public @Nullable IntList previewIcons () {
    return previewIcons;
  }

  public @Nullable Text buildPreview (int maxWidth, float textSize) {
    ContentPreview contentPreview = contentPreview();
    String text = contentPreview != null ? contentPreview.buildText(false) : "";
    String sender = previewPrefix();
    return buildPreview(StringUtils.isEmpty(sender) || StringUtils.isEmpty(text) ? text : Lang.getString(R.string.format_notificationContentGroup, sender, text), maxWidth, Paints.robotoStyleProvider(textSize), 1, 0);
  }

  private @Nullable Text buildPreview (String text, int maxWidth, TextStyleProvider styleProvider, int maxLineCount, int firstLineMargin) {
    if (maxWidth <= 0 || StringUtils.isEmpty(text)) {
      return null;
    }
    return new Text.Builder(text, maxWidth, styleProvider, TextColorSets.Regular.LIGHT)
      .maxLineCount(maxLineCount)
      .textFlags(Text.FLAG_ELLIPSIZE_NEWLINE)
      .addFlags(Lang.rtl() ? Text.FLAG_ALIGN_RIGHT : 0)
      .ignoreContinuousNewLines()
      .ignoreNewLines(maxLineCount == 1)
      .lineMarginProvider((lineIndex, y, defaultMaxWidth, lineHeight) -> lineIndex == 0 ? firstLineMargin : 0)
      .noClickable()
      .build();
  }

  private String previewPrefix () {
    if (textDraft() != null) {
      return Lang.getString(R.string.Draft);
    }
    TdApi.Message last = topic.lastMessage;
    return last == null ? "" : last.isOutgoing ? Lang.getString(R.string.FromYou) :
      Td.getMessageAuthorId(last) == last.chatId && StringUtils.isEmpty(last.authorSignature) ?
        Lang.getString(R.string.FromAnonymous) : tdlib.senderName(last, false, true);
  }

  private @Nullable ContentPreview contentPreview () {
    TdApi.Message last = topic.lastMessage;
    return last != null ? ContentPreview.getChatListPreview(tdlib, last.chatId, last, false) : null;
  }

  public @Nullable Text title () {
    return title;
  }

  public @Nullable Text preview () {
    return preview;
  }

  public String time () {
    return time;
  }

  public int timeWidth () {
    return timeWidth;
  }

  public Counter counter () {
    return counter;
  }

  public Counter mentionCounter () {
    return mentionCounter;
  }

  public Counter reactionCounter () {
    return reactionCounter;
  }

  @Override
  public void onCounterAppearanceChanged (Counter counter, boolean sizeChanged) {
    if (attachedView != null) {
      attachedView.invalidate();
    }
  }

  @Override
  public boolean needAnimateChanges (Counter counter) {
    return attachedView != null && attachedView.isAttachedToWindow();
  }

  public static int compare (@NonNull TdApi.ForumTopic a, @NonNull TdApi.ForumTopic b) {
    if (a.isPinned != b.isPinned) {
      return a.isPinned ? -1 : 1;
    }
    return Long.compare(b.order, a.order);
  }

  @Override
  public int compareTo (TGTopic other) {
    return compare(topic, other.topic);
  }
}
