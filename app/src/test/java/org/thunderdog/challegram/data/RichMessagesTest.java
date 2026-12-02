package org.thunderdog.challegram.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.drinkless.tdlib.TdApi;
import org.junit.Test;
import org.thunderdog.challegram.util.text.TextEntityCustom;

public class RichMessagesTest {
  private static TdApi.RichText plain (String text) {
    return new TdApi.RichTextPlain(text);
  }

  private static TdApi.PageBlock paragraph (String text) {
    return new TdApi.PageBlockParagraph(plain(text));
  }

  private static TdApi.PageBlockCaption caption (String text) {
    return new TdApi.PageBlockCaption(plain(text), plain(""));
  }

  private static TdApi.RichMessage message (boolean isFull, TdApi.PageBlock... blocks) {
    return new TdApi.RichMessage(blocks, false, isFull);
  }

  private static TdApi.Photo photo () {
    return new TdApi.Photo();
  }

  private static void assertEntity (TdApi.TextEntity entity, int offset, int length, int typeConstructor) {
    assertEquals(offset, entity.offset);
    assertEquals(length, entity.length);
    assertEquals(typeConstructor, entity.type.getConstructor());
  }

  @Test
  public void emptyMessageProducesEmptyText () {
    TdApi.FormattedText text = RichMessages.previewText(message(true));
    assertEquals("", text.text);
    assertEquals(0, text.entities.length);
  }

  @Test
  public void paragraphsAreSeparatedByNewLines () {
    TdApi.FormattedText text = RichMessages.fullText(message(true, paragraph("one"), paragraph("two")));
    assertEquals("one\ntwo", text.text);
    assertEquals(0, text.entities.length);
  }

  @Test
  public void headingsAreBold () {
    TdApi.FormattedText text = RichMessages.fullText(message(true,
      new TdApi.PageBlockSectionHeading(plain("Title"), 1),
      new TdApi.PageBlockTitle(plain("T2")),
      new TdApi.PageBlockHeader(plain("H")),
      new TdApi.PageBlockSubheader(plain("S")),
      new TdApi.PageBlockSubtitle(plain("ST")),
      new TdApi.PageBlockKicker(plain("K")),
      paragraph("body")
    ));
    assertEquals("Title\nT2\nH\nS\nST\nK\nbody", text.text);
    assertEquals(6, text.entities.length);
    assertEntity(text.entities[0], 0, 5, TdApi.TextEntityTypeBold.CONSTRUCTOR);
    assertEntity(text.entities[1], 6, 2, TdApi.TextEntityTypeBold.CONSTRUCTOR);
  }

  @Test
  public void inlineFormattingIsNestedAndSorted () {
    TdApi.RichText rich = new TdApi.RichTexts(new TdApi.RichText[] {
      plain("a "),
      new TdApi.RichTextBold(new TdApi.RichTextItalic(plain("bi"))),
      plain(" "),
      new TdApi.RichTextUrl(plain("link"), "https://example.com", false),
      plain(" "),
      new TdApi.RichTextCustomEmoji(42L, "😀"),
      plain(" "),
      new TdApi.RichTextFixed(new TdApi.RichTextBold(plain("code")))
    });
    TdApi.FormattedText text = RichMessages.fullText(message(true, new TdApi.PageBlockParagraph(rich)));
    assertEquals("a bi link 😀 code", text.text);

    TdApi.TextEntity[] entities = text.entities;
    assertEquals(5, entities.length);
    assertEntity(entities[0], 2, 2, TdApi.TextEntityTypeBold.CONSTRUCTOR);
    assertEntity(entities[1], 2, 2, TdApi.TextEntityTypeItalic.CONSTRUCTOR);
    assertEntity(entities[2], 5, 4, TdApi.TextEntityTypeTextUrl.CONSTRUCTOR);
    assertEquals("https://example.com", ((TdApi.TextEntityTypeTextUrl) entities[2].type).url);
    assertEntity(entities[3], 10, 2, TdApi.TextEntityTypeCustomEmoji.CONSTRUCTOR);
    assertEquals(42L, ((TdApi.TextEntityTypeCustomEmoji) entities[3].type).customEmojiId);
    assertEntity(entities[4], 13, 4, TdApi.TextEntityTypeCode.CONSTRUCTOR);
  }

  @Test
  public void richCustomEmojiEntityExposesItsMedia () {
    TextEntityCustom entity = new TextEntityCustom(null, null, "😀", 0, 2, 0, null)
      .setEmoji(new TdApi.RichTextCustomEmoji(42L, "😀"));

    assertTrue(entity.isCustomEmoji());
    assertTrue(entity.hasMedia());
    assertEquals(42L, entity.getCustomEmojiId());
  }

  @Test
  public void mentionsAndAutomaticEntitiesKeepTheirTypes () {
    TdApi.RichText rich = new TdApi.RichTexts(new TdApi.RichText[] {
      new TdApi.RichTextMention(plain("@u"), "u"), plain(" "),
      new TdApi.RichTextMentionName(plain("N"), 7L), plain(" "),
      new TdApi.RichTextHashtag(plain("#h"), "h"), plain(" "),
      new TdApi.RichTextCashtag(plain("$C"), "C"), plain(" "),
      new TdApi.RichTextBotCommand(plain("/c"), "/c"), plain(" "),
      new TdApi.RichTextEmailAddress(plain("e@x"), "e@x"), plain(" "),
      new TdApi.RichTextPhoneNumber(plain("+1"), "+1"), plain(" "),
      new TdApi.RichTextBankCardNumber(plain("4242"), "4242"), plain(" "),
      new TdApi.RichTextUnderline(plain("u")), plain(" "),
      new TdApi.RichTextStrikethrough(plain("s")), plain(" "),
      new TdApi.RichTextSpoiler(plain("sp"))
    });
    TdApi.FormattedText text = RichMessages.fullText(message(true, new TdApi.PageBlockParagraph(rich)));
    int[] expected = {
      TdApi.TextEntityTypeMention.CONSTRUCTOR,
      TdApi.TextEntityTypeMentionName.CONSTRUCTOR,
      TdApi.TextEntityTypeHashtag.CONSTRUCTOR,
      TdApi.TextEntityTypeCashtag.CONSTRUCTOR,
      TdApi.TextEntityTypeBotCommand.CONSTRUCTOR,
      TdApi.TextEntityTypeEmailAddress.CONSTRUCTOR,
      TdApi.TextEntityTypePhoneNumber.CONSTRUCTOR,
      TdApi.TextEntityTypeBankCardNumber.CONSTRUCTOR,
      TdApi.TextEntityTypeUnderline.CONSTRUCTOR,
      TdApi.TextEntityTypeStrikethrough.CONSTRUCTOR,
      TdApi.TextEntityTypeSpoiler.CONSTRUCTOR
    };
    assertEquals(expected.length, text.entities.length);
    for (int i = 0; i < expected.length; i++) {
      assertEquals(expected[i], text.entities[i].type.getConstructor());
    }
  }

  @Test
  public void formattingInsideAtomicEntitiesIsDropped () {
    TdApi.RichText rich = new TdApi.RichTextUrl(new TdApi.RichTextBold(plain("bold link")), "https://example.com", false);
    TdApi.FormattedText text = RichMessages.fullText(message(true, new TdApi.PageBlockParagraph(rich)));
    assertEquals(1, text.entities.length);
    assertEntity(text.entities[0], 0, 9, TdApi.TextEntityTypeTextUrl.CONSTRUCTOR);
  }

  @Test
  public void transparentRichTextsKeepOnlyContent () {
    TdApi.RichText rich = new TdApi.RichTexts(new TdApi.RichText[] {
      new TdApi.RichTextMarked(plain("m")),
      new TdApi.RichTextSubscript(plain("2")),
      new TdApi.RichTextSuperscript(plain("3")),
      new TdApi.RichTextDateTime(plain("d"), 0, null),
      new TdApi.RichTextButton(new TdApi.InlineButton(plain("b"), null, null)),
      new TdApi.RichTextDiff(plain("n"), plain("old")),
      new TdApi.RichTextReference("r", plain("R")),
      new TdApi.RichTextReferenceLink(plain("l"), "r", "url"),
      new TdApi.RichTextAnchorLink(plain("a"), "n", "url"),
      new TdApi.RichTextAnchor("anchor"),
      new TdApi.RichTextMathematicalExpression("x^2")
    });
    TdApi.FormattedText text = RichMessages.fullText(message(true, new TdApi.PageBlockParagraph(rich)));
    assertEquals("m\u2082\u00B3dbnRlax^2", text.text);
    assertEquals(1, text.entities.length);
    assertEntity(text.entities[0], 9, 3, TdApi.TextEntityTypeCode.CONSTRUCTOR);
  }

  @Test
  public void preformattedBlocksUseLanguageWhenPresent () {
    TdApi.FormattedText withLanguage = RichMessages.fullText(message(true,
      new TdApi.PageBlockPreformatted(new TdApi.RichTextBold(plain("int x;")), "c")));
    assertEquals("int x;", withLanguage.text);
    assertEquals(1, withLanguage.entities.length);
    assertEntity(withLanguage.entities[0], 0, 6, TdApi.TextEntityTypePreCode.CONSTRUCTOR);
    assertEquals("c", ((TdApi.TextEntityTypePreCode) withLanguage.entities[0].type).language);

    TdApi.FormattedText withoutLanguage = RichMessages.fullText(message(true,
      new TdApi.PageBlockPreformatted(plain("x"), "")));
    assertEntity(withoutLanguage.entities[0], 0, 1, TdApi.TextEntityTypePre.CONSTRUCTOR);
  }

  @Test
  public void thinkingIsItalicAndMathIsCode () {
    TdApi.FormattedText text = RichMessages.fullText(message(true,
      new TdApi.PageBlockThinking(plain("hmm")),
      new TdApi.PageBlockMathematicalExpression("e=mc^2")
    ));
    assertEquals("hmm\ne=mc^2", text.text);
    assertEntity(text.entities[0], 0, 3, TdApi.TextEntityTypeItalic.CONSTRUCTOR);
    assertEntity(text.entities[1], 4, 6, TdApi.TextEntityTypeCode.CONSTRUCTOR);
  }

  @Test
  public void listItemsAreNumberedIndentedAndCheckable () {
    TdApi.PageBlockList inner = new TdApi.PageBlockList(new TdApi.PageBlockListItem[] {
      new TdApi.PageBlockListItem("-", new TdApi.PageBlock[] {paragraph("nested")}, false, false, 0, "")
    });
    TdApi.PageBlockList list = new TdApi.PageBlockList(new TdApi.PageBlockListItem[] {
      new TdApi.PageBlockListItem("1.", new TdApi.PageBlock[] {paragraph("first"), inner}, false, false, 1, "1"),
      new TdApi.PageBlockListItem("2.", new TdApi.PageBlock[] {paragraph("second")}, true, true, 2, "1"),
      new TdApi.PageBlockListItem("3.", new TdApi.PageBlock[] {paragraph("third")}, true, false, 3, "1")
    });
    TdApi.FormattedText text = RichMessages.fullText(message(true, list));
    assertEquals("1. first\n  - nested\n☑ second\n☐ third", text.text);
  }

  @Test
  public void blockQuotesProduceSingleOuterEntity () {
    TdApi.PageBlock nested = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {paragraph("inner")}, plain(""));
    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {paragraph("outer"), nested}, plain("credit"));
    TdApi.FormattedText text = RichMessages.fullText(message(true, paragraph("before"), quote, paragraph("after")));
    assertEquals("before\nouter\ninner\ncredit\nafter", text.text);
    assertEquals(1, text.entities.length);
    assertEntity(text.entities[0], 7, 18, TdApi.TextEntityTypeBlockQuote.CONSTRUCTOR);
  }

  @Test
  public void expandableAndPullQuotesAreSupported () {
    TdApi.FormattedText text = RichMessages.fullText(message(true,
      new TdApi.PageBlockExpandableBlockQuote(new TdApi.PageBlock[] {paragraph("exp")}, plain("by")),
      new TdApi.PageBlockPullQuote(plain("pull"), plain(""))
    ));
    assertEquals("exp\nby\npull", text.text);
    assertEntity(text.entities[0], 0, 6, TdApi.TextEntityTypeExpandableBlockQuote.CONSTRUCTOR);
    assertEntity(text.entities[1], 7, 4, TdApi.TextEntityTypeBlockQuote.CONSTRUCTOR);
  }

  @Test
  public void detailsShowHeaderAndContent () {
    TdApi.FormattedText text = RichMessages.fullText(message(true,
      new TdApi.PageBlockDetails(plain("More"), new TdApi.PageBlock[] {paragraph("hidden")}, false)));
    assertEquals("More\nhidden", text.text);
    assertEntity(text.entities[0], 0, 4, TdApi.TextEntityTypeBold.CONSTRUCTOR);
    assertEntity(text.entities[1], 5, 6, TdApi.TextEntityTypeExpandableBlockQuote.CONSTRUCTOR);
  }

  @Test
  public void tableRowsAreJoinedWithSeparators () {
    TdApi.PageBlockTableCell header = new TdApi.PageBlockTableCell(plain("H"), true, 1, 1, null, null);
    TdApi.PageBlockTableCell cell = new TdApi.PageBlockTableCell(plain("c"), false, 1, 1, null, null);
    TdApi.PageBlockTableCell invisible = new TdApi.PageBlockTableCell(null, false, 1, 1, null, null);
    TdApi.PageBlockTable table = new TdApi.PageBlockTable(plain("cap"), new TdApi.PageBlockTableCell[][] {
      {header, invisible, header},
      {cell, cell}
    }, true, false, false);
    TdApi.FormattedText text = RichMessages.fullText(message(true, table));
    assertEquals("cap\nH | H\nc | c", text.text);
    assertEquals(2, text.entities.length);
  }

  @Test
  public void mediaContributesPlaceholdersAndCaptions () {
    TdApi.FormattedText text = RichMessages.fullText(message(true,
      new TdApi.PageBlockPhoto(photo(), caption("photo caption"), "", false),
      new TdApi.PageBlockVideo(null, caption("video caption"), false, false, false),
      new TdApi.PageBlockAnimation(null, caption("gif caption"), false, false),
      new TdApi.PageBlockAudio(null, caption("audio caption")),
      new TdApi.PageBlockDocument(null, caption("doc caption")),
      new TdApi.PageBlockVoiceNote(null, caption("voice caption")),
      new TdApi.PageBlockMap(new TdApi.Location(1.0, 1.0, 0.0), 1, 1, 1, caption("map caption")),
      new TdApi.PageBlockPhoto(photo(), null, "", false)
    ));
    assertEquals("\uD83D\uDDBC photo caption\n\uD83C\uDFAC video caption\n\uD83C\uDF9E gif caption\n\uD83C\uDFB5 audio caption\n\uD83D\uDCC4 doc caption\n\uD83C\uDFA4 voice caption\n\uD83D\uDCCD 1.0, 1.0\nmap caption\n\uD83D\uDDBC", text.text);
  }

  @Test
  public void captionCreditIsItalic () {
    TdApi.FormattedText text = RichMessages.fullText(message(true,
      new TdApi.PageBlockPhoto(photo(), new TdApi.PageBlockCaption(plain("c"), plain("credit")), "", false)));
    assertEquals("\uD83D\uDDBC c\ncredit", text.text);
    assertEntity(text.entities[0], 5, 6, TdApi.TextEntityTypeItalic.CONSTRUCTOR);
  }

  @Test
  public void containerBlocksAreTraversed () {
    TdApi.PageBlock post = new TdApi.PageBlockEmbeddedPost("", "Author", null, 0, new TdApi.PageBlock[] {paragraph("post")}, caption("post caption"));
    TdApi.FormattedText text = RichMessages.fullText(message(true,
      new TdApi.PageBlockCover(paragraph("cover")),
      new TdApi.PageBlockCollage(new TdApi.PageBlock[] {new TdApi.PageBlockPhoto(photo(), caption("c1"), "", false)}, caption("collage")),
      new TdApi.PageBlockSlideshow(new TdApi.PageBlock[] {new TdApi.PageBlockPhoto(photo(), caption("s1"), "", false)}, caption("slides")),
      post,
      new TdApi.PageBlockEmbedded("", "", null, 0, 0, caption("embedded"), false, false),
      new TdApi.PageBlockChatLink("Chat", null, 0, "chat"),
      new TdApi.PageBlockAuthorDate(plain("by author"), 0),
      new TdApi.PageBlockFooter(plain("footer"))
    ));
    assertEquals("cover\n\uD83D\uDDBC c1\ncollage\n\uD83D\uDDBC s1\nslides\nAuthor\npost\npost caption\nembedded\nChat\nby author\nfooter", text.text);
  }

  @Test
  public void relatedArticlesShowTitles () {
    TdApi.PageBlockRelatedArticle withTitle = new TdApi.PageBlockRelatedArticle("", "Article", "", null, "", 0);
    TdApi.PageBlockRelatedArticle withoutTitle = new TdApi.PageBlockRelatedArticle("", "", "", null, "", 0);
    TdApi.FormattedText text = RichMessages.fullText(message(true,
      new TdApi.PageBlockRelatedArticles(plain("Related"), new TdApi.PageBlockRelatedArticle[] {withTitle, withoutTitle})));
    assertEquals("Related\nArticle", text.text);
  }

  @Test
  public void invisibleBlocksAreSkipped () {
    TdApi.FormattedText text = RichMessages.fullText(message(true,
      paragraph("a"),
      new TdApi.PageBlockDivider(),
      new TdApi.PageBlockAnchor("x"),
      new TdApi.PageBlockUnsupported(),
      new TdApi.PageBlockButtonRow(new TdApi.InlineButton[] {new TdApi.InlineButton(plain("btn"), null, null)}, null),
      paragraph("b")
    ));
    assertEquals("a\n\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\nb", text.text);
  }

  @Test
  public void previewIsTruncatedWithEllipsis () {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < RichMessages.PREVIEW_MAX_LENGTH * 2; i++) {
      b.append('x');
    }
    TdApi.FormattedText text = RichMessages.previewText(message(true, new TdApi.PageBlockSectionHeading(plain(b.toString()), 1), paragraph("never shown")));
    assertEquals(RichMessages.PREVIEW_MAX_LENGTH + 1, text.text.length());
    assertTrue(text.text.endsWith("…"));
    assertEquals(1, text.entities.length);
    assertEntity(text.entities[0], 0, RichMessages.PREVIEW_MAX_LENGTH, TdApi.TextEntityTypeBold.CONSTRUCTOR);

    assertEquals(b.length() + "never shown".length() + 1, RichMessages.fullText(message(true, new TdApi.PageBlockSectionHeading(plain(b.toString()), 1), paragraph("never shown"))).text.length());
  }

  @Test
  public void truncationDoesNotSplitSurrogatePairs () {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < RichMessages.PREVIEW_MAX_LENGTH - 1; i++) {
      b.append('x');
    }
    b.append("😀");
    TdApi.FormattedText text = RichMessages.previewText(message(true, paragraph(b.toString())));
    assertEquals(RichMessages.PREVIEW_MAX_LENGTH - 1 + 1, text.text.length());
    assertEquals('…', text.text.charAt(text.text.length() - 1));
    assertTrue(!Character.isHighSurrogate(text.text.charAt(text.text.length() - 2)));
  }

  @Test
  public void partialMessagesAlwaysGetEllipsis () {
    TdApi.FormattedText partial = RichMessages.previewText(message(false, paragraph("short")));
    assertEquals("short…", partial.text);
    TdApi.FormattedText full = RichMessages.previewText(message(true, paragraph("short")));
    assertEquals("short", full.text);
    assertEquals("", RichMessages.previewText(message(false)).text);
  }

  @Test
  public void plainTextIgnoresFormatting () {
    assertEquals("a\nb", RichMessages.plainText(message(true,
      new TdApi.PageBlockSectionHeading(plain("a"), 2), paragraph("b"))));
  }

  @Test
  public void textOrCaptionHandlesRichAndOtherContent () {
    TdApi.MessageRichMessage rich = new TdApi.MessageRichMessage(message(true, paragraph("rich")));
    assertEquals("rich", RichMessages.textOrCaption(rich).text);
    assertEquals("rich", RichMessages.previewTextOrCaption(rich).text);

    TdApi.MessageText text = new TdApi.MessageText(new TdApi.FormattedText("plain", new TdApi.TextEntity[0]), null, null);
    assertSame(text.text, RichMessages.textOrCaption(text));
    assertSame(text.text, RichMessages.previewTextOrCaption(text));

    assertNull(RichMessages.textOrCaption(null));
    assertNull(RichMessages.textOrCaption(new TdApi.MessageContact()));
  }

  @Test
  public void findFirstPhotoWalksContainers () {
    TdApi.PageBlockPhoto target = new TdApi.PageBlockPhoto(photo(), null, "", true);
    assertNull(RichMessages.findFirstPhoto((TdApi.PageBlock[]) null));
    assertNull(RichMessages.findFirstPhoto(new TdApi.PageBlock[] {paragraph("no media"), new TdApi.PageBlockPhoto(null, null, "", false)}));

    assertSame(target, RichMessages.findFirstPhoto(new TdApi.PageBlock[] {target}));
    assertSame(target, RichMessages.findFirstPhoto(new TdApi.PageBlock[] {new TdApi.PageBlockCover(target)}));
    assertSame(target, RichMessages.findFirstPhoto(new TdApi.PageBlock[] {new TdApi.PageBlockCollage(new TdApi.PageBlock[] {target}, null)}));
    assertSame(target, RichMessages.findFirstPhoto(new TdApi.PageBlock[] {new TdApi.PageBlockSlideshow(new TdApi.PageBlock[] {target}, null)}));
    assertSame(target, RichMessages.findFirstPhoto(new TdApi.PageBlock[] {new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {target}, null)}));
    assertSame(target, RichMessages.findFirstPhoto(new TdApi.PageBlock[] {new TdApi.PageBlockEmbeddedPost("", "", null, 0, new TdApi.PageBlock[] {target}, null)}));
    assertSame(target, RichMessages.findFirstPhoto(new TdApi.PageBlock[] {new TdApi.PageBlockDetails(plain(""), new TdApi.PageBlock[] {target}, true)}));
    assertSame(target, RichMessages.findFirstPhoto(new TdApi.PageBlock[] {new TdApi.PageBlockList(new TdApi.PageBlockListItem[] {
      new TdApi.PageBlockListItem("", new TdApi.PageBlock[] {paragraph("x")}, false, false, 0, ""),
      new TdApi.PageBlockListItem("", new TdApi.PageBlock[] {target}, false, false, 0, "")
    })}));
    assertNotNull(RichMessages.findFirstPhoto(new TdApi.PageBlock[] {paragraph("x"), target}));
  }

  @Test
  public void subAndSuperscriptUseUnicodeDigits () {
    TdApi.RichText rich = new TdApi.RichTexts(new TdApi.RichText[] {
      plain("H"), new TdApi.RichTextSubscript(plain("2")), plain("O x"), new TdApi.RichTextSuperscript(plain("2+1"))
    });
    assertEquals("H\u2082O x\u00B2\u207A\u00B9", RichMessages.fullText(message(true, new TdApi.PageBlockParagraph(rich))).text);
  }

  @Test
  public void dateTimeKeepsEntityWhenFormatted () {
    TdApi.RichText rich = new TdApi.RichTextDateTime(plain("noon"), 1000, new TdApi.DateTimeFormattingTypeRelative());
    TdApi.FormattedText text = RichMessages.fullText(message(true, new TdApi.PageBlockParagraph(rich)));
    assertEntity(text.entities[0], 0, 4, TdApi.TextEntityTypeDateTime.CONSTRUCTOR);
  }

  @Test
  public void buttonRowsAreCollectedForInlineKeyboard () {
    TdApi.InlineButton a = new TdApi.InlineButton(plain("A"), null, new TdApi.InlineKeyboardButtonTypeUrl("https://a"));
    TdApi.InlineButton b = new TdApi.InlineButton(plain("B"), null, new TdApi.InlineKeyboardButtonTypeCopyText("x"));
    TdApi.PageBlock rowBlock = new TdApi.PageBlockButtonRow(new TdApi.InlineButton[] {a, b}, null);
    TdApi.PageBlock nested = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {new TdApi.PageBlockButtonRow(new TdApi.InlineButton[] {a}, null)}, null);
    TdApi.InlineKeyboardButton[][] rows = RichMessages.collectButtonRows(new TdApi.PageBlock[] {
      paragraph("x"), rowBlock, new TdApi.PageBlockButtonRow(new TdApi.InlineButton[0], null), nested
    });
    assertEquals(2, rows.length);
    assertEquals(2, rows[0].length);
    assertEquals("A", rows[0][0].text);
    assertEquals(TdApi.InlineKeyboardButtonTypeCopyText.CONSTRUCTOR, rows[0][1].type.getConstructor());
    assertEquals(1, rows[1].length);
    assertEquals(0, RichMessages.collectButtonRows(null).length);
  }

  private static TdApi.PageBlock photoBlock (String caption) {
    return new TdApi.PageBlockPhoto(photo(), caption(caption), "", false);
  }

  private static java.util.List<RichMessageItem> items (TdApi.PageBlock... blocks) {
    return RichMessages.items(message(true, blocks));
  }

  @Test
  public void itemsSplitTextAroundMedia () {
    java.util.List<RichMessageItem> items = items(paragraph("before"), photoBlock("cap"), paragraph("after"));
    assertEquals(4, items.size());
    assertEquals("before", ((RichMessageItem.Text) items.get(0)).text.text);
    assertEquals(1, ((RichMessageItem.Media) items.get(1)).blocks.size());
    RichMessageItem.Text caption = (RichMessageItem.Text) items.get(2);
    assertEquals("cap", caption.text.text);
    assertEquals(RichMessageItem.Style.CAPTION, caption.style);
    RichMessageItem.Text after = (RichMessageItem.Text) items.get(3);
    assertEquals("after", after.text.text);
    assertEquals(RichMessageItem.Style.BODY, after.style);
  }

  @Test
  public void itemsMergeAdjacentMedia () {
    java.util.List<RichMessageItem> items = items(photoBlock(""), photoBlock(""), new TdApi.PageBlockVideo(new TdApi.Video(), caption(""), false, false, false));
    assertEquals(1, items.size());
    assertEquals(3, ((RichMessageItem.Media) items.get(0)).blocks.size());
  }

  @Test
  public void itemsKeepCaptionBetweenMedia () {
    java.util.List<RichMessageItem> items = items(photoBlock("first"), photoBlock(""));
    assertEquals(3, items.size());
    assertTrue(items.get(0) instanceof RichMessageItem.Media);
    assertTrue(items.get(1) instanceof RichMessageItem.Text);
    assertTrue(items.get(2) instanceof RichMessageItem.Media);
  }

  @Test
  public void itemsKeepOnlyVisualMediaFromGroups () {
    TdApi.PageBlock[] group = {
      photoBlock(""),
      paragraph("skipped"),
      new TdApi.PageBlockPhoto(null, null, "", false),
      new TdApi.PageBlockAnimation(new TdApi.Animation(), caption(""), true, false)
    };
    java.util.List<RichMessageItem> collage = items(new TdApi.PageBlockCollage(group, caption("group caption")));
    assertEquals(2, collage.size());
    assertEquals(2, ((RichMessageItem.Media) collage.get(0)).blocks.size());
    assertEquals("group caption", ((RichMessageItem.Text) collage.get(1)).text.text);
    assertEquals(RichMessageItem.Style.CAPTION, ((RichMessageItem.Text) collage.get(1)).style);

    java.util.List<RichMessageItem> slideshow = items(new TdApi.PageBlockSlideshow(group, null));
    assertEquals(1, slideshow.size());
    assertEquals(2, ((RichMessageItem.Slideshow) slideshow.get(0)).blocks.size());

    assertEquals(0, items(new TdApi.PageBlockCollage(new TdApi.PageBlock[] {paragraph("only text")}, null)).size());
    assertEquals(0, items(new TdApi.PageBlockSlideshow(new TdApi.PageBlock[] {paragraph("only text")}, null)).size());
  }

  @Test
  public void itemsExposeTablesAndMaps () {
    TdApi.PageBlockTable table = new TdApi.PageBlockTable(plain("table caption"), new TdApi.PageBlockTableCell[][] {}, true, false, false);
    TdApi.PageBlockMap map = new TdApi.PageBlockMap(new TdApi.Location(1.0, 2.0, 0.0), 10, 100, 50, caption("map caption"));
    java.util.List<RichMessageItem> items = items(table, map, new TdApi.PageBlockMap(null, 1, 1, 1, null));
    assertEquals(4, items.size());
    assertEquals("table caption", ((RichMessageItem.Text) items.get(0)).text.text);
    assertSame(table, ((RichMessageItem.Table) items.get(1)).table);
    assertSame(map, ((RichMessageItem.Map) items.get(2)).map);
    assertEquals("map caption", ((RichMessageItem.Text) items.get(3)).text.text);
  }

  @Test
  public void itemsDoNotSplitInsideContainers () {
    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {photoBlock("in quote")}, null);
    TdApi.PageBlock details = new TdApi.PageBlockDetails(plain("More"), new TdApi.PageBlock[] {photoBlock("in details")}, true);
    TdApi.PageBlock list = new TdApi.PageBlockList(new TdApi.PageBlockListItem[] {
      new TdApi.PageBlockListItem("-", new TdApi.PageBlock[] {photoBlock("in list")}, false, false, 0, "")
    });
    java.util.List<RichMessageItem> items = items(quote, details, list);
    assertEquals(3, items.size());
    String text = ((RichMessageItem.Text) items.get(0)).text.text;
    assertTrue(text.contains("in quote"));
    assertTrue(items.get(1) instanceof RichMessageItem.Details);
    String listText = ((RichMessageItem.Text) items.get(2)).text.text;
    assertTrue(listText.contains("in list"));
  }

  @Test
  public void itemsFallBackToPlaceholdersForEmptyMedia () {
    java.util.List<RichMessageItem> items = items(new TdApi.PageBlockPhoto(null, caption("lost"), "", false));
    assertEquals(1, items.size());
    assertEquals("\uD83D\uDDBC lost", ((RichMessageItem.Text) items.get(0)).text.text);
  }

  @Test
  public void visualMediaDetection () {
    assertTrue(RichMessages.isVisualMedia(photoBlock("")));
    assertTrue(RichMessages.isVisualMedia(new TdApi.PageBlockVideo(new TdApi.Video(), null, false, false, false)));
    assertTrue(RichMessages.isVisualMedia(new TdApi.PageBlockAnimation(new TdApi.Animation(), null, false, false)));
    assertTrue(!RichMessages.isVisualMedia(new TdApi.PageBlockPhoto(null, null, "", false)));
    assertTrue(!RichMessages.isVisualMedia(new TdApi.PageBlockVideo(null, null, false, false, false)));
    assertTrue(!RichMessages.isVisualMedia(new TdApi.PageBlockAnimation(null, null, false, false)));
    assertTrue(!RichMessages.isVisualMedia(paragraph("x")));
    assertTrue(!RichMessages.isVisualMedia(null));
  }

  @Test
  public void captionOfReturnsTextAndCredit () {
    TdApi.PageBlockCaption caption = new TdApi.PageBlockCaption(plain("text"), plain("credit"));
    TdApi.FormattedText photo = RichMessages.captionOf(new TdApi.PageBlockPhoto(photo(), caption, "", false));
    assertEquals("text\ncredit", photo.text);
    assertEquals("text", RichMessages.captionOf(new TdApi.PageBlockVideo(new TdApi.Video(), new TdApi.PageBlockCaption(plain("text"), plain("")), false, false, false)).text);
    assertEquals("a", RichMessages.captionOf(new TdApi.PageBlockAnimation(new TdApi.Animation(), caption("a"), false, false)).text);
    assertNull(RichMessages.captionOf(photoBlock("")));
    assertNull(RichMessages.captionOf(new TdApi.PageBlockPhoto(photo(), null, "", false)));
    assertNull(RichMessages.captionOf(paragraph("x")));
    assertNull(RichMessages.captionOf(null));
  }

  @Test
  public void slideshowIsNotMergedWithNeighbours () {
    TdApi.PageBlock slideshow = new TdApi.PageBlockSlideshow(new TdApi.PageBlock[] {photoBlock(""), photoBlock("")}, null);
    java.util.List<RichMessageItem> items = items(photoBlock(""), slideshow, photoBlock(""));
    assertEquals(3, items.size());
    assertTrue(items.get(0) instanceof RichMessageItem.Media);
    assertTrue(items.get(1) instanceof RichMessageItem.Slideshow);
    assertTrue(items.get(2) instanceof RichMessageItem.Media);
  }

  @Test
  public void captionCreditBecomesSeparateBoldCreditItem () {
    TdApi.PageBlockCaption caption = new TdApi.PageBlockCaption(plain("text"), plain("author"));
    java.util.List<RichMessageItem> items = items(new TdApi.PageBlockPhoto(photo(), caption, "", false));
    assertEquals(3, items.size());
    assertEquals(RichMessageItem.Style.CAPTION, ((RichMessageItem.Text) items.get(1)).style);
    RichMessageItem.Text credit = (RichMessageItem.Text) items.get(2);
    assertEquals(RichMessageItem.Style.CREDIT, credit.style);
    assertEquals("author", credit.text.text);
    assertEntity(credit.text.entities[0], 0, 6, TdApi.TextEntityTypeBold.CONSTRUCTOR);
  }

  @Test
  public void pullQuoteBecomesCardWithCredit () {
    java.util.List<RichMessageItem> items = items(paragraph("before"), new TdApi.PageBlockPullQuote(plain("wise"), plain("Author")), paragraph("after"));
    assertEquals(3, items.size());
    RichMessageItem.Quote quote = (RichMessageItem.Quote) items.get(1);
    assertEquals("wise", quote.text.text);
    assertEntity(quote.text.entities[0], 0, 4, TdApi.TextEntityTypeItalic.CONSTRUCTOR);
    assertEquals("Author", quote.credit.text);
    assertEntity(quote.credit.entities[0], 0, 6, TdApi.TextEntityTypeBold.CONSTRUCTOR);
  }

  @Test
  public void pullQuoteWithoutCreditHasNullCredit () {
    RichMessageItem.Quote quote = (RichMessageItem.Quote) items(new TdApi.PageBlockPullQuote(plain("alone"), plain(""))).get(0);
    assertNull(quote.credit);
  }

  @Test
  public void blockQuoteWithCreditBecomesCardAndWithoutStaysInline () {
    TdApi.PageBlock[] content = {paragraph("one"), paragraph("two")};
    RichMessageItem.Quote card = (RichMessageItem.Quote) items(new TdApi.PageBlockBlockQuote(content, plain("Who"))).get(0);
    assertEquals("one\ntwo", card.text.text);
    assertEquals("Who", card.credit.text);

    java.util.List<RichMessageItem> plainQuote = items(new TdApi.PageBlockBlockQuote(content, plain("")));
    assertEquals(1, plainQuote.size());
    RichMessageItem.Text text = (RichMessageItem.Text) plainQuote.get(0);
    assertEntity(text.text.entities[0], 0, 7, TdApi.TextEntityTypeBlockQuote.CONSTRUCTOR);
  }

  @Test
  public void quoteCardBodyDoesNotSplitMedia () {
    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {photoBlock("inside")}, plain("Who"));
    java.util.List<RichMessageItem> items = items(quote);
    assertEquals(1, items.size());
    assertTrue(((RichMessageItem.Quote) items.get(0)).text.text.contains("inside"));
  }

  @Test
  public void expandableQuoteKeepsCreditInSingleItem () {
    java.util.List<RichMessageItem> items = items(new TdApi.PageBlockExpandableBlockQuote(new TdApi.PageBlock[] {paragraph("long")}, plain("Who")));
    assertEquals(1, items.size());
    RichMessageItem.ExpandableQuote quote = (RichMessageItem.ExpandableQuote) items.get(0);
    assertEquals("long", quote.text.text);
    assertEquals("Who", quote.credit.text);
  }

  @Test
  public void headingsBecomeLevelledItems () {
    java.util.List<RichMessageItem> items = items(
      new TdApi.PageBlockTitle(plain("T")),
      new TdApi.PageBlockHeader(plain("H")),
      new TdApi.PageBlockSubheader(plain("S")),
      new TdApi.PageBlockSubtitle(plain("ST")),
      new TdApi.PageBlockSectionHeading(plain("six"), 6),
      new TdApi.PageBlockSectionHeading(plain("big"), 100),
      new TdApi.PageBlockSectionHeading(plain("small"), -3),
      new TdApi.PageBlockSectionHeading(plain(""), 2),
      paragraph("body")
    );
    int[] levels = {1, 2, 3, 3, 6, RichMessages.MAX_HEADING_LEVEL, RichMessages.MIN_HEADING_LEVEL};
    assertEquals(levels.length + 1, items.size());
    for (int i = 0; i < levels.length; i++) {
      RichMessageItem.Text heading = (RichMessageItem.Text) items.get(i);
      assertEquals(RichMessageItem.Style.HEADING, heading.style);
      assertEquals(levels[i], heading.level);
      assertEntity(heading.text.entities[0], 0, heading.text.text.length(), TdApi.TextEntityTypeBold.CONSTRUCTOR);
    }
    assertEquals(RichMessageItem.Style.BODY, ((RichMessageItem.Text) items.get(levels.length)).style);
  }

  @Test
  public void headingsInsideContainersStayInline () {
    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {new TdApi.PageBlockSectionHeading(plain("inside"), 1)}, null);
    java.util.List<RichMessageItem> items = items(quote);
    assertEquals(1, items.size());
    assertEquals(RichMessageItem.Style.BODY, ((RichMessageItem.Text) items.get(0)).style);
  }

  @Test
  public void formulasBecomeItemsOnlyAtTopLevel () {
    java.util.List<RichMessageItem> items = items(paragraph("a"), new TdApi.PageBlockMathematicalExpression("x^2"), new TdApi.PageBlockMathematicalExpression(""));
    assertEquals(2, items.size());
    assertEquals("x^2", ((RichMessageItem.Formula) items.get(1)).expression);

    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {new TdApi.PageBlockMathematicalExpression("y")}, null);
    java.util.List<RichMessageItem> nested = items(quote);
    assertEquals(1, nested.size());
    assertEquals("y", ((RichMessageItem.Text) nested.get(0)).text.text);
  }

  @Test
  public void preformattedBecomesCodeItemAtTopLevel () {
    java.util.List<RichMessageItem> items = items(
      new TdApi.PageBlockPreformatted(new TdApi.RichTextBold(plain("int x;")), "c"),
      new TdApi.PageBlockPreformatted(plain("plain"), ""),
      new TdApi.PageBlockPreformatted(plain(""), "kotlin")
    );
    assertEquals(2, items.size());
    RichMessageItem.Code first = (RichMessageItem.Code) items.get(0);
    assertEquals("c", first.language);
    assertEquals("int x;", first.code);
    RichMessageItem.Code second = (RichMessageItem.Code) items.get(1);
    assertEquals("", second.language);
    assertEquals("plain", second.code);
  }

  @Test
  public void preformattedInsideContainersStaysInline () {
    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {new TdApi.PageBlockPreformatted(plain("code"), "js")}, null);
    java.util.List<RichMessageItem> items = items(quote);
    assertEquals(1, items.size());
    assertTrue(items.get(0) instanceof RichMessageItem.Text);
  }

  @Test
  public void dividerBecomesItemAtTopLevelAndLineInside () {
    java.util.List<RichMessageItem> items = items(paragraph("a"), new TdApi.PageBlockDivider(), paragraph("b"));
    assertEquals(3, items.size());
    assertTrue(items.get(1) instanceof RichMessageItem.Divider);

    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {new TdApi.PageBlockDivider()}, null);
    java.util.List<RichMessageItem> nested = items(quote);
    assertEquals(1, nested.size());
    assertTrue(((RichMessageItem.Text) nested.get(0)).text.text.contains("\u2500"));
  }

  @Test
  public void filesBecomeItemsWithSeparateCaptions () {
    TdApi.PageBlock audio = new TdApi.PageBlockAudio(new TdApi.Audio(), caption("song"));
    TdApi.PageBlock voice = new TdApi.PageBlockVoiceNote(new TdApi.VoiceNote(), caption(""));
    TdApi.PageBlock document = new TdApi.PageBlockDocument(new TdApi.Document(), caption("report"));
    java.util.List<RichMessageItem> items = items(audio, voice, document);
    assertEquals(5, items.size());
    assertSame(audio, ((RichMessageItem.File) items.get(0)).block);
    assertEquals("song", ((RichMessageItem.Text) items.get(1)).text.text);
    assertSame(voice, ((RichMessageItem.File) items.get(2)).block);
    assertSame(document, ((RichMessageItem.File) items.get(3)).block);
    assertEquals("report", ((RichMessageItem.Text) items.get(4)).text.text);
  }

  @Test
  public void missingFilesFallBackToPlaceholders () {
    java.util.List<RichMessageItem> items = items(
      new TdApi.PageBlockAudio(null, caption("a")),
      new TdApi.PageBlockVoiceNote(null, caption("v")),
      new TdApi.PageBlockDocument(null, caption("d"))
    );
    assertEquals(1, items.size());
    assertEquals("\uD83C\uDFB5 a\n\uD83C\uDFA4 v\n\uD83D\uDCC4 d", ((RichMessageItem.Text) items.get(0)).text.text);
  }

  @Test
  public void filesInsideContainersStayPlaceholders () {
    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {new TdApi.PageBlockAudio(new TdApi.Audio(), caption("in quote"))}, null);
    java.util.List<RichMessageItem> items = items(quote);
    assertEquals(1, items.size());
    assertTrue(items.get(0) instanceof RichMessageItem.Text);
  }

  @Test
  public void paragraphsWithInlineFormulasKeepRichText () {
    TdApi.RichText withFormula = new TdApi.RichTexts(new TdApi.RichText[] {plain("area "), new TdApi.RichTextMathematicalExpression("\\pi r^2")});
    TdApi.RichText nestedFormula = new TdApi.RichTextBold(new TdApi.RichTextItalic(new TdApi.RichTextMathematicalExpression("x")));
    java.util.List<RichMessageItem> items = items(paragraph("plain"), new TdApi.PageBlockParagraph(withFormula), new TdApi.PageBlockParagraph(nestedFormula), paragraph("tail"));
    assertEquals(4, items.size());
    assertTrue(items.get(0) instanceof RichMessageItem.Text);
    assertSame(withFormula, ((RichMessageItem.Rich) items.get(1)).richText);
    assertSame(nestedFormula, ((RichMessageItem.Rich) items.get(2)).richText);
    assertTrue(items.get(3) instanceof RichMessageItem.Text);
  }

  @Test
  public void inlineFormulasInsideContainersStayCode () {
    TdApi.RichText formula = new TdApi.RichTextMathematicalExpression("y");
    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {new TdApi.PageBlockParagraph(formula)}, null);
    java.util.List<RichMessageItem> items = items(quote);
    assertEquals(1, items.size());
    assertTrue(items.get(0) instanceof RichMessageItem.Text);
  }

  @Test
  public void orderedListsGenerateNumericMarkers () {
    TdApi.PageBlockList list = new TdApi.PageBlockList(new TdApi.PageBlockListItem[] {
      new TdApi.PageBlockListItem("", new TdApi.PageBlock[] {paragraph("one")}, false, false, 1, "1"),
      new TdApi.PageBlockListItem("", new TdApi.PageBlock[] {paragraph("two")}, false, false, 2, "1"),
      new TdApi.PageBlockListItem("", new TdApi.PageBlock[] {paragraph("three")}, false, false, 3, "a")
    });
    TdApi.FormattedText text = RichMessages.fullText(message(true, list));
    assertEquals("1. one\n2. two\nc. three", text.text);
  }

  @Test
  public void inlineButtonProducesRichItem () {
    TdApi.RichText buttonText = plain("Buy");
    TdApi.InlineButton button = new TdApi.InlineButton(buttonText, new TdApi.ButtonStyleDefault(), new TdApi.InlineKeyboardButtonTypeUrl("https://example.com"));
    TdApi.RichText rich = new TdApi.RichTexts(new TdApi.RichText[] {plain("Click "), new TdApi.RichTextButton(button)});
    java.util.List<RichMessageItem> items = items(new TdApi.PageBlockParagraph(rich));
    assertEquals(1, items.size());
    assertTrue(items.get(0) instanceof RichMessageItem.Rich);
  }

  @Test
  public void buttonRowProducesButtonRowItem () {
    TdApi.InlineButton button = new TdApi.InlineButton(plain("OK"), new TdApi.ButtonStyleDefault(), new TdApi.InlineKeyboardButtonTypeUrl("https://example.com"));
    java.util.List<RichMessageItem> items = items(new TdApi.PageBlockButtonRow(new TdApi.InlineButton[] {button}, new TdApi.PageBlockHorizontalAlignmentCenter()));
    assertEquals(1, items.size());
    assertTrue(items.get(0) instanceof RichMessageItem.ButtonRow);
  }

  @Test
  public void textDiffProducesRichItem () {
    TdApi.RichText rich = new TdApi.RichTexts(new TdApi.RichText[] {plain("v "), new TdApi.RichTextDiff(plain("2"), plain("1"))});
    java.util.List<RichMessageItem> items = items(new TdApi.PageBlockParagraph(rich));
    assertEquals(1, items.size());
    assertSame(rich, ((RichMessageItem.Rich) items.get(0)).richText);
  }

  @Test
  public void anchorLinksProduceRichItem () {
    TdApi.RichText rich = new TdApi.RichTexts(new TdApi.RichText[] {
      plain("see "),
      new TdApi.RichTextAnchorLink(plain("below"), "target", "https://example.com#a"),
      plain(" and "),
      new TdApi.RichTextReferenceLink(plain("note"), "ref", "https://example.com#r")
    });
    java.util.List<RichMessageItem> items = items(new TdApi.PageBlockParagraph(rich));
    assertEquals(1, items.size());
    assertTrue(items.get(0) instanceof RichMessageItem.Rich);
  }

  @Test
  public void detailsProduceDetailsItem () {
    java.util.List<RichMessageItem> items = items(
      new TdApi.PageBlockDetails(plain("More"), new TdApi.PageBlock[] {paragraph("hidden")}, false));
    assertEquals(1, items.size());
    RichMessageItem.Details details = (RichMessageItem.Details) items.get(0);
    assertEquals("More", RichMessages.plainText(details.header));
    assertEquals(1, details.blocks.length);
    assertEquals(false, details.isOpen);
  }

  @Test
  public void detailsInsideQuoteStayFlattened () {
    TdApi.PageBlock quote = new TdApi.PageBlockBlockQuote(new TdApi.PageBlock[] {
      new TdApi.PageBlockDetails(plain("More"), new TdApi.PageBlock[] {paragraph("hidden")}, true)
    }, null);
    TdApi.FormattedText text = RichMessages.fullText(message(true, quote));
    assertEquals("More\nhidden", text.text);
  }

  @Test
  public void expandableQuoteProducesExpandableQuoteItem () {
    java.util.List<RichMessageItem> items = items(
      new TdApi.PageBlockExpandableBlockQuote(new TdApi.PageBlock[] {paragraph("hidden text")}, plain("credit")));
    assertEquals(1, items.size());
    RichMessageItem.ExpandableQuote quote = (RichMessageItem.ExpandableQuote) items.get(0);
    assertEquals("hidden text", quote.text.text);
    assertEquals("credit", quote.credit.text);
  }

  @Test
  public void anchorsAttachToFollowingItem () {
    java.util.List<RichMessageItem> items = items(
      paragraph("intro"),
      new TdApi.PageBlockAnchor("target"),
      paragraph("body"));
    assertEquals(2, items.size());
    assertNull(items.get(0).getAnchorNames());
    assertNotNull(items.get(1).getAnchorNames());
    assertEquals("target", items.get(1).getAnchorNames()[0]);
    assertEquals("body", ((RichMessageItem.Text) items.get(1)).text.text);
  }

  @Test
  public void trailingAnchorIsDropped () {
    java.util.List<RichMessageItem> items = items(paragraph("intro"), new TdApi.PageBlockAnchor("end"));
    assertEquals(1, items.size());
    assertNull(items.get(0).getAnchorNames());
  }

  @Test
  public void referencesAreCollected () {
    TdApi.RichMessage richMessage = message(true,
      paragraph("text"),
      new TdApi.PageBlockParagraph(new TdApi.RichTextReference("n1", plain("first note"))),
      new TdApi.PageBlockParagraph(new TdApi.RichTextReference("n2", plain("second note"))));
    java.util.Map<String, TdApi.RichText> references = RichMessages.references(richMessage);
    assertEquals(2, references.size());
    assertEquals("first note", RichMessages.plainText(references.get("n1")));
    assertEquals("second note", RichMessages.plainText(references.get("n2")));
  }

  @Test
  public void rtlListItemsGetRtlMarkOnlyInDisplayItems () {
    TdApi.PageBlockListItem item = new TdApi.PageBlockListItem("", new TdApi.PageBlock[] {paragraph("milk")}, false, false, 0, "");
    TdApi.RichMessage rtlMessage = new TdApi.RichMessage(new TdApi.PageBlock[] {new TdApi.PageBlockList(new TdApi.PageBlockListItem[] {item})}, true, true);
    TdApi.FormattedText copyText = RichMessages.fullText(rtlMessage);
    assertEquals("• milk", copyText.text);
    java.util.List<RichMessageItem> items = RichMessages.items(rtlMessage);
    RichMessageItem.Text display = (RichMessageItem.Text) items.get(0);
    assertEquals("\u200F\u2022 milk", display.text.text);
  }
}
