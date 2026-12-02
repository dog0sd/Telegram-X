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
 */
package org.thunderdog.challegram.data;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.component.chat.MessageView;
import org.thunderdog.challegram.component.chat.MessagesManager;
import org.thunderdog.challegram.config.Config;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.loader.ComplexReceiver;
import org.thunderdog.challegram.loader.DoubleImageReceiver;
import org.thunderdog.challegram.loader.ImageFile;
import org.thunderdog.challegram.loader.ImageReceiver;
import org.thunderdog.challegram.mediaview.MediaViewController;
import org.thunderdog.challegram.mediaview.data.MediaItem;
import org.thunderdog.challegram.mediaview.data.MediaStack;
import org.thunderdog.challegram.navigation.TooltipOverlayView;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.ui.MapController;
import org.thunderdog.challegram.ui.MessagesController;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.util.text.FormulaRenderer;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSet;
import org.thunderdog.challegram.util.text.TextColorSetOverride;
import org.thunderdog.challegram.util.text.TextEntity;
import org.thunderdog.challegram.util.text.TextEntityCustom;
import org.thunderdog.challegram.util.text.TextStyleProvider;
import org.thunderdog.challegram.util.text.TextWrapper;
import org.thunderdog.challegram.widget.FileProgressComponent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.ViewUtils;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.StringUtils;
import tgx.td.Td;
import tgx.td.TdConstants;

public class TGMessageRichMessage extends TGMessage {
  private static final float SEGMENT_SPACING_DP = 8f;
  private static final float DIVIDER_WIDTH_FRACTION = .5f;
  private static final float DIVIDER_HEIGHT_DP = 1f;
  private static final float DIVIDER_PADDING_DP = 6f;
  private static final float DIVIDER_ALPHA = .3f;
  private static final float FORMULA_SCALE = 1.3f;
  private static final float FORMULA_PADDING_DP = 4f;
  private static final float[] HEADING_SCALES = {1.6f, 1.4f, 1.25f, 1.12f, 1f, .9f};
  private static final float DEFAULT_MAP_ASPECT_RATIO = .6f;
  private static final long MAP_KEY_BASE = Long.MIN_VALUE / 2;
  private static final long FILE_KEY_BASE = Long.MIN_VALUE / 4;
  private static final float SHOW_MORE_MAX_HEIGHT_DP = 500f;
  private static final float LEADING_BLOCK_TOP_INSET_DP = 5f;
  private static final float SHOW_MORE_FADE_HEIGHT_DP = 40f;

  private final List<Segment> segments = new ArrayList<>();
  private final List<MediaEntry> mediaEntries = new ArrayList<>();
  private final Map<String, Integer> anchorSegmentIndexes = new HashMap<>();
  private Map<String, TdApi.RichText> references = Collections.emptyMap();
  private TdApi.Message markupMessage;
  private TdApi.RichMessage currentRichMessage;
  private TdApi.RichMessage translatedRichMessage;
  private int fileKeyCounter;
  private int mediaKeyCounter;
  private int contentWidth;
  private int contentHeight;
  private boolean fullMessageRequested;
  private boolean isPartial;
  private int visibleSegmentCount;
  private boolean showMoreCollapsed;
  private int showMoreButtonY;
  private boolean showMorePressed;

  private int selectionAnchor = -1;
  private int selectionFocus = -1;
  private boolean selecting;
  private boolean selectionChipPressed;
  private final RectF selectionChipRect = new RectF();
  private final RectF selectionEndRect = new RectF();
  private final Paint selectionChipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint selectionChipBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

  public TGMessageRichMessage (MessagesManager context, TdApi.Message msg, TdApi.MessageRichMessage content) {
    super(context, msg);
    setRichMessage(content.message);
    requestFullMessageIfNeeded(content);
  }

  private void setRichMessage (TdApi.RichMessage richMessage) {
    destroySegments();
    clearSelection();
    fileKeyCounter = 0;
    mediaKeyCounter = 0;
    anchorSegmentIndexes.clear();
    this.currentRichMessage = richMessage;
    final TdApi.RichMessage displayed = translatedRichMessage != null ? translatedRichMessage : richMessage;
    this.isPartial = !displayed.isFull;
    this.references = RichMessages.references(displayed);
    final List<RichMessageItem> items = RichMessages.items(displayed);
    for (RichMessageItem item : items) {
      segments.add(createSegment(item));
    }
    for (int i = 0; i < items.size() && i < segments.size(); i++) {
      String[] anchorNames = items.get(i).getAnchorNames();
      if (anchorNames != null) {
        for (String anchorName : anchorNames) {
          anchorSegmentIndexes.put(anchorName, i);
        }
      }
    }
    if (isPartial) {
      segments.add(new ShowMoreSegment());
    }
    markupMessage = createMarkupMessage(richMessage);
  }

  private void destroySegments () {
    for (Segment segment : segments) {
      segment.destroy();
    }
    segments.clear();
    mediaEntries.clear();
  }

  @Nullable
  private TdApi.Message createMarkupMessage (TdApi.RichMessage richMessage) {
    return msg.replyMarkup != null ? msg : null;
  }

  private void requestFullMessageIfNeeded (TdApi.MessageRichMessage content) {
    if (content.message.isFull || fullMessageRequested) {
      return;
    }
    fullMessageRequested = true;
    tdlib.send(new TdApi.GetFullRichMessage(msg.chatId, msg.id), (richMessage, error) -> {
      if (error != null) {
        fullMessageRequested = false;
        UI.showError(error);
        return;
      }
      executeOnUiThreadOptional(() -> {
        if (msg.content == content) {
          content.message = richMessage;
          updateMessageContent(msg, content, true);
          rebuildAndUpdateContent();
        }
      });
    });
  }

  @Override
  public TdApi.Message findReplyMarkupMessage () {
    return markupMessage != null ? markupMessage : super.findReplyMarkupMessage();
  }

  @Override
  protected boolean updateMessageContent (TdApi.Message message, TdApi.MessageContent newContent, boolean isBottomMessage) {
    msg.content = newContent;
    if (newContent.getConstructor() != TdApi.MessageRichMessage.CONSTRUCTOR) {
      return false;
    }
    final TdApi.RichMessage richMessage = ((TdApi.MessageRichMessage) newContent).message;
    setRichMessage(richMessage);
    if (translatedRichMessage != null && richMessage.isFull && !translatedRichMessage.isFull) {
      checkTranslatableText(this::refreshTranslation);
    }
    rebuildContent();
    invalidateContentReceiver();
    invalidateTextMediaReceiver();
    invalidate();
    return true;
  }

  @Override
  protected boolean onMessageContentChanged (TdApi.Message message, TdApi.MessageContent oldContent, TdApi.MessageContent newContent, boolean isBottomMessage) {
    if (oldContent.getConstructor() != TdApi.MessageRichMessage.CONSTRUCTOR || newContent.getConstructor() != TdApi.MessageRichMessage.CONSTRUCTOR) {
      return false;
    }
    if (Td.equalsTo(((TdApi.MessageRichMessage) oldContent).message, ((TdApi.MessageRichMessage) newContent).message)) {
      return false;
    }
    updateMessageContent(message, newContent, isBottomMessage);
    return true;
  }

  @Nullable
  @Override
  public TdApi.FormattedText getTextToTranslateImpl () {
    return currentRichMessage != null ? RichMessages.fullText(currentRichMessage) : null;
  }

  @Override
  public TdApi.Function<TdApi.RichMessage> createRichTranslationRequest (String language) {
    return new TdApi.TranslateMessageRichMessage(msg.chatId, msg.id, language, TdConstants.TEXT_FORMAT_NEUTRAL);
  }

  @Override
  protected void setRichTranslationResult (@Nullable TdApi.RichMessage richMessage) {
    if (!Td.equalsTo(translatedRichMessage, richMessage)) {
      translatedRichMessage = richMessage;
      if (currentRichMessage != null) {
        setRichMessage(currentRichMessage);
        rebuildAndUpdateContent();
      }
    }
  }

  @Override
  protected boolean onButtonClick (View view, TdApi.InlineButton button, @NonNull TdlibUi.UrlOpenParameters openParameters) {
    if (button.type == null) {
      return false;
    }
    switch (button.type.getConstructor()) {
      case TdApi.InlineKeyboardButtonTypeUrl.CONSTRUCTOR:
        tdlib.ui().openUrl(controller(), ((TdApi.InlineKeyboardButtonTypeUrl) button.type).url, openParameters);
        return true;
      case TdApi.InlineKeyboardButtonTypeCopyText.CONSTRUCTOR:
        UI.copyText(((TdApi.InlineKeyboardButtonTypeCopyText) button.type).text, R.string.CopiedText);
        return true;
      case TdApi.InlineKeyboardButtonTypeUser.CONSTRUCTOR:
        tdlib.ui().openPrivateProfile(controller(), ((TdApi.InlineKeyboardButtonTypeUser) button.type).userId, openParameters);
        return true;
      case TdApi.InlineKeyboardButtonTypeCallback.CONSTRUCTOR: {
        sendCallbackQuery(new TdApi.CallbackQueryPayloadData(((TdApi.InlineKeyboardButtonTypeCallback) button.type).data), openParameters);
        return true;
      }
      case TdApi.InlineKeyboardButtonTypeCallbackWithPassword.CONSTRUCTOR: {
        requestCallbackPassword((TdApi.InlineKeyboardButtonTypeCallbackWithPassword) button.type, openParameters);
        return true;
      }
      case TdApi.InlineKeyboardButtonTypeWebApp.CONSTRUCTOR: {
        openWebApp(((TdApi.InlineKeyboardButtonTypeWebApp) button.type).url, openParameters);
        return true;
      }
      case TdApi.InlineKeyboardButtonTypeLoginUrl.CONSTRUCTOR: {
        TdApi.InlineKeyboardButtonTypeLoginUrl loginUrl = (TdApi.InlineKeyboardButtonTypeLoginUrl) button.type;
        tdlib.send(new TdApi.GetLoginUrlInfo(msg.chatId, msg.id, loginUrl.id), (info, error) -> runOnUiThreadOptional(() -> {
          if (error != null) {
            UI.showError(error);
            return;
          }
          switch (info.getConstructor()) {
            case TdApi.LoginUrlInfoOpen.CONSTRUCTOR: {
              TdApi.LoginUrlInfoOpen open = (TdApi.LoginUrlInfoOpen) info;
              tdlib.ui().openUrl(controller(), open.url, openParameters.disableInstantView().requireOpenPrompt(!open.skipConfirmation));
              break;
            }
            case TdApi.LoginUrlInfoRequestConfirmation.CONSTRUCTOR: {
              ViewController<?> c = controller();
              if (c == null) return;
              TdApi.LoginUrlInfoRequestConfirmation confirm = (TdApi.LoginUrlInfoRequestConfirmation) info;
              c.showOptions(Lang.getString(R.string.OpenLinkConfirm, confirm.url), new int[]{R.id.btn_open}, new String[]{Lang.getString(R.string.Open)}, null, new int[]{R.drawable.baseline_open_in_browser_24}, (itemView, id) -> {
                tdlib.ui().openUrl(controller(), confirm.url, openParameters.disableInstantView().requireOpenPrompt(false));
                return true;
              });
              break;
            }
          }
        }));
        return true;
      }
      case TdApi.InlineKeyboardButtonTypeSwitchInline.CONSTRUCTOR: {
        TdApi.InlineKeyboardButtonTypeSwitchInline switchInline = (TdApi.InlineKeyboardButtonTypeSwitchInline) button.type;
        messagesController().switchInline(Td.getSenderUserId(msg), switchInline);
        return true;
      }
      case TdApi.InlineKeyboardButtonTypeDisabled.CONSTRUCTOR:
        return true;
      default:
        return false;
    }
  }

  private void sendCallbackQuery (TdApi.CallbackQueryPayload payload, @NonNull TdlibUi.UrlOpenParameters openParameters) {
    tdlib.send(new TdApi.GetCallbackQueryAnswer(msg.chatId, msg.id, payload), (answer, error) -> runOnUiThreadOptional(() -> {
      if (error != null) {
        UI.showError(error);
        return;
      }
      if (!StringUtils.isEmpty(answer.url)) {
        tdlib.ui().openUrl(controller(), answer.url, openParameters);
      }
      if (!StringUtils.isEmpty(answer.text)) {
        if (answer.showAlert) {
          ViewController<?> c = controller();
          if (c != null) {
            c.openOkAlert(tdlib.messageUsername(msg), answer.text);
          }
        } else {
          UI.showToast(answer.text, Toast.LENGTH_SHORT);
        }
      }
    }));
  }

  private void requestCallbackPassword (TdApi.InlineKeyboardButtonTypeCallbackWithPassword callback, @NonNull TdlibUi.UrlOpenParameters openParameters) {
    boolean isBotTransfer = Td.isBotOwnershipTransfer(callback) && tdlib.isBotFatherChat(msg.chatId);
    CharSequence alertText = Lang.getMarkdownString(messagesController(),
      isBotTransfer ? R.string.TransferOwnershipAlertBot : R.string.TransferOwnershipAlertUnknown);
    tdlib.ui().requestTransferOwnership(messagesController(), alertText, new TdlibUi.OwnershipTransferListener() {
      @Override
      public void onOwnershipTransferAbilityChecked (TdApi.Object result) { }

      @Override
      public void onOwnershipTransferConfirmed (String password) {
        sendCallbackQuery(new TdApi.CallbackQueryPayloadDataWithPassword(password, callback.data), openParameters);
      }
    });
  }

  private void openWebApp (String url, @NonNull TdlibUi.UrlOpenParameters openParameters) {
    long botUserId = msg.viaBotUserId != 0 ? msg.viaBotUserId : Td.getSenderUserId(msg);
    if (botUserId == 0) {
      tdlib.ui().openUrl(controller(), url, openParameters);
      return;
    }
    tdlib.send(new TdApi.OpenWebApp(msg.chatId, botUserId, url, msg.topicId, null,
      new TdApi.WebAppOpenParameters(null, TdlibUi.WEB_APP_APPLICATION_NAME, null)), (webAppInfo, error) -> runOnUiThreadOptional(() -> {
        if (error != null) {
          UI.showError(error);
        } else if (webAppInfo != null && webAppInfo.url != null && !StringUtils.isEmpty(webAppInfo.url.url)) {
          tdlib.ui().openUrl(controller(), webAppInfo.url.url,
            new TdlibUi.UrlOpenParameters(openParameters).disableInstantView().requireOpenPrompt(false));
        }
      }));
  }

  @Override
  public boolean needComplexReceiver () {
    return true;
  }

  @Override
  protected int getBubbleContentPadding () {
    return xBubblePaddingSmall;
  }

  @Override
  protected boolean allowBubbleHorizontalExtend () {
    return false;
  }

  private int textInset () {
    return useBubbles() ? xBubblePadding : 0;
  }

  private int contentTopOffset () {
    if (segments.isEmpty()) {
      return 0;
    }
    final Segment first = segments.get(0);
    if (!(first instanceof TextSegment)) {
      return 0;
    }
    final int offset = getTextTopOffset();
    final boolean body = ((TextSegment) first).style == RichMessageItem.Style.BODY;
    return offset == 0 && !body ? Screen.dp(LEADING_BLOCK_TOP_INSET_DP) : offset;
  }

  @Override
  protected void buildContent (int maxWidth) {
    boolean hasBlocks = false;
    for (Segment segment : segments) {
      hasBlocks |= !(segment instanceof TextSegment);
    }
    final int layoutWidth = hasBlocks ? Math.min(maxWidth, getSmallestMaxContentWidth()) : maxWidth;
    final int spacing = Screen.dp(SEGMENT_SPACING_DP);
    int y = contentTopOffset();
    int width = 0;
    for (int i = 0; i < segments.size(); i++) {
      Segment segment = segments.get(i);
      segment.build(layoutWidth, textInset());
      segment.top = y + (i > 0 ? spacing : 0);
      y = segment.top + segment.height;
      width = Math.max(width, segment.width);
    }
    contentWidth = width;
    contentHeight = y;
    visibleSegmentCount = segments.size();
    showMoreCollapsed = false;
    int globalTextStart = 0;
    for (int i = 0; i < visibleSegmentCount; i++) {
      Segment segment = segments.get(i);
      if (segment instanceof TextSegment) {
        TextSegment textSegment = (TextSegment) segment;
        textSegment.globalTextStart = globalTextStart;
        globalTextStart += textSegment.selectableLength() + 1;
      }
    }
    if (isPartial && segments.size() > 1) {
      Segment showMore = segments.get(segments.size() - 1);
      int buttonHeight = showMore.height;
      int maxHeight = Screen.dp(SHOW_MORE_MAX_HEIGHT_DP);
      int visibleHeight = 0;
      int lastVisible = -1;
      for (int i = 0; i < segments.size() - 1; i++) {
        Segment segment = segments.get(i);
        int segmentBottom = segment.top + segment.height;
        if (segmentBottom <= maxHeight - buttonHeight - spacing) {
          lastVisible = i;
          visibleHeight = segmentBottom;
        } else {
          break;
        }
      }
      if (lastVisible >= 0 && lastVisible < segments.size() - 2) {
        visibleSegmentCount = lastVisible + 2;
        showMoreCollapsed = true;
        showMore.top = visibleHeight + spacing;
        contentHeight = showMore.top + buttonHeight;
      }
    }
  }

  private Segment visibleSegment (int index) {
    return showMoreCollapsed && index == visibleSegmentCount - 1 ? segments.get(segments.size() - 1) : segments.get(index);
  }

  @Override
  protected int getContentWidth () {
    return contentWidth;
  }

  @Override
  protected int getContentHeight () {
    return contentHeight;
  }

  @Override
  protected int getBottomLineContentWidth () {
    Segment last = segments.isEmpty() ? null : segments.get(segments.size() - 1);
    if (last instanceof TextSegment) {
      TextWrapper wrapper = ((TextSegment) last).wrapper;
      if (Lang.rtl() == wrapper.getLastLineIsRtl()) {
        return wrapper.getLastLineWidth() + (xBubblePaddingSmall + xBubblePadding) * 2;
      }
    }
    return BOTTOM_LINE_EXPAND_HEIGHT;
  }

  @Override
  protected void drawContent (MessageView view, Canvas c, int startX, int startY, int maxWidth, ComplexReceiver receiver) {
    final float alpha = getTranslationLoadingAlphaValue();
    final ComplexReceiver textMediaReceiver = view.getTextMediaReceiver();
    final boolean clipped = useBubbles() && !useForward();
    for (int i = 0; i < visibleSegmentCount; i++) {
      Segment segment = visibleSegment(i);
      DrawContext drawContext = new DrawContext(view, c, startX, startY + segment.top, receiver, textMediaReceiver, alpha, i == visibleSegmentCount - 1 && visibleSegmentCount == segments.size(), clipped);
      segment.drawSelection(drawContext);
      segment.draw(drawContext);
    }
    drawSelectionChip(c, maxWidth);
  }

  private void drawSelectionChip (Canvas c, int viewWidth) {
    if (selectionAnchor == -1 || selecting || selectionEndRect.isEmpty()) {
      return;
    }
    final String label = Lang.getString(R.string.Copy);
    TextPaint textPaint = Paints.getMediumTextPaint(14f, Color.WHITE, false);
    float textWidth = textPaint.measureText(label);
    int paddingHorizontal = Screen.dp(14f);
    int chipWidth = Math.round(textWidth + paddingHorizontal * 2);
    int chipHeight = Screen.dp(32f);
    int centerX = Math.round(selectionEndRect.centerX());
    centerX = Math.max(chipWidth / 2 + Screen.dp(4f), Math.min(centerX, viewWidth - chipWidth / 2 - Screen.dp(4f)));
    int left = centerX - chipWidth / 2;
    int bottom = Math.round(selectionEndRect.top) - Screen.dp(6f);
    if (bottom - chipHeight < 0) {
      bottom = Math.round(selectionEndRect.bottom) + Screen.dp(6f) + chipHeight;
    }
    selectionChipRect.set(left, bottom - chipHeight, left + chipWidth, bottom);
    selectionChipBackgroundPaint.setColor(ColorUtils.alphaColor(getTranslationLoadingAlphaValue(), Theme.getColor(ColorId.textLink)));
    c.drawRoundRect(selectionChipRect, chipHeight / 2f, chipHeight / 2f, selectionChipBackgroundPaint);
    selectionChipPaint.set(textPaint);
    selectionChipPaint.setColor(Color.WHITE);
    c.drawText(label, selectionChipRect.centerX() - textWidth / 2f, selectionChipRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, selectionChipPaint);
  }

  @Override
  public void requestMediaContent (ComplexReceiver receiver, boolean invalidate, int invalidateArg) {
    Set<Object> tags = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Segment segment : segments) {
      segment.requestMedia(receiver, invalidate, tags);
    }
    receiver.clearReceivers((receiverType, candidate, key) -> tags.contains(candidate.getTag()));
  }

  @Override
  public void requestTextMedia (ComplexReceiver textMediaReceiver) {
    long key = 0;
    for (Segment segment : segments) {
      key = segment.requestTextMedia(textMediaReceiver, key);
    }
    textMediaReceiver.clearReceiversWithHigherKey(key);
  }

  @Override
  public void autoDownloadContent (TdApi.ChatType type) {
    for (Segment segment : segments) {
      segment.autoDownload(type);
    }
  }

  @Override
  protected void onMessageAttachedToView (@NonNull MessageView view, boolean attached) {
    for (Segment segment : segments) {
      segment.notifyViewAttached();
    }
  }

  @Override
  protected void onMessageContainerDestroyed () {
    clearSelection();
    destroySegments();
  }

  @Override
  public boolean onTouchEvent (MessageView view, MotionEvent e) {
    if (selectionAnchor != -1) {
      switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN:
          if (!selectionChipRect.isEmpty() && selectionChipRect.contains(e.getX(), e.getY())) {
            selectionChipPressed = true;
            return true;
          }
          clearSelection();
          break;
        case MotionEvent.ACTION_MOVE:
          if (selecting) {
            int[] localOffset = new int[1];
            int segmentIndex = segmentAtPoint(e.getX(), e.getY(), localOffset);
            if (segmentIndex != -1) {
              selectionFocus = globalTextStart(segmentIndex) + localOffset[0];
              invalidate();
            }
            return true;
          }
          break;
        case MotionEvent.ACTION_UP:
          if (selectionChipPressed) {
            selectionChipPressed = false;
            copySelection();
            clearSelection();
            return true;
          }
          selecting = false;
          return true;
        case MotionEvent.ACTION_CANCEL:
          selecting = false;
          selectionChipPressed = false;
          return true;
      }
    }
    if (super.onTouchEvent(view, e)) {
      return true;
    }
    for (int i = 0; i < visibleSegmentCount; i++) {
      if (visibleSegment(i).onTouchEvent(view, e)) {
        return true;
      }
    }
    return false;
  }

  private int selectionStart () {
    return Math.min(selectionAnchor, selectionFocus);
  }

  private int selectionEnd () {
    return Math.max(selectionAnchor, selectionFocus);
  }

  private void clearSelection () {
    if (selectionAnchor == -1) {
      return;
    }
    selectionAnchor = -1;
    selectionFocus = -1;
    selecting = false;
    selectionChipPressed = false;
    selectionChipRect.setEmpty();
    selectionEndRect.setEmpty();
    invalidate();
  }

  private int globalTextStart (int segmentIndex) {
    int start = 0;
    for (int i = 0; i < segmentIndex && i < visibleSegmentCount; i++) {
      Segment segment = segments.get(i);
      if (segment instanceof TextSegment) {
        start += ((TextSegment) segment).selectableLength() + 1;
      }
    }
    return start;
  }

  private int segmentAtPoint (float x, float y, int[] localOffset) {
    for (int i = 0; i < visibleSegmentCount; i++) {
      Segment segment = segments.get(i);
      if (!(segment instanceof TextSegment)) {
        continue;
      }
      TextSegment textSegment = (TextSegment) segment;
      int partIndex = textSegment.wrapper.findSelectionPart(x, y);
      if (partIndex != -1) {
        int local = textSegment.wrapper.getSelectionOffset(partIndex, x);
        if (local >= 0) {
          localOffset[0] = Math.min(local, textSegment.selectableLength());
          return i;
        }
      }
    }
    return -1;
  }

  private boolean startSelectionAt (View view, float x, float y) {
    int[] localOffset = new int[1];
    int segmentIndex = segmentAtPoint(x, y, localOffset);
    if (segmentIndex == -1) {
      return false;
    }
    selectionAnchor = selectionFocus = globalTextStart(segmentIndex) + localOffset[0];
    selecting = true;
    selectionEndRect.setEmpty();
    if (view.getParent() != null) {
      view.getParent().requestDisallowInterceptTouchEvent(true);
    }
    invalidate();
    return true;
  }

  private void copySelection () {
    CharSequence text = selectedText();
    if (!StringUtils.isEmpty(text)) {
      UI.copyText(text, R.string.CopiedText);
    }
  }

  private CharSequence selectedText () {
    final int selStart = selectionStart();
    final int selEnd = selectionEnd();
    if (selStart >= selEnd) {
      return null;
    }
    SpannableStringBuilder builder = new SpannableStringBuilder();
    for (int i = 0; i < visibleSegmentCount; i++) {
      Segment segment = segments.get(i);
      if (!(segment instanceof TextSegment)) {
        continue;
      }
      TextSegment textSegment = (TextSegment) segment;
      final int globalStart = textSegment.globalTextStart;
      final int globalEnd = globalStart + textSegment.selectableLength();
      final int from = Math.max(selStart, globalStart);
      final int to = Math.min(selEnd, globalEnd);
      if (to <= from) {
        continue;
      }
      if (builder.length() > 0) {
        builder.append('\n');
      }
      final int localFrom = from - globalStart;
      final int localTo = to - globalStart;
      if (textSegment.sourceText != null) {
        builder.append(TD.toCopyText(subText(textSegment.sourceText, localFrom, localTo)));
      } else {
        String plain = textSegment.wrapper.getText();
        builder.append(plain, Math.min(localFrom, plain.length()), Math.min(localTo, plain.length()));
      }
    }
    return builder;
  }

  private static TdApi.FormattedText subText (TdApi.FormattedText text, int start, int end) {
    final int length = text.text.length();
    start = Math.max(0, Math.min(start, length));
    end = Math.max(start, Math.min(end, length));
    if (start == 0 && end == length) {
      return text;
    }
    List<TdApi.TextEntity> entities = new ArrayList<>();
    for (TdApi.TextEntity entity : text.entities) {
      int entityStart = Math.max(entity.offset, start);
      int entityEnd = Math.min(entity.offset + entity.length, end);
      if (entityEnd > entityStart) {
        entities.add(new TdApi.TextEntity(entityStart - start, entityEnd - entityStart, entity.type));
      }
    }
    return new TdApi.FormattedText(text.text.substring(start, end), entities.toArray(new TdApi.TextEntity[0]));
  }

  @Override
  protected boolean onAnchorClick (View view, String anchor) {
    if (StringUtils.isEmpty(anchor)) {
      scrollToSegment(-1, view);
      return true;
    }
    Integer segmentIndex = anchorSegmentIndexes.get(anchor);
    if (segmentIndex == null) {
      TdApi.MessageContent content = msg.content;
      if (content instanceof TdApi.MessageRichMessage && !((TdApi.MessageRichMessage) content).message.isFull) {
        requestFullMessageIfNeeded((TdApi.MessageRichMessage) content);
        return true;
      }
      return false;
    }
    scrollToSegment(segmentIndex, view);
    return true;
  }

  private void scrollToSegment (int segmentIndex, View view) {
    MessagesController controller = messagesController();
    if (controller == null || view == null) {
      return;
    }
    androidx.recyclerview.widget.RecyclerView recyclerView = controller.getMessagesView();
    if (recyclerView == null) {
      return;
    }
    if (segmentIndex < 0 || segmentIndex >= segments.size()) {
      segmentIndex = 0;
    }
    int yInView = getContentY() + segments.get(segmentIndex).top;
    int dy = view.getTop() + yInView - recyclerView.getPaddingTop() - Screen.dp(8f);
    if (dy != 0) {
      recyclerView.smoothScrollBy(0, dy);
    }
  }

  @Override
  protected boolean onReferenceClick (View view, String url, String referenceAnchorName, @NonNull TdlibUi.UrlOpenParameters openParameters) {
    TdApi.RichText referenceText = references.get(referenceAnchorName);
    ViewController<?> controller = controller();
    if (referenceText == null || controller == null) {
      if (!StringUtils.isEmpty(url) && controller != null) {
        tdlib.ui().openUrl(controller, url, openParameters);
        return true;
      }
      return false;
    }
    TextWrapper wrapper = TextWrapper.parseRichText(controller, clickCallback(), referenceText, Paints.robotoStyleProvider(13f), getTextColorSet(), openParameters, null);
    controller.context().tooltipManager().builder(view).controller(controller).color(newMessageColorProvider()).show(wrapper);
    return true;
  }

  @Override
  public boolean claimsHorizontalSwipe (float x, float y, float diffX) {
    for (int i = 0; i < visibleSegmentCount; i++) {
      if (visibleSegment(i).claimsHorizontalSwipe(x, y, diffX)) {
        return true;
      }
    }
    return super.claimsHorizontalSwipe(x, y, diffX);
  }

  @Override
  public boolean performLongPress (View view, float x, float y) {
    boolean result = super.performLongPress(view, x, y);
    for (int i = 0; i < visibleSegmentCount; i++) {
      if (visibleSegment(i).performLongPress(view)) {
        return true;
      }
    }
    if (!result) {
      result = startSelectionAt(view, x, y);
    }
    return result;
  }

  private boolean openMedia (MediaWrapper wrapper) {
    MediaStack stack = new MediaStack(context(), tdlib);
    List<MediaItem> items = new ArrayList<>(mediaEntries.size());
    int foundIndex = -1;
    for (MediaEntry entry : mediaEntries) {
      MediaItem item = entry.toMediaItem();
      if (item != null) {
        if (entry.wrapper == wrapper) {
          foundIndex = items.size();
        }
        items.add(item);
      }
    }
    if (foundIndex == -1) {
      return false;
    }
    stack.set(foundIndex, items);
    MediaViewController.openWithStack(controller(), stack, null, null, items.size() > 1);
    return true;
  }

  private static final class DrawContext {
    final MessageView view;
    final Canvas canvas;
    final int x;
    final int y;
    final ComplexReceiver mediaReceiver;
    final ComplexReceiver textMediaReceiver;
    final float alpha;
    final boolean isLast;
    final boolean clipped;

    DrawContext (MessageView view, Canvas canvas, int x, int y, ComplexReceiver mediaReceiver, ComplexReceiver textMediaReceiver, float alpha, boolean isLast, boolean clipped) {
      this.view = view;
      this.canvas = canvas;
      this.x = x;
      this.y = y;
      this.mediaReceiver = mediaReceiver;
      this.textMediaReceiver = textMediaReceiver;
      this.alpha = alpha;
      this.isLast = isLast;
      this.clipped = clipped;
    }
  }

  private final class MediaEntry {
    final MediaWrapper wrapper;
    final TdApi.PageBlock block;

    MediaEntry (MediaWrapper wrapper, TdApi.PageBlock block) {
      this.wrapper = wrapper;
      this.block = block;
    }

    @Nullable
    MediaItem toMediaItem () {
      TdApi.FormattedText caption = RichMessages.captionOf(block);
      MediaItem item;
      switch (block.getConstructor()) {
        case TdApi.PageBlockPhoto.CONSTRUCTOR:
          item = MediaItem.valueOf(context(), tdlib, ((TdApi.PageBlockPhoto) block).photo, caption);
          break;
        case TdApi.PageBlockVideo.CONSTRUCTOR:
          item = MediaItem.valueOf(context(), tdlib, ((TdApi.PageBlockVideo) block).video, null, null, caption);
          break;
        case TdApi.PageBlockAnimation.CONSTRUCTOR:
          item = MediaItem.valueOf(context(), tdlib, ((TdApi.PageBlockAnimation) block).animation, caption);
          break;
        default:
          return null;
      }
      item.setSourceMessage(msg);
      item.setSourceSender(msg.senderId);
      item.setSourceDate(msg.date);
      return item;
    }
  }

  private MediaEntry createMediaEntry (TdApi.PageBlock block) {
    MediaWrapper wrapper;
    boolean hasSpoiler = false;
    switch (block.getConstructor()) {
      case TdApi.PageBlockPhoto.CONSTRUCTOR: {
        TdApi.PageBlockPhoto photo = (TdApi.PageBlockPhoto) block;
        wrapper = new MediaWrapper(context(), tdlib, photo.photo, 0, 0, null, false);
        hasSpoiler = photo.hasSpoiler;
        break;
      }
      case TdApi.PageBlockVideo.CONSTRUCTOR: {
        TdApi.PageBlockVideo video = (TdApi.PageBlockVideo) block;
        wrapper = new MediaWrapper(context(), tdlib, video.video, null, 0, 0, null, false);
        hasSpoiler = video.hasSpoiler;
        break;
      }
      case TdApi.PageBlockAnimation.CONSTRUCTOR: {
        TdApi.PageBlockAnimation animation = (TdApi.PageBlockAnimation) block;
        wrapper = new MediaWrapper(context(), tdlib, animation.animation, 0, 0, null, false, true, !animation.needAutoplay, null);
        hasSpoiler = animation.hasSpoiler;
        break;
      }
      default:
        throw new IllegalArgumentException(block.toString());
    }
    wrapper.setRevealOnTap(hasSpoiler);
    wrapper.setViewProvider(currentViews);
    wrapper.setOnClickListener((view, clicked) -> openMedia(clicked));
    MediaEntry entry = new MediaEntry(wrapper, block);
    mediaEntries.add(entry);
    return entry;
  }

  private Segment createSegment (RichMessageItem item) {
    if (item instanceof RichMessageItem.Text) {
      return new TextSegment((RichMessageItem.Text) item);
    } else if (item instanceof RichMessageItem.Rich) {
      return new TextSegment((RichMessageItem.Rich) item);
    } else if (item instanceof RichMessageItem.Quote) {
      return new QuoteSegment((RichMessageItem.Quote) item);
    } else if (item instanceof RichMessageItem.ExpandableQuote) {
      return new ExpandableQuoteSegment((RichMessageItem.ExpandableQuote) item);
    } else if (item instanceof RichMessageItem.Details) {
      return new DetailsSegment((RichMessageItem.Details) item);
    } else if (item instanceof RichMessageItem.Media) {
      return new MediaSegment(((RichMessageItem.Media) item).blocks);
    } else if (item instanceof RichMessageItem.File) {
      return new FileSegment(((RichMessageItem.File) item).block, fileKeyCounter++);
    } else if (item instanceof RichMessageItem.Code) {
      return new CodeSegment((RichMessageItem.Code) item);
    } else if (item instanceof RichMessageItem.Divider) {
      return new DividerSegment();
    } else if (item instanceof RichMessageItem.Formula) {
      return createFormulaSegment(((RichMessageItem.Formula) item).expression);
    } else if (item instanceof RichMessageItem.Slideshow) {
      return new SlideshowSegment(((RichMessageItem.Slideshow) item).blocks);
    } else if (item instanceof RichMessageItem.Table) {
      return new TableSegment(((RichMessageItem.Table) item).table);
    } else if (item instanceof RichMessageItem.Map) {
      return new MapSegment(((RichMessageItem.Map) item).map, mediaKeyCounter++);
    } else if (item instanceof RichMessageItem.ButtonRow) {
      return new ButtonRowSegment(((RichMessageItem.ButtonRow) item).buttons);
    }
    throw new IllegalArgumentException(item.getClass().getName());
  }

  private Segment createFormulaSegment (String expression) {
    float textSize = getTextStyleProvider().getTextSizeInPixels() * FORMULA_SCALE;
    Drawable drawable = FormulaRenderer.render(expression, textSize, getTextColor());
    if (drawable != null) {
      return new FormulaSegment(drawable);
    }
    TdApi.FormattedText fallback = new TdApi.FormattedText(expression, new TdApi.TextEntity[] {
      new TdApi.TextEntity(0, expression.length(), new TdApi.TextEntityTypeCode())
    });
    return new TextSegment(new RichMessageItem.Text(fallback, RichMessageItem.Style.BODY));
  }

  private abstract class Segment {
    int top;
    int width;
    int height;

    abstract void build (int layoutWidth, int textInset);

    void drawSelection (DrawContext drawContext) { }

    abstract void draw (DrawContext drawContext);

    void requestMedia (ComplexReceiver receiver, boolean invalidate, Set<Object> tags) { }

    long requestTextMedia (ComplexReceiver receiver, long startKey) {
      return startKey;
    }

    void autoDownload (TdApi.ChatType type) { }

    void notifyViewAttached () { }

    boolean onTouchEvent (View view, MotionEvent e) {
      return false;
    }

    boolean performLongPress (View view) {
      return false;
    }

    boolean claimsHorizontalSwipe (float x, float y, float diffX) {
      return false;
    }

    void destroy () { }
  }

  private final class TextSegment extends Segment {
    final TextWrapper wrapper;
    final RichMessageItem.Style style;
    final int level;
    final TdApi.FormattedText sourceText;
    int globalTextStart;

    TextSegment (RichMessageItem.Text item) {
      style = item.style;
      level = item.level;
      sourceText = item.text;
      wrapper = new TextWrapper(item.text.text, styleProvider(), colorSet())
        .setEntities(TextEntity.valueOf(tdlib, item.text, openParameters()), (w, updatedText, specificTextMedia) -> invalidateTextMediaReceiver(updatedText, specificTextMedia))
        .setClickCallback(clickCallback());
      configure();
    }

    TextSegment (RichMessageItem.Rich item) {
      style = RichMessageItem.Style.BODY;
      level = 0;
      sourceText = null;
      wrapper = TextWrapper.parseRichText(controller(), clickCallback(), item.richText, styleProvider(), colorSet(), openParameters(), (w, updatedText, specificTextMedia) -> invalidateTextMediaReceiver(updatedText, specificTextMedia));
      configure();
    }

    int selectableLength () {
      String text = wrapper.getText();
      return text != null ? text.length() : 0;
    }

    private void configure () {
      if (style == RichMessageItem.Style.CREDIT) {
        wrapper.addTextFlags(Text.FLAG_ALIGN_RIGHT);
      } else if (useBubbles()) {
        wrapper.addTextFlags(Text.FLAG_ADJUST_TO_CURRENT_WIDTH);
      }
      if (Config.USE_NONSTRICT_TEXT_ALWAYS || !useBubbles()) {
        wrapper.addTextFlags(Text.FLAG_BOUNDS_NOT_STRICT);
      }
      wrapper.setViewProvider(currentViews);
    }

    private TextStyleProvider styleProvider () {
      switch (style) {
        case BODY:
          return getTextStyleProvider();
        case HEADING: {
          TextStyleProvider base = getTextStyleProvider();
          float scale = HEADING_SCALES[Math.max(RichMessages.MIN_HEADING_LEVEL, Math.min(RichMessages.MAX_HEADING_LEVEL, level)) - 1];
          return new TextStyleProvider(base.getTextPaintStorage()).setTextSize(base.getTextSizeInDp() * scale).setAllowSp(true);
        }
        default:
          return getSmallerTextStyleProvider();
      }
    }

    private TextColorSet colorSet () {
      switch (style) {
        case CAPTION:
          return getDecentColorSet();
        case CREDIT:
          return getHeaderAuthorColorSet();
        default:
          return getTextColorSet();
      }
    }

    @Override
    void build (int layoutWidth, int textInset) {
      wrapper.prepare(Math.max(1, layoutWidth - textInset * 2));
      width = style == RichMessageItem.Style.CREDIT ? layoutWidth : wrapper.getWidth() + textInset * 2;
      height = wrapper.getHeight();
    }

    @Override
    void drawSelection (DrawContext drawContext) {
      final int selStart = selectionStart();
      final int selEnd = selectionEnd();
      if (selStart >= selEnd) {
        return;
      }
      final int length = selectableLength();
      final int localStart = selStart - globalTextStart;
      final int localEnd = selEnd - globalTextStart;
      if (localEnd <= 0 || localStart >= length) {
        return;
      }
      final int inset = textInset();
      final int endXPadding = drawContext.isLast && !Config.MOVE_BUBBLE_TIME_RTL_TO_LEFT ? getBubbleTimePartWidth() : 0;
      final int startX = drawContext.x + inset;
      final int startXRtl = drawContext.x + contentWidth - inset;
      selectionChipBackgroundPaint.setColor(ColorUtils.alphaColor(drawContext.alpha * .35f, getSelectionColor(1f)));
      selectionEndRect.setEmpty();
      wrapper.drawSelection(drawContext.canvas, startX, startXRtl, endXPadding, drawContext.y, Math.max(0, localStart), Math.min(length, localEnd), selectionChipBackgroundPaint, selectionEndRect);
    }

    @Override
    void draw (DrawContext drawContext) {
      final int inset = textInset();
      final int endXPadding = drawContext.isLast && !Config.MOVE_BUBBLE_TIME_RTL_TO_LEFT ? getBubbleTimePartWidth() : 0;
      final int startX = drawContext.x + inset;
      final int startXRtl = drawContext.x + contentWidth - inset;
      wrapper.draw(drawContext.canvas, startX, startXRtl, endXPadding, drawContext.y, null, drawContext.alpha, drawContext.textMediaReceiver);
    }

    @Override
    long requestTextMedia (ComplexReceiver receiver, long startKey) {
      if (!wrapper.hasMedia()) {
        return startKey;
      }
      wrapper.requestMedia(receiver, startKey, wrapper.getMaxMediaCount());
      return startKey + wrapper.getMaxMediaCount();
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      return wrapper.onTouchEvent(view, e);
    }

    @Override
    boolean performLongPress (View view) {
      return wrapper.performLongPress(view);
    }

    @Override
    void destroy () {
      wrapper.performDestroy();
    }
  }

  private final class MediaSegment extends Segment {
    final MosaicWrapper mosaic;

    MediaSegment (List<TdApi.PageBlock> blocks) {
      MosaicWrapper result = null;
      for (TdApi.PageBlock block : blocks) {
        MediaEntry entry = createMediaEntry(block);
        if (result == null) {
          result = new MosaicWrapper(entry.wrapper, TGMessageRichMessage.this);
        } else {
          result.addItem(entry.wrapper, true);
        }
      }
      mosaic = result;
      mosaic.setViewProvider(currentViews);
      mosaic.setNeedDefaultRounds(false, false);
    }

    @Override
    void build (int layoutWidth, int textInset) {
      int minWidth = Math.min(Screen.dp(MosaicWrapper.MIN_LAYOUT_WIDTH), layoutWidth);
      int maxHeight = getSmallestMaxContentHeight();
      int minHeight = Math.min(Screen.dp(MosaicWrapper.MIN_LAYOUT_HEIGHT), maxHeight);
      mosaic.build(layoutWidth, maxHeight, minWidth, minHeight, MosaicWrapper.MODE_FIT_AS_IS, false);
      width = mosaic.getWidth();
      height = mosaic.getHeight();
    }

    @Override
    void draw (DrawContext drawContext) {
      final int saveCount = drawContext.clipped ? ViewSupport.clipPath(drawContext.canvas, getBubbleClipPath()) : Integer.MIN_VALUE;
      mosaic.draw(drawContext.view, drawContext.canvas, drawContext.x, drawContext.y, drawContext.mediaReceiver, false);
      if (drawContext.clipped) {
        ViewSupport.restoreClipPath(drawContext.canvas, saveCount);
      }
    }

    @Override
    void requestMedia (ComplexReceiver receiver, boolean invalidate, Set<Object> tags) {
      mosaic.requestFilesKeepingOthers(receiver, invalidate);
      tags.add(mosaic);
    }

    @Override
    void autoDownload (TdApi.ChatType type) {
      mosaic.autoDownloadContent(type);
    }

    @Override
    void notifyViewAttached () {
      mosaic.notifyInvalidateTargetsChanged();
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      return mosaic.onTouchEvent(view, e);
    }

    @Override
    boolean performLongPress (View view) {
      return mosaic.performLongPress(view);
    }

    @Override
    void destroy () {
      mosaic.destroy();
    }
  }

  private final class SlideshowSegment extends Segment implements FactorAnimator.Target {
    private static final float DOTS_MARGIN_DP = 8f;
    private static final int MAX_VISIBLE_DOTS = 7;
    private static final float DOT_RADIUS_DP = 3.5f;
    private static final float DOT_SPACING_DP = 8f;
    private static final float DOTS_PADDING_HORIZONTAL_DP = 10f;
    private static final float DOTS_HEIGHT_DP = 20f;
    private static final float INACTIVE_DOT_ALPHA = .5f;
    private static final float PAGING_COMMIT_FRACTION = .15f;
    private static final float OVERSCROLL_LIMIT_FRACTION = .25f;
    private static final float OVERSCROLL_RESISTANCE = .55f;
    private static final long SETTLE_DURATION_MS = 240L;

    final List<MosaicWrapper> slides = new ArrayList<>();
    final FactorAnimator settleAnimator = new FactorAnimator(0, this, AnimatorUtils.DECELERATE_INTERPOLATOR, SETTLE_DURATION_MS);
    int current;
    float position;
    float dragBasePosition;
    float dragStartX;
    int drawX;
    int drawY;
    float touchX;
    float touchY;
    boolean pagingEnabled;
    boolean paging;

    SlideshowSegment (List<TdApi.PageBlock> blocks) {
      for (TdApi.PageBlock block : blocks) {
        MosaicWrapper mosaic = new MosaicWrapper(createMediaEntry(block).wrapper, TGMessageRichMessage.this);
        mosaic.setViewProvider(currentViews);
        mosaic.setNeedDefaultRounds(false, false);
        slides.add(mosaic);
      }
    }

    @Override
    void build (int layoutWidth, int textInset) {
      int minWidth = Math.min(Screen.dp(MosaicWrapper.MIN_LAYOUT_WIDTH), layoutWidth);
      int maxHeight = getSmallestMaxContentHeight();
      int minHeight = Math.min(Screen.dp(MosaicWrapper.MIN_LAYOUT_HEIGHT), maxHeight);
      width = 0;
      height = 0;
      for (MosaicWrapper slide : slides) {
        slide.build(layoutWidth, maxHeight, minWidth, minHeight, MosaicWrapper.MODE_FIT_AS_IS, false);
        width = Math.max(width, slide.getWidth());
        height = Math.max(height, slide.getHeight());
      }
    }

    private int lastIndex () {
      return slides.size() - 1;
    }

    private boolean contains (float x, float y) {
      return x >= drawX && x <= drawX + width && y >= drawY && y <= drawY + height;
    }

    @Override
    boolean claimsHorizontalSwipe (float x, float y, float diffX) {
      return contains(x, y);
    }

    private void startPaging (View view, MotionEvent e) {
      paging = true;
      settleAnimator.cancel();
      dragBasePosition = position;
      dragStartX = e.getX();
      MotionEvent cancel = MotionEvent.obtain(e);
      cancel.setAction(MotionEvent.ACTION_CANCEL);
      slides.get(current).onTouchEvent(view, cancel);
      cancel.recycle();
      if (view.getParent() != null) {
        view.getParent().requestDisallowInterceptTouchEvent(true);
      }
    }

    private void cancelPaging (View view) {
      paging = false;
      if (view.getParent() != null) {
        view.getParent().requestDisallowInterceptTouchEvent(false);
      }
    }

    private void dragTo (float x) {
      float target = dragBasePosition - (x - dragStartX) / Math.max(1, width);
      if (target < 0f) {
        setPosition(-applyOverscrollResistance(-target));
      } else if (target > lastIndex()) {
        setPosition(lastIndex() + applyOverscrollResistance(target - lastIndex()));
      } else {
        setPosition(target);
      }
    }

    private float applyOverscrollResistance (float overscroll) {
      return OVERSCROLL_LIMIT_FRACTION * (1f - 1f / (overscroll * OVERSCROLL_RESISTANCE / OVERSCROLL_LIMIT_FRACTION + 1f));
    }

    private void finishPaging (View view, float x) {
      cancelPaging(view);
      dragTo(x);
      int base = Math.round(dragBasePosition);
      float delta = position - base;
      int target = base;
      if (delta >= PAGING_COMMIT_FRACTION) {
        target = base + 1;
      } else if (delta <= -PAGING_COMMIT_FRACTION) {
        target = base - 1;
      }
      settleTo(Math.max(0, Math.min(lastIndex(), target)));
    }

    private void settleTo (int index) {
      settleAnimator.forceFactor(position);
      settleAnimator.animateTo(index);
    }

    private void setPosition (float position) {
      this.position = position;
      current = Math.max(0, Math.min(lastIndex(), Math.round(position)));
      invalidate();
    }

    @Override
    public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
      setPosition(factor);
    }

    @Override
    public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
      setPosition(finalFactor);
    }

    @Override
    void draw (DrawContext drawContext) {
      drawX = drawContext.x;
      drawY = drawContext.y;
      final Canvas canvas = drawContext.canvas;
      final int saveCount = drawContext.clipped ? ViewSupport.clipPath(canvas, getBubbleClipPath()) : Integer.MIN_VALUE;
      final int rectSave = canvas.save();
      canvas.clipRect(drawX, drawY, drawX + width, drawY + height);
      int first = Math.max(0, (int) Math.floor(position));
      int last = Math.min(lastIndex(), (int) Math.ceil(position));
      for (int i = first; i <= last; i++) {
        MosaicWrapper slide = slides.get(i);
        int offset = Math.round((i - position) * width);
        slide.draw(drawContext.view, canvas, drawX + offset + (width - slide.getWidth()) / 2, drawY + (height - slide.getHeight()) / 2, drawContext.mediaReceiver, false);
      }
      canvas.restoreToCount(rectSave);
      if (drawContext.clipped) {
        ViewSupport.restoreClipPath(canvas, saveCount);
      }
      if (slides.size() > 1) {
        drawDots(drawContext);
      }
    }

    private void drawDots (DrawContext drawContext) {
      int visible = Math.min(slides.size(), MAX_VISIBLE_DOTS);
      int first = Math.max(0, Math.min(current - visible / 2, slides.size() - visible));
      float radius = Screen.dp(DOT_RADIUS_DP);
      float step = radius * 2 + Screen.dp(DOT_SPACING_DP);
      float pillWidth = step * (visible - 1) + radius * 2 + Screen.dp(DOTS_PADDING_HORIZONTAL_DP) * 2;
      float pillHeight = Screen.dp(DOTS_HEIGHT_DP);
      float left = drawX + (width - pillWidth) / 2f;
      float top = drawY + height - Screen.dp(DOTS_MARGIN_DP) - pillHeight;
      RectF rect = Paints.getRectF();
      rect.set(left, top, left + pillWidth, top + pillHeight);
      Canvas canvas = drawContext.canvas;
      canvas.drawRoundRect(rect, pillHeight / 2f, pillHeight / 2f, Paints.fillingPaint(Config.COVER_OVERLAY));
      float cx = left + Screen.dp(DOTS_PADDING_HORIZONTAL_DP) + radius;
      for (int i = 0; i < visible; i++) {
        int alpha = Math.round(255 * (first + i == current ? 1f : INACTIVE_DOT_ALPHA));
        canvas.drawCircle(cx + step * i, rect.centerY(), radius, Paints.fillingPaint(ColorUtils.alphaColor(alpha / 255f, Color.WHITE)));
      }
    }

    @Override
    void requestMedia (ComplexReceiver receiver, boolean invalidate, Set<Object> tags) {
      for (MosaicWrapper slide : slides) {
        slide.requestFilesKeepingOthers(receiver, invalidate);
        tags.add(slide);
      }
    }

    @Override
    void autoDownload (TdApi.ChatType type) {
      for (MosaicWrapper slide : slides) {
        slide.autoDownloadContent(type);
      }
    }

    @Override
    void notifyViewAttached () {
      for (MosaicWrapper slide : slides) {
        slide.notifyInvalidateTargetsChanged();
      }
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN:
          touchX = e.getX();
          touchY = e.getY();
          paging = false;
          pagingEnabled = contains(touchX, touchY);
          return slides.get(current).onTouchEvent(view, e) || pagingEnabled;
        case MotionEvent.ACTION_MOVE:
          if (paging) {
            dragTo(e.getX());
            return true;
          }
          if (pagingEnabled) {
            float diffX = e.getX() - touchX;
            float diffY = e.getY() - touchY;
            if (Math.abs(diffX) > Screen.getTouchSlop() && Math.abs(diffX) > Math.abs(diffY)) {
              startPaging(view, e);
            }
          }
          break;
        case MotionEvent.ACTION_UP:
          if (paging) {
            finishPaging(view, e.getX());
            return true;
          }
          break;
        case MotionEvent.ACTION_CANCEL:
          if (paging) {
            cancelPaging(view);
            settleTo(current);
            return true;
          }
          break;
        default:
          break;
      }
      return slides.get(current).onTouchEvent(view, e) || pagingEnabled;
    }

    @Override
    boolean performLongPress (View view) {
      return slides.get(current).performLongPress(view);
    }

    @Override
    void destroy () {
      settleAnimator.cancel();
      for (MosaicWrapper slide : slides) {
        slide.destroy();
      }
    }
  }

  private final class FileSegment extends Segment {
    final FileComponent component;
    final long key;
    final TdApi.Message fileMessage;

    FileSegment (TdApi.PageBlock block, int index) {
      key = FILE_KEY_BASE + index;
      TdApi.MessageContent content;
      switch (block.getConstructor()) {
        case TdApi.PageBlockAudio.CONSTRUCTOR:
          content = new TdApi.MessageAudio(((TdApi.PageBlockAudio) block).audio, emptyCaption());
          break;
        case TdApi.PageBlockVoiceNote.CONSTRUCTOR:
          content = new TdApi.MessageVoiceNote(((TdApi.PageBlockVoiceNote) block).voiceNote, emptyCaption(), true);
          break;
        case TdApi.PageBlockDocument.CONSTRUCTOR:
          content = new TdApi.MessageDocument(((TdApi.PageBlockDocument) block).document, emptyCaption());
          break;
        default:
          throw new IllegalArgumentException(block.toString());
      }
      fileMessage = TD.newFakeMessage(msg.chatId, msg.senderId, content);
      fileMessage.id = msg.id;
      switch (block.getConstructor()) {
        case TdApi.PageBlockAudio.CONSTRUCTOR:
          component = new FileComponent(TGMessageRichMessage.this, fileMessage, ((TdApi.PageBlockAudio) block).audio, fileMessage, null);
          break;
        case TdApi.PageBlockVoiceNote.CONSTRUCTOR:
          component = new FileComponent(TGMessageRichMessage.this, fileMessage, ((TdApi.PageBlockVoiceNote) block).voiceNote, fileMessage, null);
          component.disableSpeechRecognition();
          break;
        default:
          component = new FileComponent(TGMessageRichMessage.this, fileMessage, ((TdApi.PageBlockDocument) block).document);
          component.setDisallowBoundTouch();
          break;
      }
      component.setViewProvider(currentViews);
    }

    private TdApi.FormattedText emptyCaption () {
      return new TdApi.FormattedText("", new TdApi.TextEntity[0]);
    }

    @Override
    void build (int layoutWidth, int textInset) {
      component.buildLayout(Math.max(1, layoutWidth - textInset * 2));
      width = component.getWidth() + textInset * 2;
      height = component.getHeight();
    }

    @Override
    void draw (DrawContext drawContext) {
      ImageReceiver imageReceiver = drawContext.mediaReceiver.getImageReceiver(key);
      DoubleImageReceiver previewReceiver = drawContext.mediaReceiver.getPreviewReceiver(key);
      component.draw(drawContext.view, drawContext.canvas, drawContext.x + textInset(), drawContext.y, previewReceiver, imageReceiver, getContentBackgroundColor(), getContentReplaceColor(), drawContext.alpha, 0f);
    }

    @Override
    void requestMedia (ComplexReceiver receiver, boolean invalidate, Set<Object> tags) {
      ImageReceiver imageReceiver = receiver.getImageReceiver(key);
      DoubleImageReceiver previewReceiver = receiver.getPreviewReceiver(key);
      imageReceiver.setTag(this);
      previewReceiver.setTag(this);
      int radius = component.getContentRadius(Config.USE_SCALED_ROUNDINGS ? Screen.dp(Theme.getImageRadius()) : 0);
      previewReceiver.setRadius(radius);
      imageReceiver.setRadius(radius);
      component.requestPreview(previewReceiver);
      component.requestContent(imageReceiver);
      tags.add(this);
    }

    @Override
    void autoDownload (TdApi.ChatType type) {
      FileProgressComponent progress = component.getFileProgress();
      if (progress != null) {
        progress.downloadAutomatically(type);
      }
    }

    @Override
    void notifyViewAttached () {
      FileProgressComponent progress = component.getFileProgress();
      if (progress != null) {
        progress.notifyInvalidateTargetsChanged();
      }
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      return component.onTouchEvent(view, e);
    }

    @Override
    boolean performLongPress (View view) {
      component.clearTouch();
      return false;
    }

    @Override
    void destroy () {
      component.performDestroy();
    }
  }

  private final class CodeSegment extends Segment implements FactorAnimator.Target {
    private static final float HEADER_HEIGHT_DP = 30f;
    private static final float PADDING_DP = 12f;
    private static final float BODY_PADDING_DP = 10f;
    private static final float ACCENT_BAR_DP = 3f;
    private static final float CORNER_RADIUS_DP = 6f;
    private static final float LABEL_TEXT_SIZE_DP = 13f;
    private static final float HEADER_ALPHA = .2f;
    private static final float BODY_ALPHA = .08f;
    private static final float COPY_TOUCH_WIDTH_DP = 48f;
    private static final long COPY_MORPH_DURATION_MS = 220L;
    private static final long COPY_CONFIRMED_HOLD_MS = 1500L;

    final FactorAnimator copiedAnimator = new FactorAnimator(0, this, AnimatorUtils.DECELERATE_INTERPOLATOR, COPY_MORPH_DURATION_MS);
    final String language;
    final String code;
    final TextWrapper body;
    int drawX;
    int drawY;
    boolean copyPressed;

    CodeSegment (RichMessageItem.Code item) {
      language = item.language;
      code = item.code;
      body = new TextWrapper(code, getTextStyleProvider(), getTextColorSet())
        .setEntities(createTokenEntities(), null)
        .setClickCallback(clickCallback());
      body.setViewProvider(currentViews);
    }

    private TextEntity[] createTokenEntities () {
      List<RichCodeHighlighter.Token> tokens = RichCodeHighlighter.highlight(language, code);
      TextEntity[] entities = new TextEntity[tokens.size()];
      for (int i = 0; i < entities.length; i++) {
        RichCodeHighlighter.Token token = tokens.get(i);
        entities[i] = new TextEntityCustom(controller(), tdlib, code, token.start, token.end, TextEntityCustom.FLAG_MONOSPACE, openParameters())
          .setCustomColorSet(tokenColorSet(token.colorId));
      }
      return entities;
    }

    private TextColorSet tokenColorSet (@ColorId int colorId) {
      return new TextColorSetOverride(getTextColorSet()) {
        @Override
        public int defaultTextColor () {
          return Theme.getColor(colorId);
        }

        @Override
        public int clickableTextColor (boolean isPressed) {
          return Theme.getColor(colorId);
        }
      };
    }

    private int cardWidth () {
      return width - textInset() * 2;
    }

    private int headerHeight () {
      return Screen.dp(HEADER_HEIGHT_DP);
    }

    @Override
    void build (int layoutWidth, int textInset) {
      width = layoutWidth;
      body.prepare(Math.max(1, layoutWidth - textInset * 2 - Screen.dp(PADDING_DP) * 2 - Screen.dp(ACCENT_BAR_DP)));
      height = headerHeight() + body.getHeight() + Screen.dp(BODY_PADDING_DP) * 2;
    }

    @Override
    void draw (DrawContext drawContext) {
      final Canvas canvas = drawContext.canvas;
      final int accent = getTextLinkColor();
      drawX = drawContext.x + textInset();
      drawY = drawContext.y;
      final float radius = Screen.dp(CORNER_RADIUS_DP);
      final int saveCount = Views.save(canvas);
      RectF card = Paints.getRectF();
      card.set(drawX, drawY, drawX + cardWidth(), drawY + height);
      Path clip = new Path();
      clip.addRoundRect(card, radius, radius, Path.Direction.CW);
      canvas.clipPath(clip);
      canvas.drawRect(card, Paints.fillingPaint(ColorUtils.alphaColor(drawContext.alpha * BODY_ALPHA, getTextColor())));
      canvas.drawRect(drawX, drawY, drawX + cardWidth(), drawY + headerHeight(), Paints.fillingPaint(ColorUtils.alphaColor(drawContext.alpha * HEADER_ALPHA, accent)));
      canvas.drawRect(drawX, drawY, drawX + Screen.dp(ACCENT_BAR_DP), drawY + height, Paints.fillingPaint(ColorUtils.alphaColor(drawContext.alpha, accent)));
      Views.restore(canvas, saveCount);

      final int padding = Screen.dp(PADDING_DP);
      if (!language.isEmpty()) {
        TextPaint labelPaint = Paints.getRegularTextPaint(LABEL_TEXT_SIZE_DP, ColorUtils.alphaColor(drawContext.alpha, accent));
        labelPaint.setTypeface(Fonts.getRobotoMono());
        canvas.drawText(language, drawX + padding + Screen.dp(ACCENT_BAR_DP), drawY + headerHeight() / 2f - (labelPaint.ascent() + labelPaint.descent()) / 2f, labelPaint);
      }
      Drawable copyIcon = drawContext.view.getSparseDrawable(R.drawable.baseline_content_copy_18, ColorId.NONE);
      Drawable checkIcon = drawContext.view.getSparseDrawable(R.drawable.baseline_check_18, ColorId.NONE);
      float iconCenterX = drawX + cardWidth() - padding - copyIcon.getMinimumWidth() / 2f;
      float iconCenterY = drawY + headerHeight() / 2f;
      final float copied = copiedAnimator.getFactor();
      drawMorphIcon(canvas, copyIcon, iconCenterX, iconCenterY, 1f - copied, drawContext.alpha, accent);
      drawMorphIcon(canvas, checkIcon, iconCenterX, iconCenterY, copied, drawContext.alpha, accent);

      final int bodyLeft = drawX + Screen.dp(ACCENT_BAR_DP) + padding;
      body.draw(canvas, bodyLeft, bodyLeft + body.getWidth(), 0, drawY + headerHeight() + Screen.dp(BODY_PADDING_DP), null, drawContext.alpha, null);
    }

    private void drawMorphIcon (Canvas canvas, Drawable icon, float cx, float cy, float visibility, float alpha, int color) {
      if (visibility <= 0f) {
        return;
      }
      final int saveCount = Views.save(canvas);
      canvas.scale(visibility, visibility, cx, cy);
      Drawables.drawCentered(canvas, icon, cx, cy, Paints.getPorterDuffPaint(ColorUtils.alphaColor(alpha * visibility, color)));
      Views.restore(canvas, saveCount);
    }

    private void showCopied () {
      copiedAnimator.setStartDelay(0L);
      copiedAnimator.animateTo(1f);
    }

    @Override
    public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
      invalidate();
    }

    @Override
    public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
      if (finalFactor == 1f) {
        copiedAnimator.setStartDelay(COPY_CONFIRMED_HOLD_MS);
        copiedAnimator.animateTo(0f);
      }
    }

    private boolean isOverCopy (float x, float y) {
      return x >= drawX + cardWidth() - Screen.dp(COPY_TOUCH_WIDTH_DP) && x <= drawX + cardWidth() && y >= drawY && y <= drawY + headerHeight();
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN:
          copyPressed = isOverCopy(e.getX(), e.getY());
          return copyPressed;
        case MotionEvent.ACTION_UP: {
          boolean click = copyPressed && isOverCopy(e.getX(), e.getY());
          copyPressed = false;
          if (click) {
            UI.copyText(code, R.string.CopiedText);
            showCopied();
          }
          return click;
        }
        case MotionEvent.ACTION_CANCEL:
          copyPressed = false;
          return false;
        default:
          return copyPressed;
      }
    }

    @Override
    void destroy () {
      copiedAnimator.cancel();
      body.performDestroy();
    }
  }

  private final class DividerSegment extends Segment {
    @Override
    void build (int layoutWidth, int textInset) {
      width = layoutWidth;
      height = Screen.dp(DIVIDER_PADDING_DP) * 2 + Screen.dp(DIVIDER_HEIGHT_DP);
    }

    @Override
    void draw (DrawContext drawContext) {
      int lineWidth = Math.round(width * DIVIDER_WIDTH_FRACTION);
      int left = drawContext.x + (width - lineWidth) / 2;
      int top = drawContext.y + Screen.dp(DIVIDER_PADDING_DP);
      drawContext.canvas.drawRect(left, top, left + lineWidth, top + Screen.dp(DIVIDER_HEIGHT_DP), Paints.fillingPaint(ColorUtils.alphaColor(drawContext.alpha * DIVIDER_ALPHA, getTextColor())));
    }
  }

  private final class FormulaSegment extends Segment {
    final Drawable drawable;
    float scale = 1f;

    FormulaSegment (Drawable drawable) {
      this.drawable = drawable;
    }

    @Override
    void build (int layoutWidth, int textInset) {
      int available = Math.max(1, layoutWidth - textInset * 2);
      int intrinsicWidth = Math.max(1, drawable.getIntrinsicWidth());
      scale = intrinsicWidth > available ? (float) available / (float) intrinsicWidth : 1f;
      width = layoutWidth;
      height = Math.round(drawable.getIntrinsicHeight() * scale) + Screen.dp(FORMULA_PADDING_DP) * 2;
    }

    @Override
    void draw (DrawContext drawContext) {
      int drawableWidth = Math.round(drawable.getIntrinsicWidth() * scale);
      int drawableHeight = Math.round(drawable.getIntrinsicHeight() * scale);
      int left = drawContext.x + (width - drawableWidth) / 2;
      int top = drawContext.y + Screen.dp(FORMULA_PADDING_DP);
      final int saveCount = Views.save(drawContext.canvas);
      drawContext.canvas.translate(left, top);
      drawable.setBounds(0, 0, drawableWidth, drawableHeight);
      drawable.setAlpha(Math.round(drawContext.alpha * 255f));
      drawable.draw(drawContext.canvas);
      Views.restore(drawContext.canvas, saveCount);
    }
  }

  private final class QuoteSegment extends Segment {
    private static final float PADDING_DP = 12f;
    private static final float MARK_RESERVE_DP = 26f;
    private static final float MARK_TEXT_SIZE_DP = 30f;
    private static final float CORNER_RADIUS_DP = 8f;
    private static final float CREDIT_SPACING_DP = 4f;
    private static final float BACKGROUND_ALPHA = .14f;
    private static final String OPENING_MARK = "\u201C";
    private static final String CLOSING_MARK = "\u201D";

    final TextWrapper text;
    final TextWrapper credit;
    int bodyTop;
    int creditTop;
    int drawX;
    int drawY;

    QuoteSegment (RichMessageItem.Quote item) {
      text = createWrapper(item.text, getTextColorSet(), 0);
      credit = item.credit != null ? createWrapper(item.credit, getHeaderAuthorColorSet(), Text.FLAG_ALIGN_RIGHT) : null;
    }

    private TextWrapper createWrapper (TdApi.FormattedText formatted, TextColorSet colorSet, int flags) {
      TextWrapper wrapper = new TextWrapper(formatted.text, getTextStyleProvider(), colorSet)
        .setEntities(TextEntity.valueOf(tdlib, formatted, openParameters()), (w, updatedText, specificTextMedia) -> invalidateTextMediaReceiver(updatedText, specificTextMedia))
        .setClickCallback(clickCallback());
      if (flags != 0) {
        wrapper.addTextFlags(flags);
      }
      if (Config.USE_NONSTRICT_TEXT_ALWAYS || !useBubbles()) {
        wrapper.addTextFlags(Text.FLAG_BOUNDS_NOT_STRICT);
      }
      wrapper.setViewProvider(currentViews);
      return wrapper;
    }

    private int innerWidth (int cardWidth) {
      return Math.max(1, cardWidth - Screen.dp(PADDING_DP) * 2 - Screen.dp(MARK_RESERVE_DP));
    }

    private int cardWidth () {
      return width - textInset() * 2;
    }

    @Override
    void build (int layoutWidth, int textInset) {
      width = layoutWidth;
      int inner = innerWidth(layoutWidth - textInset * 2);
      text.prepare(inner);
      int padding = Screen.dp(PADDING_DP);
      bodyTop = padding;
      int y = bodyTop + text.getHeight();
      if (credit != null) {
        credit.prepare(inner);
        creditTop = y + Screen.dp(CREDIT_SPACING_DP);
        y = creditTop + credit.getHeight();
      }
      height = y + padding;
    }

    @Override
    void draw (DrawContext drawContext) {
      final Canvas canvas = drawContext.canvas;
      final int inset = textInset();
      final int padding = Screen.dp(PADDING_DP);
      final int reserve = Screen.dp(MARK_RESERVE_DP);
      drawX = drawContext.x + inset;
      drawY = drawContext.y;
      final int accent = getHeaderAuthorColorSet().defaultTextColor();
      RectF rect = Paints.getRectF();
      rect.set(drawX, drawY, drawX + cardWidth(), drawY + height);
      canvas.drawRoundRect(rect, Screen.dp(CORNER_RADIUS_DP), Screen.dp(CORNER_RADIUS_DP), Paints.fillingPaint(ColorUtils.alphaColor(drawContext.alpha * BACKGROUND_ALPHA, accent)));
      TextPaint markPaint = Paints.getBoldTextPaint(MARK_TEXT_SIZE_DP, ColorUtils.alphaColor(drawContext.alpha, accent));
      canvas.drawText(OPENING_MARK, drawX + padding, drawY + padding + Screen.dp(MARK_TEXT_SIZE_DP) * .7f, markPaint);
      float closingWidth = U.measureText(CLOSING_MARK, markPaint);
      canvas.drawText(CLOSING_MARK, drawX + cardWidth() - padding - closingWidth, drawY + height - padding, markPaint);
      final int textLeft = drawX + padding + reserve;
      final int textRight = textLeft + text.getWidth();
      text.draw(canvas, textLeft, textRight, 0, drawY + bodyTop, null, drawContext.alpha, drawContext.textMediaReceiver);
      if (credit != null) {
        final int creditRight = drawX + cardWidth() - padding - reserve;
        credit.draw(canvas, creditRight - innerWidth(cardWidth()), creditRight, 0, drawY + creditTop, null, drawContext.alpha, drawContext.textMediaReceiver);
      }
    }

    @Override
    long requestTextMedia (ComplexReceiver receiver, long startKey) {
      long key = startKey;
      for (TextWrapper wrapper : credit != null ? new TextWrapper[] {text, credit} : new TextWrapper[] {text}) {
        if (wrapper.hasMedia()) {
          wrapper.requestMedia(receiver, key, wrapper.getMaxMediaCount());
          key += wrapper.getMaxMediaCount();
        }
      }
      return key;
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      return text.onTouchEvent(view, e) || (credit != null && credit.onTouchEvent(view, e));
    }

    @Override
    boolean performLongPress (View view) {
      return text.performLongPress(view) || (credit != null && credit.performLongPress(view));
    }

    @Override
    void destroy () {
      text.performDestroy();
      if (credit != null) {
        credit.performDestroy();
      }
    }
  }

  private final class DetailsSegment extends Segment {
    private static final float ARROW_RESERVE_DP = 30f;
    private static final float CONTENT_INDENT_DP = 12f;
    private static final float HEADER_MIN_HEIGHT_DP = 34f;

    final TextWrapper header;
    final List<Segment> children = new ArrayList<>();
    boolean isOpen;
    int headerHeight;
    int arrowCenterX, arrowCenterY;
    boolean headerPressed;
    boolean headerTracking;
    int drawX, drawY;

    DetailsSegment (RichMessageItem.Details item) {
      this.isOpen = item.isOpen;
      final boolean rtl = currentRichMessage != null && currentRichMessage.isRtl;
      TdApi.FormattedText headerText = RichMessages.toFormattedText(item.header);
      List<TdApi.TextEntity> entities = new ArrayList<>(Arrays.asList(headerText.entities));
      entities.add(new TdApi.TextEntity(0, headerText.text.length(), new TdApi.TextEntityTypeBold()));
      header = new TextWrapper(headerText.text, getTextStyleProvider(), getTextColorSet())
        .setEntities(TextEntity.valueOf(tdlib, new TdApi.FormattedText(headerText.text, entities.toArray(new TdApi.TextEntity[0])), openParameters()), (w, updatedText, specificTextMedia) -> invalidateTextMediaReceiver(updatedText, specificTextMedia))
        .setClickCallback(clickCallback());
      if (Config.USE_NONSTRICT_TEXT_ALWAYS || !useBubbles()) {
        header.addTextFlags(Text.FLAG_BOUNDS_NOT_STRICT);
      }
      header.setViewProvider(currentViews);
      for (RichMessageItem childItem : RichMessages.items(new TdApi.RichMessage(item.blocks, rtl, true))) {
        children.add(createSegment(childItem));
      }
    }

    private int contentIndent () {
      return Screen.dp(CONTENT_INDENT_DP);
    }

    private int childWidth (int layoutWidth) {
      return Math.max(1, layoutWidth - contentIndent());
    }

    @Override
    void build (int layoutWidth, int textInset) {
      width = layoutWidth;
      header.prepare(Math.max(1, layoutWidth - textInset * 2 - Screen.dp(ARROW_RESERVE_DP)));
      headerHeight = Math.max(header.getHeight(), Screen.dp(HEADER_MIN_HEIGHT_DP));
      int y = headerHeight;
      if (isOpen) {
        int childLayoutWidth = childWidth(layoutWidth);
        for (Segment child : children) {
          child.build(childLayoutWidth, textInset);
          child.top = y + Screen.dp(SEGMENT_SPACING_DP);
          y = child.top + child.height;
        }
      }
      height = y;
    }

    @Override
    void draw (DrawContext drawContext) {
      drawX = drawContext.x;
      drawY = drawContext.y;
      Canvas canvas = drawContext.canvas;
      final int inset = textInset();
      final int textY = drawY + (headerHeight - header.getHeight()) / 2;
      header.draw(canvas, drawX + inset, drawX + contentWidth - inset, 0, textY, null, drawContext.alpha, drawContext.textMediaReceiver);
      Drawable arrow = drawContext.view.getSparseDrawable(R.drawable.baseline_keyboard_arrow_down_24, ColorId.NONE);
      arrowCenterY = drawY + headerHeight / 2;
      arrowCenterX = Lang.rtl() ? drawX + inset + Screen.dp(15f) : drawX + width - inset - Screen.dp(15f);
      final int saveCount = Views.save(canvas);
      if (isOpen) {
        canvas.rotate(180f, arrowCenterX, arrowCenterY);
      }
      Drawables.drawCentered(canvas, arrow, arrowCenterX, arrowCenterY, Paints.getPorterDuffPaint(ColorUtils.alphaColor(drawContext.alpha, getTextLinkColor())));
      Views.restore(canvas, saveCount);
      if (isOpen) {
        int indent = contentIndent();
        int childX = Lang.rtl() ? drawContext.x : drawContext.x + indent;
        for (Segment child : children) {
          DrawContext childContext = new DrawContext(drawContext.view, canvas, childX, drawContext.y + child.top, drawContext.mediaReceiver, drawContext.textMediaReceiver, drawContext.alpha, false, drawContext.clipped);
          child.draw(childContext);
        }
      }
    }

    private boolean isOverHeader (float x, float y) {
      return x >= drawX + textInset() && x <= drawX + width - textInset() && y >= drawY && y <= drawY + headerHeight;
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN: {
          headerPressed = isOverHeader(e.getX(), e.getY());
          headerTracking = headerPressed;
          return headerTracking || dispatchChildrenTouch(view, e);
        }
        case MotionEvent.ACTION_MOVE:
          if (headerTracking) {
            headerPressed = isOverHeader(e.getX(), e.getY());
            return true;
          }
          return dispatchChildrenTouch(view, e);
        case MotionEvent.ACTION_UP: {
          if (!headerTracking) {
            return dispatchChildrenTouch(view, e);
          }
          boolean click = headerPressed && isOverHeader(e.getX(), e.getY());
          headerPressed = false;
          headerTracking = false;
          if (click) {
            isOpen = !isOpen;
            rebuildAndUpdateContent();
          }
          return true;
        }
        case MotionEvent.ACTION_CANCEL: {
          boolean wasTrackingHeader = headerTracking;
          headerPressed = false;
          headerTracking = false;
          return wasTrackingHeader || dispatchChildrenTouch(view, e);
        }
        default:
          return headerTracking || dispatchChildrenTouch(view, e);
      }
    }

    @Override
    boolean performLongPress (View view) {
      if (isOpen) {
        for (Segment child : children) {
          if (child.performLongPress(view)) {
            return true;
          }
        }
      }
      return false;
    }

    private boolean dispatchChildrenTouch (View view, MotionEvent event) {
      if (!isOpen) {
        return false;
      }
      for (Segment child : children) {
        if (child.onTouchEvent(view, event)) {
          return true;
        }
      }
      return false;
    }

    @Override
    boolean claimsHorizontalSwipe (float x, float y, float diffX) {
      if (isOpen) {
        for (Segment child : children) {
          if (child.claimsHorizontalSwipe(x, y, diffX)) {
            return true;
          }
        }
      }
      return false;
    }

    @Override
    long requestTextMedia (ComplexReceiver receiver, long startKey) {
      long key = startKey;
      if (header.hasMedia()) {
        header.requestMedia(receiver, key, header.getMaxMediaCount());
        key += header.getMaxMediaCount();
      }
      for (Segment child : children) {
        key = child.requestTextMedia(receiver, key);
      }
      return key;
    }

    @Override
    void requestMedia (ComplexReceiver receiver, boolean invalidate, Set<Object> tags) {
      for (Segment child : children) {
        child.requestMedia(receiver, invalidate, tags);
      }
    }

    @Override
    void autoDownload (TdApi.ChatType type) {
      for (Segment child : children) {
        child.autoDownload(type);
      }
    }

    @Override
    void notifyViewAttached () {
      for (Segment child : children) {
        child.notifyViewAttached();
      }
    }

    @Override
    void destroy () {
      header.performDestroy();
      for (Segment child : children) {
        child.destroy();
      }
    }
  }

  private final class ExpandableQuoteSegment extends Segment {
    private static final float COLLAPSED_LINES = 3f;
    private static final float PADDING_DP = 12f;
    private static final float MARK_RESERVE_DP = 26f;
    private static final float CORNER_RADIUS_DP = 8f;
    private static final float CREDIT_SPACING_DP = 4f;
    private static final float BACKGROUND_ALPHA = .14f;
    private static final float FADE_HEIGHT_DP = 28f;
    private static final float ARROW_SIZE_DP = 20f;
    private static final String OPENING_MARK = "“";
    private static final String CLOSING_MARK = "”";

    final TextWrapper text;
    final TextWrapper credit;
    boolean collapsed = true;
    int textVisibleHeight;
    int collapsedHeight;
    int expandedHeight;
    int drawX, drawY;
    boolean arrowPressed;
    final Paint fadePaint = new Paint();

    ExpandableQuoteSegment (RichMessageItem.ExpandableQuote item) {
      text = createWrapper(item.text, getTextColorSet(), 0);
      credit = item.credit != null ? createWrapper(item.credit, getHeaderAuthorColorSet(), Text.FLAG_ALIGN_RIGHT) : null;
    }

    private TextWrapper createWrapper (TdApi.FormattedText formatted, TextColorSet colorSet, int flags) {
      TextWrapper wrapper = new TextWrapper(formatted.text, getTextStyleProvider(), colorSet)
        .setEntities(TextEntity.valueOf(tdlib, formatted, openParameters()), (w, updatedText, specificTextMedia) -> invalidateTextMediaReceiver(updatedText, specificTextMedia))
        .setClickCallback(clickCallback());
      if (flags != 0) {
        wrapper.addTextFlags(flags);
      }
      if (Config.USE_NONSTRICT_TEXT_ALWAYS || !useBubbles()) {
        wrapper.addTextFlags(Text.FLAG_BOUNDS_NOT_STRICT);
      }
      wrapper.setViewProvider(currentViews);
      return wrapper;
    }

    private int innerWidth (int cardWidth) {
      return Math.max(1, cardWidth - Screen.dp(PADDING_DP) * 2 - Screen.dp(MARK_RESERVE_DP));
    }

    private int cardWidth () {
      return width - textInset() * 2;
    }

    private boolean collapsible () {
      return text.getLineCount() > COLLAPSED_LINES;
    }

    @Override
    void build (int layoutWidth, int textInset) {
      width = layoutWidth;
      int inner = innerWidth(layoutWidth - textInset * 2);
      text.prepare(inner);
      int padding = Screen.dp(PADDING_DP);
      expandedHeight = padding + text.getHeight();
      if (credit != null) {
        credit.prepare(inner);
        expandedHeight += Screen.dp(CREDIT_SPACING_DP) + credit.getHeight();
      }
      expandedHeight += padding;
      if (collapsible()) {
        int visibleLines = Math.min(text.getLineCount(), (int) COLLAPSED_LINES);
        int visibleHeight = 0;
        for (int i = 0; i < visibleLines; i++) {
          visibleHeight += text.getLineHeight(i);
        }
        textVisibleHeight = visibleHeight;
        collapsedHeight = padding + visibleHeight + Screen.dp(FADE_HEIGHT_DP) + padding;
        height = collapsed ? collapsedHeight : expandedHeight;
      } else {
        textVisibleHeight = text.getHeight();
        collapsed = false;
        height = expandedHeight;
      }
    }

    @Override
    void draw (DrawContext drawContext) {
      final Canvas canvas = drawContext.canvas;
      final int inset = textInset();
      final int padding = Screen.dp(PADDING_DP);
      final int reserve = Screen.dp(MARK_RESERVE_DP);
      drawX = drawContext.x + inset;
      drawY = drawContext.y;
      final int accent = getHeaderAuthorColorSet().defaultTextColor();
      RectF rect = Paints.getRectF();
      rect.set(drawX, drawY, drawX + cardWidth(), drawY + height);
      canvas.drawRoundRect(rect, Screen.dp(CORNER_RADIUS_DP), Screen.dp(CORNER_RADIUS_DP), Paints.fillingPaint(ColorUtils.alphaColor(drawContext.alpha * BACKGROUND_ALPHA, accent)));
      TextPaint markPaint = Paints.getBoldTextPaint(30f, ColorUtils.alphaColor(drawContext.alpha, accent));
      canvas.drawText(OPENING_MARK, drawX + padding, drawY + padding + Screen.dp(30f) * .7f, markPaint);
      if (!collapsed || !collapsible()) {
        float closingWidth = U.measureText(CLOSING_MARK, markPaint);
        canvas.drawText(CLOSING_MARK, drawX + cardWidth() - padding - closingWidth, drawY + height - padding, markPaint);
      }
      final int textLeft = drawX + padding + reserve;
      final int textRight = textLeft + text.getWidth();
      if (collapsed && collapsible()) {
        int textTop = drawY + padding;
        int save = canvas.save();
        canvas.clipRect(textLeft, textTop, textRight, textTop + textVisibleHeight);
        text.draw(canvas, textLeft, textRight, 0, textTop, null, drawContext.alpha, drawContext.textMediaReceiver);
        canvas.restoreToCount(save);
        drawFade(canvas, drawContext, textTop + textVisibleHeight);
        drawArrow(canvas, drawContext, rect.centerX(), drawY + height - padding - Screen.dp(ARROW_SIZE_DP) / 2f, false);
      } else {
        text.draw(canvas, textLeft, textRight, 0, drawY + padding, null, drawContext.alpha, drawContext.textMediaReceiver);
        if (credit != null) {
          final int creditRight = drawX + cardWidth() - padding - reserve;
          credit.draw(canvas, creditRight - innerWidth(cardWidth()), creditRight, 0, drawY + padding + text.getHeight() + Screen.dp(CREDIT_SPACING_DP), null, drawContext.alpha, drawContext.textMediaReceiver);
        }
        if (collapsible()) {
          drawArrow(canvas, drawContext, drawX + cardWidth() - padding - Screen.dp(ARROW_SIZE_DP) / 2f, drawY + height - padding - Screen.dp(ARROW_SIZE_DP) / 2f, true);
        }
      }
    }

    private void drawFade (Canvas canvas, DrawContext drawContext, int fadeTop) {
      final int color = getContentReplaceColor();
      final int fadeHeight = Screen.dp(FADE_HEIGHT_DP);
      fadePaint.setShader(new LinearGradient(0, fadeTop, 0, fadeTop + fadeHeight, ColorUtils.alphaColor(0f, color), color, Shader.TileMode.CLAMP));
      fadePaint.setAlpha(Math.round(255 * drawContext.alpha));
      canvas.drawRect(drawX, fadeTop, drawX + cardWidth(), fadeTop + fadeHeight, fadePaint);
    }

    private void drawArrow (Canvas canvas, DrawContext drawContext, float centerX, float centerY, boolean up) {
      Drawable arrow = drawContext.view.getSparseDrawable(R.drawable.baseline_keyboard_arrow_down_24, ColorId.NONE);
      final int saveCount = Views.save(canvas);
      if (up) {
        canvas.rotate(180f, centerX, centerY);
      }
      Drawables.drawCentered(canvas, arrow, centerX, centerY, Paints.getPorterDuffPaint(ColorUtils.alphaColor(drawContext.alpha, getTextLinkColor())));
      Views.restore(canvas, saveCount);
    }

    private boolean isOverToggle (float x, float y) {
      final int padding = Screen.dp(PADDING_DP);
      final float arrowSize = Screen.dp(ARROW_SIZE_DP);
      if (collapsed && collapsible()) {
        return x >= drawX && x <= drawX + cardWidth() && y >= drawY + height - padding - arrowSize && y <= drawY + height;
      }
      if (!collapsible()) {
        return false;
      }
      return x >= drawX + cardWidth() - padding - arrowSize && x <= drawX + cardWidth() - padding && y >= drawY + height - padding - arrowSize && y <= drawY + height - padding;
    }

    private boolean containsCard (float x, float y) {
      return x >= drawX && x <= drawX + cardWidth() && y >= drawY && y <= drawY + height;
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN:
          if (isOverToggle(e.getX(), e.getY())) {
            arrowPressed = true;
            return true;
          }
          if (collapsed && collapsible() && containsCard(e.getX(), e.getY())) {
            arrowPressed = true;
            return true;
          }
          return text.onTouchEvent(view, e) || (credit != null && credit.onTouchEvent(view, e));
        case MotionEvent.ACTION_UP: {
          boolean click = arrowPressed && isOverToggle(e.getX(), e.getY());
          arrowPressed = false;
          if (click) {
            collapsed = !collapsed;
            rebuildAndUpdateContent();
          }
          return click;
        }
        case MotionEvent.ACTION_CANCEL:
          arrowPressed = false;
          return false;
        default:
          if (arrowPressed) {
            return true;
          }
          return text.onTouchEvent(view, e) || (credit != null && credit.onTouchEvent(view, e));
      }
    }

    @Override
    boolean performLongPress (View view) {
      if (collapsed && collapsible()) {
        return false;
      }
      return text.performLongPress(view) || (credit != null && credit.performLongPress(view));
    }

    @Override
    long requestTextMedia (ComplexReceiver receiver, long startKey) {
      long key = startKey;
      for (TextWrapper wrapper : credit != null ? new TextWrapper[] {text, credit} : new TextWrapper[] {text}) {
        if (wrapper.hasMedia()) {
          wrapper.requestMedia(receiver, key, wrapper.getMaxMediaCount());
          key += wrapper.getMaxMediaCount();
        }
      }
      return key;
    }

    @Override
    void destroy () {
      text.performDestroy();
      if (credit != null) {
        credit.performDestroy();
      }
    }
  }

  private final class TableSegment extends Segment {
    final RichMessageTable table;
    int viewportWidth;
    int scrollX;
    int drawX;
    int drawY;
    float touchX;
    float touchY;
    float scrollStartX;
    boolean scrollable;
    boolean scrolling;

    TableSegment (TdApi.PageBlockTable block) {
      table = new RichMessageTable(TGMessageRichMessage.this, block);
    }

    @Override
    void build (int layoutWidth, int textInset) {
      table.build(Math.max(1, layoutWidth - textInset * 2));
      viewportWidth = Math.min(table.getWidth(), Math.max(1, layoutWidth - textInset * 2));
      scrollX = Math.min(scrollX, maxScroll());
      width = viewportWidth + textInset * 2;
      height = table.getHeight();
    }

    private int maxScroll () {
      return Math.max(0, table.getWidth() - viewportWidth);
    }

    private boolean contains (float x, float y) {
      return x >= drawX && x <= drawX + viewportWidth && y >= drawY && y <= drawY + height;
    }

    @Override
    boolean claimsHorizontalSwipe (float x, float y, float diffX) {
      return contains(x, y) && (diffX < 0 ? scrollX < maxScroll() : scrollX > 0);
    }

    @Override
    void draw (DrawContext drawContext) {
      drawX = drawContext.x + textInset();
      drawY = drawContext.y;
      Canvas canvas = drawContext.canvas;
      int save = canvas.save();
      canvas.clipRect(drawX, drawY, drawX + viewportWidth, drawY + height);
      table.draw(canvas, drawX - scrollX, drawY, getTextColor(), drawContext.alpha);
      canvas.restoreToCount(save);
    }

    private void stopScrolling (View view) {
      scrolling = false;
      if (view.getParent() != null) {
        view.getParent().requestDisallowInterceptTouchEvent(false);
      }
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN:
          touchX = e.getX();
          touchY = e.getY();
          scrollStartX = scrollX;
          scrolling = false;
          scrollable = maxScroll() > 0 && contains(touchX, touchY);
          return table.onTouchEvent(view, e) || scrollable;
        case MotionEvent.ACTION_MOVE:
          if (scrollable && !scrolling && Math.abs(e.getX() - touchX) > Screen.getTouchSlop() && Math.abs(e.getX() - touchX) > Math.abs(e.getY() - touchY)) {
            scrolling = true;
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            table.onTouchEvent(view, cancel);
            cancel.recycle();
            if (view.getParent() != null) {
              view.getParent().requestDisallowInterceptTouchEvent(true);
            }
          }
          if (scrolling) {
            scrollX = Math.max(0, Math.min(maxScroll(), Math.round(scrollStartX - (e.getX() - touchX))));
            invalidate();
            return true;
          }
          break;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          if (scrolling) {
            stopScrolling(view);
            return true;
          }
          break;
        default:
          break;
      }
      return table.onTouchEvent(view, e) || scrollable;
    }

    @Override
    boolean performLongPress (View view) {
      return table.performLongPress(view);
    }

    @Override
    void destroy () {
      table.destroy();
    }
  }

  private final class MapSegment extends Segment {
    final TdApi.PageBlockMap map;
    final ImageFile file;
    final long key;
    int drawX;
    int drawY;
    float touchX;
    float touchY;
    boolean touching;

    MapSegment (TdApi.PageBlockMap map, int index) {
      this.map = map;
      this.file = PageBlockMedia.newMapFile(tdlib, map);
      this.key = MAP_KEY_BASE + index;
    }

    @Override
    void build (int layoutWidth, int textInset) {
      float ratio = map.width > 0 && map.height > 0 ? (float) map.height / (float) map.width : DEFAULT_MAP_ASPECT_RATIO;
      int maxHeight = getSmallestMaxContentHeight();
      width = layoutWidth;
      height = Math.max(Math.min(Math.round(width * ratio), maxHeight), Math.min(Screen.dp(MosaicWrapper.MIN_LAYOUT_HEIGHT), maxHeight));
    }

    @Override
    void requestMedia (ComplexReceiver receiver, boolean invalidate, Set<Object> tags) {
      ImageReceiver imageReceiver = receiver.getImageReceiver(key);
      imageReceiver.setTag(this);
      imageReceiver.requestFile(file);
      tags.add(this);
    }

    @Override
    void draw (DrawContext drawContext) {
      drawX = drawContext.x;
      drawY = drawContext.y;
      ImageReceiver imageReceiver = drawContext.mediaReceiver.getImageReceiver(key);
      final int saveCount = drawContext.clipped ? ViewSupport.clipPath(drawContext.canvas, getBubbleClipPath()) : Integer.MIN_VALUE;
      imageReceiver.setBounds(drawX, drawY, drawX + width, drawY + height);
      if (imageReceiver.needPlaceholder()) {
        drawContext.canvas.drawRect(drawX, drawY, drawX + width, drawY + height, Paints.getPlaceholderPaint());
      }
      imageReceiver.draw(drawContext.canvas);
      if (drawContext.clipped) {
        ViewSupport.restoreClipPath(drawContext.canvas, saveCount);
      }
    }

    private void openMap (MessageView view) {
      MapController.Args args = new MapController.Args(map.location.latitude, map.location.longitude);
      args.setChatId(msg.chatId, messagesController().getMessageTopicId());
      ViewUtils.onClick(view);
      tdlib.ui().openMap(TGMessageRichMessage.this, args);
    }

    private boolean contains (float x, float y) {
      return x >= drawX && x <= drawX + width && y >= drawY && y <= drawY + height;
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN:
          touching = contains(e.getX(), e.getY());
          touchX = e.getX();
          touchY = e.getY();
          return touching;
        case MotionEvent.ACTION_UP: {
          boolean isClick = touching && Math.abs(e.getX() - touchX) < Screen.getTouchSlop() && Math.abs(e.getY() - touchY) < Screen.getTouchSlop();
          touching = false;
          if (isClick) {
            openMap((MessageView) view);
          }
          return isClick;
        }
        case MotionEvent.ACTION_CANCEL:
          touching = false;
          return false;
        default:
          return touching;
      }
    }
  }

  private final class ShowMoreSegment extends Segment {
    private static final float BUTTON_HEIGHT_DP = 40f;
    private static final float BUTTON_RADIUS_DP = 8f;
    private static final float BUTTON_MAX_WIDTH_DP = 200f;

    int drawX, drawY;
    RectF rect = new RectF();
    String label;
    final Paint fadePaint = new Paint();
    int fadeColor;
    int fadeHeight;

    ShowMoreSegment () {
      this.label = Lang.getString(R.string.MoreMessageOptions);
    }

    @Override
    void build (int layoutWidth, int textInset) {
      width = layoutWidth;
      height = Screen.dp(BUTTON_HEIGHT_DP);
    }

    @Override
    void draw (DrawContext drawContext) {
      drawX = drawContext.x;
      drawY = drawContext.y;
      Canvas canvas = drawContext.canvas;
      drawFade(drawContext);
      int inset = textInset();
      int buttonWidth = Math.min(width - inset * 2, Screen.dp(BUTTON_MAX_WIDTH_DP));
      int left = drawX + (width - buttonWidth) / 2;
      rect.set(left, drawY, left + buttonWidth, drawY + height);
      int bgColor = ColorUtils.alphaColor(drawContext.alpha * (showMorePressed ? .22f : .12f), getTextLinkColor());
      canvas.drawRoundRect(rect, Screen.dp(BUTTON_RADIUS_DP), Screen.dp(BUTTON_RADIUS_DP), Paints.fillingPaint(bgColor));
      TextPaint paint = Paints.getMediumTextPaint(15f, ColorUtils.alphaColor(drawContext.alpha, getTextLinkColor()), false);
      float textWidth = paint.measureText(label);
      canvas.drawText(label, rect.centerX() - textWidth / 2f, rect.centerY() - (paint.ascent() + paint.descent()) / 2f, paint);
    }

    private void drawFade (DrawContext drawContext) {
      final int color = getContentReplaceColor();
      final int height = Screen.dp(SHOW_MORE_FADE_HEIGHT_DP);
      if (fadeColor != color || fadeHeight != height) {
        fadeColor = color;
        fadeHeight = height;
        fadePaint.setShader(new LinearGradient(0, 0, 0, height, ColorUtils.alphaColor(0f, color), color, Shader.TileMode.CLAMP));
      }
      fadePaint.setAlpha(Math.round(255 * drawContext.alpha));
      Canvas canvas = drawContext.canvas;
      int save = canvas.save();
      canvas.translate(drawX, drawY - height);
      canvas.drawRect(0, 0, width, height, fadePaint);
      canvas.restoreToCount(save);
    }

    private boolean contains (float x, float y) {
      return x >= drawX && x <= drawX + width && y >= drawY && y <= drawY + height;
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN:
          showMorePressed = contains(e.getX(), e.getY());
          if (showMorePressed) {
            invalidate();
            return true;
          }
          break;
        case MotionEvent.ACTION_UP: {
          boolean clicked = showMorePressed && contains(e.getX(), e.getY());
          showMorePressed = false;
          invalidate();
          if (clicked) {
            TdApi.MessageContent content = msg.content;
            if (content instanceof TdApi.MessageRichMessage) {
              requestFullMessageIfNeeded((TdApi.MessageRichMessage) content);
            }
          }
          return clicked;
        }
        case MotionEvent.ACTION_CANCEL:
          showMorePressed = false;
          invalidate();
          break;
        default:
          return showMorePressed;
      }
      return false;
    }

    @Override
    boolean performLongPress (View view) {
      return false;
    }
  }

  private final class ButtonRowSegment extends Segment {
    private static final float BUTTON_HEIGHT_DP = 32f;
    private static final float BUTTON_RADIUS_DP = 6f;
    private static final float BUTTON_SPACING_DP = 8f;
    private static final float BUTTON_TEXT_PADDING_DP = 12f;
    private static final float BUTTON_TINT_ALPHA = .12f;
    private static final float BUTTON_TINT_PRESSED_ALPHA = .22f;
    private static final float BUTTON_LINK_PRESSED_ALPHA = .12f;
    private static final float BUTTON_SOLID_PRESSED_ALPHA = .8f;

    final TdApi.InlineButton[] buttons;
    final TextWrapper[] labels;
    final RectF[] rects;
    int drawX, drawY;
    int pressedIndex = -1;

    ButtonRowSegment (TdApi.InlineButton[] buttons) {
      this.buttons = buttons;
      this.labels = new TextWrapper[buttons.length];
      this.rects = new RectF[buttons.length];
      TextStyleProvider labelStyle = getSmallerTextStyleProvider();
      for (int i = 0; i < buttons.length; i++) {
        final TdApi.ButtonStyle style = buttons[i].style;
        TextColorSet labelColorSet = new TextColorSetOverride(getTextColorSet()) {
          @Override
          public int defaultTextColor () {
            return contentColor(style);
          }

          @Override
          public int clickableTextColor (boolean isPressed) {
            return contentColor(style);
          }
        };
        String plain = RichMessages.plainText(buttons[i].text);
        labels[i] = new TextWrapper(plain, labelStyle, labelColorSet)
          .setClickCallback(clickCallback())
          .setViewProvider(currentViews);
        rects[i] = new RectF();
      }
    }

    private int accentColor (TdApi.ButtonStyle style) {
      switch (style.getConstructor()) {
        case TdApi.ButtonStyleDanger.CONSTRUCTOR:
          return Theme.getColor(ColorId.textNegative);
        case TdApi.ButtonStyleSuccess.CONSTRUCTOR:
          return Theme.getColor(ColorId.fillingPositive);
        default:
          return getTextLinkColor();
      }
    }

    private int contentColor (TdApi.ButtonStyle style) {
      return style.getConstructor() == TdApi.ButtonStylePrimary.CONSTRUCTOR ? Color.WHITE : accentColor(style);
    }

    private float fillAlpha (TdApi.ButtonStyle style, boolean pressed) {
      switch (style.getConstructor()) {
        case TdApi.ButtonStyleLink.CONSTRUCTOR:
          return pressed ? BUTTON_LINK_PRESSED_ALPHA : 0f;
        case TdApi.ButtonStylePrimary.CONSTRUCTOR:
          return pressed ? BUTTON_SOLID_PRESSED_ALPHA : 1f;
        default:
          return pressed ? BUTTON_TINT_PRESSED_ALPHA : BUTTON_TINT_ALPHA;
      }
    }

    @Override
    void build (int layoutWidth, int textInset) {
      width = layoutWidth;
      height = Screen.dp(BUTTON_HEIGHT_DP);
      int inset = textInset();
      int available = layoutWidth - inset * 2;
      int spacing = Screen.dp(BUTTON_SPACING_DP);
      int buttonWidth = (available - spacing * (buttons.length - 1)) / buttons.length;
      int x = inset;
      for (int i = 0; i < buttons.length; i++) {
        rects[i].set(x, 0, x + buttonWidth, height);
        labels[i].prepare(Math.max(1, buttonWidth - Screen.dp(BUTTON_TEXT_PADDING_DP) * 2));
        x += buttonWidth + spacing;
      }
    }

    @Override
    void draw (DrawContext drawContext) {
      drawX = drawContext.x;
      drawY = drawContext.y;
      Canvas canvas = drawContext.canvas;
      float radius = Screen.dp(BUTTON_RADIUS_DP);
      int save = canvas.save();
      canvas.translate(drawX, drawY);
      for (int i = 0; i < buttons.length; i++) {
        RectF rect = rects[i];
        TdApi.ButtonStyle style = buttons[i].style;
        int fillColor = ColorUtils.alphaColor(drawContext.alpha * fillAlpha(style, i == pressedIndex), accentColor(style));
        canvas.drawRoundRect(rect, radius, radius, Paints.fillingPaint(fillColor));
        TextWrapper label = labels[i];
        int textX = (int) (rect.centerX() - label.getWidth() / 2f);
        int textY = (int) (rect.centerY() - label.getHeight() / 2f);
        label.draw(canvas, textX, textX + label.getWidth(), 0, textY, null, drawContext.alpha, null);
      }
      canvas.restoreToCount(save);
    }

    private int buttonAt (float x, float y) {
      int localX = (int) (x - drawX);
      int localY = (int) (y - drawY);
      for (int i = 0; i < rects.length; i++) {
        if (rects[i].contains(localX, localY)) {
          return i;
        }
      }
      return -1;
    }

    @Override
    boolean onTouchEvent (View view, MotionEvent e) {
      switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN: {
          pressedIndex = buttonAt(e.getX(), e.getY());
          if (pressedIndex != -1) {
            invalidate();
            return true;
          }
          break;
        }
        case MotionEvent.ACTION_UP: {
          int index = pressedIndex;
          pressedIndex = -1;
          invalidate();
          if (index != -1 && buttonAt(e.getX(), e.getY()) == index) {
            onButtonClick(view, buttons[index], openParameters());
            return true;
          }
          break;
        }
        case MotionEvent.ACTION_CANCEL:
          pressedIndex = -1;
          invalidate();
          break;
        default:
          return pressedIndex != -1;
      }
      return false;
    }

    @Override
    boolean performLongPress (View view) {
      return false;
    }

    @Override
    void destroy () {
      for (TextWrapper label : labels) {
        label.performDestroy();
      }
    }
  }
}
