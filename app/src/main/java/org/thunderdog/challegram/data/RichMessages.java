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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import me.vkryl.core.StringUtils;
import tgx.td.Td;

public final class RichMessages {
  public static final int PREVIEW_MAX_LENGTH = 300;
  private static final String ELLIPSIS = "…";

  private static final Map<TdApi.RichMessage, TdApi.FormattedText> PREVIEW_CACHE = Collections.synchronizedMap(new WeakHashMap<>());
  private static final Map<TdApi.RichMessage, TdApi.FormattedText> FULL_TEXT_CACHE = Collections.synchronizedMap(new WeakHashMap<>());

  private RichMessages () { }

  public static TdApi.FormattedText previewText (@NonNull TdApi.RichMessage richMessage) {
    TdApi.FormattedText cached = PREVIEW_CACHE.get(richMessage);
    if (cached == null) {
      Flattener flattener = new Flattener(PREVIEW_MAX_LENGTH, false);
      flattener.blocks(richMessage.blocks);
      cached = flattener.build(!richMessage.isFull);
      PREVIEW_CACHE.put(richMessage, cached);
    }
    return cached;
  }

  public static List<RichMessageItem> items (@NonNull TdApi.RichMessage richMessage) {
    Flattener flattener = new Flattener(Integer.MAX_VALUE, true, richMessage.isRtl);
    flattener.blocks(richMessage.blocks);
    return flattener.finish();
  }

  public static Map<String, TdApi.RichText> references (@NonNull TdApi.RichMessage richMessage) {
    Flattener flattener = new Flattener(Integer.MAX_VALUE, false);
    flattener.blocks(richMessage.blocks);
    return flattener.references();
  }

  public static TdApi.FormattedText fullText (@NonNull TdApi.RichMessage richMessage) {
    TdApi.FormattedText cached = FULL_TEXT_CACHE.get(richMessage);
    if (cached == null) {
      Flattener flattener = new Flattener(Integer.MAX_VALUE, false);
      flattener.blocks(richMessage.blocks);
      cached = flattener.build(false);
      FULL_TEXT_CACHE.put(richMessage, cached);
    }
    return cached;
  }

  public static TdApi.InlineKeyboardButton[][] collectButtonRows (@Nullable TdApi.PageBlock[] blocks) {
    List<TdApi.InlineKeyboardButton[]> rows = new ArrayList<>();
    collectButtonRows(blocks, rows);
    return rows.toArray(new TdApi.InlineKeyboardButton[0][]);
  }

  private static void collectButtonRows (@Nullable TdApi.PageBlock[] blocks, List<TdApi.InlineKeyboardButton[]> out) {
    if (blocks == null) {
      return;
    }
    for (TdApi.PageBlock block : blocks) {
      switch (block.getConstructor()) {
        case TdApi.PageBlockButtonRow.CONSTRUCTOR: {
          TdApi.InlineButton[] buttons = ((TdApi.PageBlockButtonRow) block).buttons;
          TdApi.InlineKeyboardButton[] row = new TdApi.InlineKeyboardButton[buttons.length];
          for (int i = 0; i < buttons.length; i++) {
            row[i] = new TdApi.InlineKeyboardButton(plainText(buttons[i].text), 0, buttons[i].style, buttons[i].type);
          }
          if (row.length > 0) {
            out.add(row);
          }
          break;
        }
        case TdApi.PageBlockBlockQuote.CONSTRUCTOR:
          collectButtonRows(((TdApi.PageBlockBlockQuote) block).blocks, out);
          break;
        case TdApi.PageBlockDetails.CONSTRUCTOR:
          collectButtonRows(((TdApi.PageBlockDetails) block).blocks, out);
          break;
        case TdApi.PageBlockList.CONSTRUCTOR:
          for (TdApi.PageBlockListItem item : ((TdApi.PageBlockList) block).items) {
            collectButtonRows(item.blocks, out);
          }
          break;
        default:
          break;
      }
    }
  }

  public static TdApi.FormattedText toFormattedText (@NonNull TdApi.RichText richText) {
    Flattener flattener = new Flattener(Integer.MAX_VALUE, false);
    flattener.richText(richText);
    return flattener.build(false);
  }

  public static String plainText (@Nullable TdApi.RichText richText) {
    return toFormattedText(richText).text;
  }

  public static String plainText (@NonNull TdApi.RichMessage richMessage) {
    return fullText(richMessage).text;
  }

  @Nullable
  public static TdApi.FormattedText textOrCaption (@Nullable TdApi.MessageContent content) {
    if (content != null && content.getConstructor() == TdApi.MessageRichMessage.CONSTRUCTOR) {
      return fullText(((TdApi.MessageRichMessage) content).message);
    }
    return Td.textOrCaption(content);
  }

  @Nullable
  public static TdApi.FormattedText previewTextOrCaption (@Nullable TdApi.MessageContent content) {
    if (content != null && content.getConstructor() == TdApi.MessageRichMessage.CONSTRUCTOR) {
      return previewText(((TdApi.MessageRichMessage) content).message);
    }
    return Td.textOrCaption(content);
  }

  @Nullable
  public static TdApi.PageBlockPhoto findFirstPhoto (@Nullable TdApi.PageBlock[] blocks) {
    if (blocks == null) {
      return null;
    }
    for (TdApi.PageBlock block : blocks) {
      TdApi.PageBlockPhoto photo = findFirstPhoto(block);
      if (photo != null) {
        return photo;
      }
    }
    return null;
  }

  @Nullable
  private static TdApi.PageBlockPhoto findFirstPhoto (@Nullable TdApi.PageBlock block) {
    if (block == null) {
      return null;
    }
    switch (block.getConstructor()) {
      case TdApi.PageBlockPhoto.CONSTRUCTOR: {
        TdApi.PageBlockPhoto photo = (TdApi.PageBlockPhoto) block;
        return photo.photo != null ? photo : null;
      }
      case TdApi.PageBlockCover.CONSTRUCTOR:
        return findFirstPhoto(((TdApi.PageBlockCover) block).cover);
      case TdApi.PageBlockCollage.CONSTRUCTOR:
        return findFirstPhoto(((TdApi.PageBlockCollage) block).blocks);
      case TdApi.PageBlockSlideshow.CONSTRUCTOR:
        return findFirstPhoto(((TdApi.PageBlockSlideshow) block).blocks);
      case TdApi.PageBlockBlockQuote.CONSTRUCTOR:
        return findFirstPhoto(((TdApi.PageBlockBlockQuote) block).blocks);
      case TdApi.PageBlockEmbeddedPost.CONSTRUCTOR:
        return findFirstPhoto(((TdApi.PageBlockEmbeddedPost) block).blocks);
      case TdApi.PageBlockDetails.CONSTRUCTOR:
        return findFirstPhoto(((TdApi.PageBlockDetails) block).blocks);
      case TdApi.PageBlockList.CONSTRUCTOR: {
        for (TdApi.PageBlockListItem item : ((TdApi.PageBlockList) block).items) {
          TdApi.PageBlockPhoto photo = findFirstPhoto(item.blocks);
          if (photo != null) {
            return photo;
          }
        }
        return null;
      }
      default:
        return null;
    }
  }

  public static final int MIN_HEADING_LEVEL = 1;
  public static final int MAX_HEADING_LEVEL = 6;
  private static final int TITLE_LEVEL = 1;
  private static final int HEADER_LEVEL = 2;
  private static final int SUBHEADER_LEVEL = 3;
  private static final int SUBTITLE_LEVEL = 3;

  private static final String MAP_URL_PREFIX = "https://maps.google.com/?q=";
  private static final String SHIFT_SOURCE ="0123456789+-=()";
  private static final String SUPERSCRIPT = "\u2070\u00B9\u00B2\u00B3\u2074\u2075\u2076\u2077\u2078\u2079\u207A\u207B\u207C\u207D\u207E";
  private static final String SUBSCRIPT = "\u2080\u2081\u2082\u2083\u2084\u2085\u2086\u2087\u2088\u2089\u208A\u208B\u208C\u208D\u208E";
  private static final String DIVIDER = "\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500";

  @Nullable
  public static TdApi.FormattedText captionOf (@Nullable TdApi.PageBlock block) {
    TdApi.PageBlockCaption caption = null;
    if (block != null) {
      switch (block.getConstructor()) {
        case TdApi.PageBlockPhoto.CONSTRUCTOR:
          caption = ((TdApi.PageBlockPhoto) block).caption;
          break;
        case TdApi.PageBlockVideo.CONSTRUCTOR:
          caption = ((TdApi.PageBlockVideo) block).caption;
          break;
        case TdApi.PageBlockAnimation.CONSTRUCTOR:
          caption = ((TdApi.PageBlockAnimation) block).caption;
          break;
        default:
          break;
      }
    }
    if (caption == null) {
      return null;
    }
    Flattener flattener = new Flattener(Integer.MAX_VALUE, false);
    flattener.caption(caption);
    TdApi.FormattedText text = flattener.build(false);
    return text.text.isEmpty() ? null : text;
  }

  public static boolean isVisualMedia (@Nullable TdApi.PageBlock block) {
    if (block == null) {
      return false;
    }
    switch (block.getConstructor()) {
      case TdApi.PageBlockPhoto.CONSTRUCTOR:
        return ((TdApi.PageBlockPhoto) block).photo != null;
      case TdApi.PageBlockVideo.CONSTRUCTOR:
        return ((TdApi.PageBlockVideo) block).video != null;
      case TdApi.PageBlockAnimation.CONSTRUCTOR:
        return ((TdApi.PageBlockAnimation) block).animation != null;
      default:
        return false;
    }
  }

  private interface Content {
    void append ();
  }

  private static final class Flattener {
    private static final Comparator<TdApi.TextEntity> ENTITY_ORDER = (a, b) ->
      a.offset != b.offset ? Integer.compare(a.offset, b.offset) : Integer.compare(b.length, a.length);

    private final StringBuilder text = new StringBuilder();
    private final List<TdApi.TextEntity> entities = new ArrayList<>();
    private final Map<String, TdApi.RichText> references = new HashMap<>();
    private final List<String> pendingAnchors = new ArrayList<>();
    private final int limit;
    private final List<RichMessageItem> items;
    private final boolean rtl;

    private int formulaCount;
    private int buttonCount;
    private int diffCount;
    private int anchorLinkCount;
    private int referenceLinkCount;
    private boolean truncated;
    private boolean continuesLine;
    private int quoteDepth;
    private int listDepth;
    private int detailsDepth;
    private int atomicDepth;

    Flattener (int limit, boolean splitIntoItems) {
      this(limit, splitIntoItems, false);
    }

    Flattener (int limit, boolean splitIntoItems, boolean rtl) {
      this.limit = limit;
      this.items = splitIntoItems ? new ArrayList<>() : null;
      this.rtl = rtl;
    }

    List<RichMessageItem> finish () {
      flushText();
      return items;
    }

    Map<String, TdApi.RichText> references () {
      return references;
    }

    private void emit (RichMessageItem item) {
      if (!pendingAnchors.isEmpty()) {
        item.setAnchorNames(pendingAnchors.toArray(new String[0]));
        pendingAnchors.clear();
      }
      items.add(item);
    }

    private TdApi.FormattedText formatted (@Nullable TdApi.RichText richText) {
      Flattener flattener = new Flattener(Integer.MAX_VALUE, false, rtl);
      flattener.richText(richText);
      return flattener.build(false);
    }

    private boolean requiresRichRendering (@Nullable TdApi.RichText richText) {
      Flattener probe = new Flattener(Integer.MAX_VALUE, false);
      probe.richText(richText);
      return probe.formulaCount > 0 || probe.buttonCount > 0 || probe.diffCount > 0 || probe.anchorLinkCount > 0 || probe.referenceLinkCount > 0;
    }

    private boolean canSplit () {
      return items != null && quoteDepth == 0 && listDepth == 0 && detailsDepth == 0 && atomicDepth == 0;
    }

    private void flushText () {
      flushText(RichMessageItem.Style.BODY);
    }

    private void styled (RichMessageItem.Style style, @Nullable TdApi.RichText richText) {
      if (Td.isEmpty(richText)) {
        return;
      }
      flushText();
      if (style == RichMessageItem.Style.CREDIT) {
        wrap(new TdApi.TextEntityTypeBold(), () -> richText(richText));
      } else {
        richText(richText);
      }
      flushText(style);
    }

    private void flushText (RichMessageItem.Style style) {
      if (items == null) {
        return;
      }
      TdApi.FormattedText snapshot = takeText();
      if (!snapshot.text.isEmpty()) {
        emit(new RichMessageItem.Text(snapshot, style));
      }
    }

    private TdApi.FormattedText takeText () {
      TdApi.FormattedText snapshot = build(false);
      text.setLength(0);
      entities.clear();
      continuesLine = false;
      return snapshot;
    }

    private void heading (int level, @Nullable TdApi.RichText richText) {
      if (!canSplit()) {
        line(new TdApi.TextEntityTypeBold(), () -> richText(richText));
        return;
      }
      if (Td.isEmpty(richText)) {
        return;
      }
      flushText();
      wrap(new TdApi.TextEntityTypeBold(), () -> richText(richText));
      TdApi.FormattedText snapshot = takeText();
      emit(new RichMessageItem.Text(snapshot, RichMessageItem.Style.HEADING, level));
    }

    private void quoteCard (Content body, @Nullable TdApi.RichText credit) {
      quoteCard(body, credit, false);
    }

    private void quoteCard (Content body, @Nullable TdApi.RichText credit, boolean isExpandable) {
      flushText();
      quoteDepth++;
      body.append();
      quoteDepth--;
      TdApi.FormattedText bodyText = takeText();
      TdApi.FormattedText creditText = null;
      if (!Td.isEmpty(credit)) {
        wrap(new TdApi.TextEntityTypeBold(), () -> richText(credit));
        creditText = takeText();
      }
      if (!bodyText.text.isEmpty()) {
        emit(isExpandable ? new RichMessageItem.ExpandableQuote(bodyText, creditText) : new RichMessageItem.Quote(bodyText, creditText));
      }
    }

    private void addMedia (List<TdApi.PageBlock> blocks) {
      flushText();
      if (blocks.isEmpty()) {
        return;
      }
      int last = items.size() - 1;
      if (last >= 0 && items.get(last) instanceof RichMessageItem.Media) {
        ((RichMessageItem.Media) items.get(last)).blocks.addAll(blocks);
        if (!pendingAnchors.isEmpty()) {
          items.get(last).setAnchorNames(pendingAnchors.toArray(new String[0]));
          pendingAnchors.clear();
        }
      } else {
        emit(new RichMessageItem.Media(blocks));
      }
    }

    private void addItem (RichMessageItem item) {
      flushText();
      emit(item);
    }

    TdApi.FormattedText build (boolean forceEllipsis) {
      if ((truncated || forceEllipsis) && text.length() > 0) {
        trimTrailingNewLines();
        text.append(ELLIPSIS);
      } else {
        trimTrailingNewLines();
      }
      final int length = text.length();
      List<TdApi.TextEntity> result = new ArrayList<>(entities.size());
      for (TdApi.TextEntity entity : entities) {
        if (entity.offset < length) {
          entity.length = Math.min(entity.length, length - entity.offset);
          result.add(entity);
        }
      }
      Collections.reverse(result);
      Collections.sort(result, ENTITY_ORDER);
      return new TdApi.FormattedText(text.toString(), result.toArray(new TdApi.TextEntity[0]));
    }

    private void trimTrailingNewLines () {
      int end = text.length();
      while (end > 0 && text.charAt(end - 1) == '\n') {
        end--;
      }
      text.setLength(end);
    }

    private void append (String value) {
      if (value == null || value.isEmpty() || truncated) {
        return;
      }
      int remaining = limit - text.length();
      if (remaining <= 0) {
        truncated = true;
        return;
      }
      if (value.length() > remaining) {
        int end = remaining;
        if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))) {
          end--;
        }
        text.append(value, 0, end);
        truncated = true;
      } else {
        text.append(value);
      }
      continuesLine = false;
    }

    private void newLine () {
      if (truncated) {
        return;
      }
      if (continuesLine) {
        continuesLine = false;
        return;
      }
      if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') {
        text.append('\n');
      }
    }

    private void entity (int start, TdApi.TextEntityType type) {
      int end = text.length();
      if (end > start && atomicDepth == 0) {
        entities.add(new TdApi.TextEntity(start, end - start, type));
      }
    }

    private void wrap (TdApi.TextEntityType type, Content content) {
      int start = text.length();
      content.append();
      entity(start, type);
    }

    private void atomic (TdApi.TextEntityType type, Content content) {
      int start = text.length();
      atomicDepth++;
      content.append();
      atomicDepth--;
      entity(start, type);
    }

    private void line (@Nullable TdApi.TextEntityType type, Content content) {
      newLine();
      if (truncated) {
        return;
      }
      if (type != null) {
        wrap(type, content);
      } else {
        content.append();
      }
    }

    void richText (@Nullable TdApi.RichText richText) {
      if (richText == null || truncated) {
        return;
      }
      switch (richText.getConstructor()) {
        case TdApi.RichTextPlain.CONSTRUCTOR:
          append(((TdApi.RichTextPlain) richText).text);
          break;
        case TdApi.RichTexts.CONSTRUCTOR:
          for (TdApi.RichText child : ((TdApi.RichTexts) richText).texts) {
            richText(child);
          }
          break;
        case TdApi.RichTextBold.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextBold) richText).text;
          wrap(new TdApi.TextEntityTypeBold(), () -> richText(child));
          break;
        }
        case TdApi.RichTextItalic.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextItalic) richText).text;
          wrap(new TdApi.TextEntityTypeItalic(), () -> richText(child));
          break;
        }
        case TdApi.RichTextUnderline.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextUnderline) richText).text;
          wrap(new TdApi.TextEntityTypeUnderline(), () -> richText(child));
          break;
        }
        case TdApi.RichTextStrikethrough.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextStrikethrough) richText).text;
          wrap(new TdApi.TextEntityTypeStrikethrough(), () -> richText(child));
          break;
        }
        case TdApi.RichTextSpoiler.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextSpoiler) richText).text;
          wrap(new TdApi.TextEntityTypeSpoiler(), () -> richText(child));
          break;
        }
        case TdApi.RichTextFixed.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextFixed) richText).text;
          atomic(new TdApi.TextEntityTypeCode(), () -> richText(child));
          break;
        }
        case TdApi.RichTextUrl.CONSTRUCTOR: {
          TdApi.RichTextUrl url = (TdApi.RichTextUrl) richText;
          atomic(new TdApi.TextEntityTypeTextUrl(url.url), () -> richText(url.text));
          break;
        }
        case TdApi.RichTextEmailAddress.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextEmailAddress) richText).text;
          atomic(new TdApi.TextEntityTypeEmailAddress(), () -> richText(child));
          break;
        }
        case TdApi.RichTextPhoneNumber.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextPhoneNumber) richText).text;
          atomic(new TdApi.TextEntityTypePhoneNumber(), () -> richText(child));
          break;
        }
        case TdApi.RichTextTonAddress.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextTonAddress) richText).text;
          atomic(new TdApi.TextEntityTypeTonAddress(), () -> richText(child));
          break;
        }
        case TdApi.RichTextMention.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextMention) richText).text;
          atomic(new TdApi.TextEntityTypeMention(), () -> richText(child));
          break;
        }
        case TdApi.RichTextMentionName.CONSTRUCTOR: {
          TdApi.RichTextMentionName mention = (TdApi.RichTextMentionName) richText;
          atomic(new TdApi.TextEntityTypeMentionName(mention.userId), () -> richText(mention.text));
          break;
        }
        case TdApi.RichTextHashtag.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextHashtag) richText).text;
          atomic(new TdApi.TextEntityTypeHashtag(), () -> richText(child));
          break;
        }
        case TdApi.RichTextCashtag.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextCashtag) richText).text;
          atomic(new TdApi.TextEntityTypeCashtag(), () -> richText(child));
          break;
        }
        case TdApi.RichTextBotCommand.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextBotCommand) richText).text;
          atomic(new TdApi.TextEntityTypeBotCommand(), () -> richText(child));
          break;
        }
        case TdApi.RichTextBankCardNumber.CONSTRUCTOR: {
          TdApi.RichText child = ((TdApi.RichTextBankCardNumber) richText).text;
          atomic(new TdApi.TextEntityTypeBankCardNumber(), () -> richText(child));
          break;
        }
        case TdApi.RichTextCustomEmoji.CONSTRUCTOR: {
          TdApi.RichTextCustomEmoji customEmoji = (TdApi.RichTextCustomEmoji) richText;
          atomic(new TdApi.TextEntityTypeCustomEmoji(customEmoji.customEmojiId), () -> append(customEmoji.alternativeText));
          break;
        }
        case TdApi.RichTextMathematicalExpression.CONSTRUCTOR: {
          String expression = ((TdApi.RichTextMathematicalExpression) richText).expression;
          formulaCount++;
          atomic(new TdApi.TextEntityTypeCode(), () -> append(expression));
          break;
        }
        case TdApi.RichTextMarked.CONSTRUCTOR:
          richText(((TdApi.RichTextMarked) richText).text);
          break;
        case TdApi.RichTextSubscript.CONSTRUCTOR:
          shifted(((TdApi.RichTextSubscript) richText).text, SUBSCRIPT);
          break;
        case TdApi.RichTextSuperscript.CONSTRUCTOR:
          shifted(((TdApi.RichTextSuperscript) richText).text, SUPERSCRIPT);
          break;
        case TdApi.RichTextDateTime.CONSTRUCTOR: {
          TdApi.RichTextDateTime dateTime = (TdApi.RichTextDateTime) richText;
          if (dateTime.formattingType != null) {
            atomic(new TdApi.TextEntityTypeDateTime(dateTime.unixTime, dateTime.formattingType), () -> richText(dateTime.text));
          } else {
            richText(dateTime.text);
          }
          break;
        }
        case TdApi.RichTextButton.CONSTRUCTOR:
          buttonCount++;
          richText(((TdApi.RichTextButton) richText).button.text);
          break;
        case TdApi.RichTextDiff.CONSTRUCTOR:
          diffCount++;
          richText(((TdApi.RichTextDiff) richText).text);
          break;
        case TdApi.RichTextReference.CONSTRUCTOR: {
          TdApi.RichTextReference reference = (TdApi.RichTextReference) richText;
          if (!StringUtils.isEmpty(reference.name)) {
            references.put(reference.name, reference.text);
          }
          richText(reference.text);
          break;
        }
        case TdApi.RichTextReferenceLink.CONSTRUCTOR:
          referenceLinkCount++;
          richText(((TdApi.RichTextReferenceLink) richText).text);
          break;
        case TdApi.RichTextAnchorLink.CONSTRUCTOR:
          anchorLinkCount++;
          richText(((TdApi.RichTextAnchorLink) richText).text);
          break;
        case TdApi.RichTextAnchor.CONSTRUCTOR:
        case TdApi.RichTextIcon.CONSTRUCTOR:
          break;
        default:
          Td.assertRichText_801eae96();
          break;
      }
    }

    private void shifted (TdApi.RichText richText, String map) {
      Flattener inner = new Flattener(Integer.MAX_VALUE, false);
      inner.richText(richText);
      String source = inner.text.toString();
      StringBuilder b = new StringBuilder(source.length());
      for (int i = 0; i < source.length(); i++) {
        char c = source.charAt(i);
        int index = SHIFT_SOURCE.indexOf(c);
        b.append(index >= 0 ? map.charAt(index) : c);
      }
      append(b.toString());
    }

    void blocks (@Nullable TdApi.PageBlock[] blocks) {
      if (blocks == null) {
        return;
      }
      for (TdApi.PageBlock block : blocks) {
        if (truncated) {
          return;
        }
        block(block);
      }
    }

    private void caption (@Nullable TdApi.PageBlockCaption caption) {
      if (caption == null) {
        return;
      }
      if (canSplit()) {
        styled(RichMessageItem.Style.CAPTION, caption.text);
        styled(RichMessageItem.Style.CREDIT, caption.credit);
        return;
      }
      if (!Td.isEmpty(caption.text)) {
        line(null, () -> richText(caption.text));
      }
      if (!Td.isEmpty(caption.credit)) {
        line(new TdApi.TextEntityTypeItalic(), () -> richText(caption.credit));
      }
    }

    private void mediaBlock (TdApi.PageBlock block, boolean hasContent, @Nullable TdApi.PageBlockCaption caption, String placeholder) {
      if (hasContent && canSplit()) {
        addMedia(Collections.singletonList(block));
        caption(caption);
      } else {
        media(placeholder, caption);
      }
    }

    private void fileBlock (TdApi.PageBlock block, boolean hasContent, @Nullable TdApi.PageBlockCaption caption, String placeholder) {
      if (hasContent && canSplit()) {
        addItem(new RichMessageItem.File(block));
        caption(caption);
      } else {
        media(placeholder, caption);
      }
    }

    private void mediaGroup (TdApi.PageBlock[] group, boolean isSlideshow) {
      if (!canSplit()) {
        blocks(group);
        return;
      }
      List<TdApi.PageBlock> media = new ArrayList<>(group.length);
      for (TdApi.PageBlock block : group) {
        if (isVisualMedia(block)) {
          media.add(block);
        }
      }
      if (isSlideshow) {
        flushText();
        if (!media.isEmpty()) {
          emit(new RichMessageItem.Slideshow(media));
        }
      } else {
        addMedia(media);
      }
    }

    private void media (String placeholder, @Nullable TdApi.PageBlockCaption caption) {
      newLine();
      append(placeholder);
      if (caption != null && !Td.isEmpty(caption.text)) {
        append(" ");
        continuesLine = false;
        richText(caption.text);
        if (!Td.isEmpty(caption.credit)) {
          line(new TdApi.TextEntityTypeItalic(), () -> richText(caption.credit));
        }
      }
    }

    private void quote (TdApi.TextEntityType type, Content content) {
      newLine();
      if (truncated) {
        return;
      }
      if (quoteDepth > 0) {
        content.append();
        return;
      }
      quoteDepth++;
      int start = text.length();
      content.append();
      quoteDepth--;
      if (text.length() > start && text.charAt(text.length() - 1) == '\n') {
        text.setLength(text.length() - 1);
      }
      entity(start, type);
    }

    private void block (@Nullable TdApi.PageBlock block) {
      if (block == null) {
        return;
      }
      switch (block.getConstructor()) {
        case TdApi.PageBlockTitle.CONSTRUCTOR:
          heading(TITLE_LEVEL, ((TdApi.PageBlockTitle) block).title);
          break;
        case TdApi.PageBlockSubtitle.CONSTRUCTOR:
          heading(SUBTITLE_LEVEL, ((TdApi.PageBlockSubtitle) block).subtitle);
          break;
        case TdApi.PageBlockHeader.CONSTRUCTOR:
          heading(HEADER_LEVEL, ((TdApi.PageBlockHeader) block).header);
          break;
        case TdApi.PageBlockSubheader.CONSTRUCTOR:
          heading(SUBHEADER_LEVEL, ((TdApi.PageBlockSubheader) block).subheader);
          break;
        case TdApi.PageBlockSectionHeading.CONSTRUCTOR: {
          TdApi.PageBlockSectionHeading sectionHeading = (TdApi.PageBlockSectionHeading) block;
          heading(Math.max(MIN_HEADING_LEVEL, Math.min(MAX_HEADING_LEVEL, sectionHeading.size)), sectionHeading.text);
          break;
        }
        case TdApi.PageBlockKicker.CONSTRUCTOR:
          line(new TdApi.TextEntityTypeBold(), () -> richText(((TdApi.PageBlockKicker) block).kicker));
          break;
        case TdApi.PageBlockAuthorDate.CONSTRUCTOR:
          line(null, () -> richText(((TdApi.PageBlockAuthorDate) block).author));
          break;
        case TdApi.PageBlockParagraph.CONSTRUCTOR: {
          TdApi.RichText paragraph = ((TdApi.PageBlockParagraph) block).text;
          if (canSplit() && requiresRichRendering(paragraph)) {
            addItem(new RichMessageItem.Rich(paragraph));
          } else {
            line(null, () -> richText(paragraph));
          }
          break;
        }
        case TdApi.PageBlockFooter.CONSTRUCTOR:
          line(null, () -> richText(((TdApi.PageBlockFooter) block).footer));
          break;
        case TdApi.PageBlockThinking.CONSTRUCTOR:
          line(new TdApi.TextEntityTypeItalic(), () -> richText(((TdApi.PageBlockThinking) block).text));
          break;
        case TdApi.PageBlockPreformatted.CONSTRUCTOR: {
          TdApi.PageBlockPreformatted preformatted = (TdApi.PageBlockPreformatted) block;
          if (canSplit()) {
            String code = plainText(preformatted.text);
            if (!code.isEmpty()) {
              addItem(new RichMessageItem.Code(StringUtils.isEmpty(preformatted.language) ? "" : preformatted.language, code));
            }
            break;
          }
          TdApi.TextEntityType type = StringUtils.isEmpty(preformatted.language) ?
            new TdApi.TextEntityTypePre() :
            new TdApi.TextEntityTypePreCode(preformatted.language);
          newLine();
          atomic(type, () -> richText(preformatted.text));
          break;
        }
        case TdApi.PageBlockMathematicalExpression.CONSTRUCTOR: {
          String expression = ((TdApi.PageBlockMathematicalExpression) block).expression;
          if (canSplit() && !StringUtils.isEmpty(expression)) {
            addItem(new RichMessageItem.Formula(expression));
          } else {
            line(new TdApi.TextEntityTypeCode(), () -> append(expression));
          }
          break;
        }
        case TdApi.PageBlockList.CONSTRUCTOR:
          list((TdApi.PageBlockList) block);
          break;
        case TdApi.PageBlockBlockQuote.CONSTRUCTOR: {
          TdApi.PageBlockBlockQuote blockQuote = (TdApi.PageBlockBlockQuote) block;
          if (canSplit() && !Td.isEmpty(blockQuote.credit)) {
            quoteCard(() -> blocks(blockQuote.blocks), blockQuote.credit);
            break;
          }
          final boolean separateCredit = canSplit();
          quote(new TdApi.TextEntityTypeBlockQuote(), () -> {
            blocks(blockQuote.blocks);
            if (!separateCredit && !Td.isEmpty(blockQuote.credit)) {
              line(null, () -> richText(blockQuote.credit));
            }
          });
          break;
        }
        case TdApi.PageBlockExpandableBlockQuote.CONSTRUCTOR: {
          TdApi.PageBlockExpandableBlockQuote expandableQuote = (TdApi.PageBlockExpandableBlockQuote) block;
          if (canSplit()) {
            quoteCard(() -> blocks(expandableQuote.blocks), expandableQuote.credit, true);
            break;
          }
          quote(new TdApi.TextEntityTypeExpandableBlockQuote(), () -> {
            blocks(expandableQuote.blocks);
            if (!Td.isEmpty(expandableQuote.credit)) {
              line(null, () -> richText(expandableQuote.credit));
            }
          });
          break;
        }
        case TdApi.PageBlockPullQuote.CONSTRUCTOR: {
          TdApi.PageBlockPullQuote pullQuote = (TdApi.PageBlockPullQuote) block;
          if (canSplit()) {
            quoteCard(() -> wrap(new TdApi.TextEntityTypeItalic(), () -> richText(pullQuote.text)), pullQuote.credit);
            break;
          }
          quote(new TdApi.TextEntityTypeBlockQuote(), () -> {
            line(new TdApi.TextEntityTypeItalic(), () -> richText(pullQuote.text));
            if (!Td.isEmpty(pullQuote.credit)) {
              line(null, () -> richText(pullQuote.credit));
            }
          });
          break;
        }
        case TdApi.PageBlockDetails.CONSTRUCTOR: {
          TdApi.PageBlockDetails details = (TdApi.PageBlockDetails) block;
          if (canSplit()) {
            flushText();
            emit(new RichMessageItem.Details(details.header, details.blocks, details.isOpen));
            break;
          }
          line(new TdApi.TextEntityTypeBold(), () -> richText(details.header));
          if (details.blocks.length > 0) {
            detailsDepth++;
            quote(new TdApi.TextEntityTypeExpandableBlockQuote(), () -> blocks(details.blocks));
            detailsDepth--;
          }
          break;
        }
        case TdApi.PageBlockTable.CONSTRUCTOR:
          table((TdApi.PageBlockTable) block);
          break;
        case TdApi.PageBlockCover.CONSTRUCTOR:
          block(((TdApi.PageBlockCover) block).cover);
          break;
        case TdApi.PageBlockAnimation.CONSTRUCTOR: {
          TdApi.PageBlockAnimation animation = (TdApi.PageBlockAnimation) block;
          mediaBlock(animation, animation.animation != null, animation.caption, "\uD83C\uDF9E");
          break;
        }
        case TdApi.PageBlockAudio.CONSTRUCTOR: {
          TdApi.PageBlockAudio audio = (TdApi.PageBlockAudio) block;
          fileBlock(audio, audio.audio != null, audio.caption, "\uD83C\uDFB5");
          break;
        }
        case TdApi.PageBlockDocument.CONSTRUCTOR: {
          TdApi.PageBlockDocument document = (TdApi.PageBlockDocument) block;
          fileBlock(document, document.document != null, document.caption, "\uD83D\uDCC4");
          break;
        }
        case TdApi.PageBlockPhoto.CONSTRUCTOR: {
          TdApi.PageBlockPhoto photo = (TdApi.PageBlockPhoto) block;
          mediaBlock(photo, photo.photo != null, photo.caption, "\uD83D\uDDBC");
          break;
        }
        case TdApi.PageBlockVideo.CONSTRUCTOR: {
          TdApi.PageBlockVideo video = (TdApi.PageBlockVideo) block;
          mediaBlock(video, video.video != null, video.caption, "\uD83C\uDFAC");
          break;
        }
        case TdApi.PageBlockVoiceNote.CONSTRUCTOR: {
          TdApi.PageBlockVoiceNote voiceNote = (TdApi.PageBlockVoiceNote) block;
          fileBlock(voiceNote, voiceNote.voiceNote != null, voiceNote.caption, "\uD83C\uDFA4");
          break;
        }
        case TdApi.PageBlockMap.CONSTRUCTOR: {
          TdApi.PageBlockMap map = (TdApi.PageBlockMap) block;
          if (map.location != null && canSplit()) {
            addItem(new RichMessageItem.Map(map));
          } else if (map.location != null) {
            String url = MAP_URL_PREFIX + map.location.latitude + "," + map.location.longitude;
            newLine();
            atomic(new TdApi.TextEntityTypeTextUrl(url), () -> append("\uD83D\uDCCD " + map.location.latitude + ", " + map.location.longitude));
          }
          caption(map.caption);
          break;
        }
        case TdApi.PageBlockEmbedded.CONSTRUCTOR:
          caption(((TdApi.PageBlockEmbedded) block).caption);
          break;
        case TdApi.PageBlockCollage.CONSTRUCTOR: {
          TdApi.PageBlockCollage collage = (TdApi.PageBlockCollage) block;
          mediaGroup(collage.blocks, false);
          caption(collage.caption);
          break;
        }
        case TdApi.PageBlockSlideshow.CONSTRUCTOR: {
          TdApi.PageBlockSlideshow slideshow = (TdApi.PageBlockSlideshow) block;
          mediaGroup(slideshow.blocks, true);
          caption(slideshow.caption);
          break;
        }
        case TdApi.PageBlockEmbeddedPost.CONSTRUCTOR: {
          TdApi.PageBlockEmbeddedPost post = (TdApi.PageBlockEmbeddedPost) block;
          line(new TdApi.TextEntityTypeBold(), () -> append(post.author));
          blocks(post.blocks);
          caption(post.caption);
          break;
        }
        case TdApi.PageBlockChatLink.CONSTRUCTOR:
          line(new TdApi.TextEntityTypeBold(), () -> append(((TdApi.PageBlockChatLink) block).title));
          break;
        case TdApi.PageBlockRelatedArticles.CONSTRUCTOR: {
          TdApi.PageBlockRelatedArticles related = (TdApi.PageBlockRelatedArticles) block;
          if (!Td.isEmpty(related.header)) {
            line(new TdApi.TextEntityTypeBold(), () -> richText(related.header));
          }
          for (TdApi.PageBlockRelatedArticle article : related.articles) {
            if (!StringUtils.isEmpty(article.title)) {
              line(null, () -> append(article.title));
            }
          }
          break;
        }
        case TdApi.PageBlockDivider.CONSTRUCTOR:
          if (canSplit()) {
            addItem(new RichMessageItem.Divider());
          } else {
            line(null, () -> append(DIVIDER));
          }
          break;
        case TdApi.PageBlockButtonRow.CONSTRUCTOR: {
          if (canSplit()) {
            addItem(new RichMessageItem.ButtonRow(((TdApi.PageBlockButtonRow) block).buttons));
          }
          break;
        }
        case TdApi.PageBlockAnchor.CONSTRUCTOR: {
          String name = ((TdApi.PageBlockAnchor) block).name;
          if (!StringUtils.isEmpty(name)) {
            if (items != null && quoteDepth == 0 && listDepth == 0 && detailsDepth == 0 && atomicDepth == 0) {
              flushText();
            }
            pendingAnchors.add(name);
          }
          break;
        }
        case TdApi.PageBlockUnsupported.CONSTRUCTOR:
          break;
        default:
          Td.assertPageBlock_4c80c997();
          break;
      }
    }

    private void list (TdApi.PageBlockList list) {
      listDepth++;
      boolean ordered = false;
      for (TdApi.PageBlockListItem item : list.items) {
        if (!StringUtils.isEmpty(item.type)) {
          ordered = true;
          break;
        }
      }
      int index = 1;
      for (int i = 0; i < list.items.length; i++) {
        TdApi.PageBlockListItem item = list.items[i];
        if (truncated) {
          break;
        }
        if (ordered && item.value > 0) {
          index = item.value;
        }
        newLine();
        if (rtl && items != null) {
          append("\u200F");
        }
        for (int j = 1; j < listDepth; j++) {
          append("  ");
        }
        append(listItemLabel(item, index, listDepth) + " ");
        continuesLine = true;
        blocks(item.blocks);
        continuesLine = false;
        if (ordered) {
          index++;
        }
      }
      listDepth--;
    }

    private static String listItemLabel (TdApi.PageBlockListItem item, int index, int depth) {
      if (item.hasCheckbox) {
        return item.isChecked ? "☑" : "☐";
      }
      if (!StringUtils.isEmpty(item.label)) {
        return item.label;
      }
      if (StringUtils.isEmpty(item.type)) {
        return "•◦▪".charAt(Math.max(0, depth - 1) % 3) + "";
      }
      switch (item.type) {
        case "a":
          return toLetters(index, true) + ".";
        case "A":
          return toLetters(index, false) + ".";
        case "i":
          return toRoman(index, true) + ".";
        case "I":
          return toRoman(index, false) + ".";
        default:
          return index + ".";
      }
    }

    private static String toLetters (int value, boolean lowercase) {
      StringBuilder sb = new StringBuilder();
      int v = value;
      while (v > 0) {
        int rem = (v - 1) % 26;
        sb.append((char) (rem + (lowercase ? 'a' : 'A')));
        v = (v - 1) / 26;
      }
      return sb.reverse().toString();
    }

    private static String toRoman (int value, boolean lowercase) {
      int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
      String[] symbols = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
      StringBuilder sb = new StringBuilder();
      int v = value;
      for (int i = 0; i < values.length && v > 0; i++) {
        while (v >= values[i]) {
          sb.append(symbols[i]);
          v -= values[i];
        }
      }
      return lowercase ? sb.toString().toLowerCase() : sb.toString();
    }

    private void table (TdApi.PageBlockTable table) {
      if (!Td.isEmpty(table.caption)) {
        line(null, () -> richText(table.caption));
      }
      if (canSplit()) {
        addItem(new RichMessageItem.Table(table));
        return;
      }
      for (TdApi.PageBlockTableCell[] row : table.cells) {
        if (truncated) {
          break;
        }
        newLine();
        boolean first = true;
        for (TdApi.PageBlockTableCell cell : row) {
          if (cell.text == null) {
            continue;
          }
          if (!first) {
            append(" | ");
          }
          first = false;
          if (cell.isHeader) {
            wrap(new TdApi.TextEntityTypeBold(), () -> richText(cell.text));
          } else {
            richText(cell.text);
          }
        }
      }
    }
  }
}
