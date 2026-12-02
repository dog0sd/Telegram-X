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

import android.graphics.BitmapFactory;
import android.text.TextUtils;
import android.util.Base64;

import androidx.annotation.NonNull;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.loader.ImageFileLocal;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import me.vkryl.annotation.MadeByLLM;

@MadeByLLM(value = "sonnet-5.5", id = "markdown-instant-view")
public final class MarkdownParser {
  private static final Pattern FENCE = Pattern.compile("^ {0,3}(?:(`{3,})[^`]*|(~{3,}).*)$");
  private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})(?: +(.*))?$");
  private static final Pattern RULE = Pattern.compile("^ {0,3}([-*_])(?:\\s*\\1){2,}\\s*$");
  private static final Pattern SETEXT = Pattern.compile("^ {0,3}(=+|-+)\\s*$");
  private static final Pattern QUOTE = Pattern.compile("^ {0,3}> ?(.*)$");
  private static final Pattern LIST_ITEM = Pattern.compile("^( *)([-*+]|\\d{1,9}[.)])( +|$)(.*)$");
  private static final Pattern STANDALONE_IMAGE =
      Pattern.compile("^!\\[([^\\]]*)\\]\\((data:image/[^\\s)]+)\\)$");
  private static final Pattern DATA_IMAGE =
      Pattern.compile("^data:image/(?:png|jpeg|jpg|gif|webp);base64,([A-Za-z0-9+/=]+)$");
  private static final Pattern REFERENCE_DEFINITION = Pattern.compile(
      "^ {0,3}\\[([^\\]^][^\\]]*)\\]:\\s*(<[^>]*>|\\S+)(?:\\s+(?:\"[^\"]*\"|'[^']*'|\\([^)]*\\)))?\\s*$"
  );
  private static final Pattern FOOTNOTE_DEFINITION =
      Pattern.compile("^ {0,3}\\[\\^([^\\]\\s]+)\\]:\\s?(.*)$");
  private static final Pattern FOOTNOTE_REFERENCE = Pattern.compile("\\[\\^([^\\]\\s]+)\\]");
  private static final Pattern HTML_TAG =
      Pattern.compile("<(/?)([a-zA-Z][a-zA-Z0-9]*)((?:\\s[^<>]*)?)>");
  private static final Pattern HTML_TAGS_ONLY =
      Pattern.compile("^(?:\\s*</?[a-zA-Z][a-zA-Z0-9]*(?:\\s[^<>]*)?>)+\\s*$");
  private static final Pattern HTML_ENTITY =
      Pattern.compile("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});");
  private static final Pattern HTML_ATTRIBUTE =
      Pattern.compile("([a-zA-Z-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
  private static final Pattern HTML_HEADING = Pattern.compile(
      "^<h([1-6])(?:\\s[^<>]*)?>(.*)</h\\1\\s*>$",
      Pattern.CASE_INSENSITIVE
  );
  private static final Pattern HTML_RULE =
      Pattern.compile("^<hr(?:\\s[^<>]*)?/?>$", Pattern.CASE_INSENSITIVE);
  private static final Pattern DETAILS_OPEN =
      Pattern.compile("<details(\\s[^<>]*)?>", Pattern.CASE_INSENSITIVE);
  private static final Pattern DETAILS_CLOSE =
      Pattern.compile("</details\\s*>", Pattern.CASE_INSENSITIVE);
  private static final Pattern DETAILS_SUMMARY = Pattern.compile(
      "<summary(?:\\s[^<>]*)?>(.*?)</summary\\s*>",
      Pattern.CASE_INSENSITIVE | Pattern.DOTALL
  );
  private static final Pattern DETAILS_OPEN_ATTRIBUTE =
      Pattern.compile("\\sopen(?:\\s|=|$)", Pattern.CASE_INSENSITIVE);
  private static final Pattern TASK = Pattern.compile("^\\[([ xX])\\]\\s+(.*)$");
  private static final Pattern TABLE_DELIMITER =
      Pattern.compile("^\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?$");
  private static final Pattern AUTOLINK = Pattern.compile("(?:https?://|mailto:|tg://)[^\\s<>]+");
  private static final int MAX_DEPTH = 16;
  private static final int TAB_WIDTH = 4;
  private static final int INDENTED_CODE_SPACES = 4;
  private static final String FOOTNOTE_ANCHOR_PREFIX = "footnote-";
  private static final String FOOTNOTE_REFERENCE_ANCHOR_PREFIX = "footnote-ref-";
  private static final String FOOTNOTE_BACK_LABEL = "\u2191";
  private static final String IMAGE_CACHE_PREFIX = "markdown_";
  private static final String CHECKBOX_UNCHECKED = "\u2610";
  private static final String CHECKBOX_CHECKED = "\u2612";
  private static final int MAX_INLINE_LENGTH = 8192;
  private static final int MAX_SLUG_SOURCE_LENGTH = 256;
  private static final String BULLET = "\u2022";
  private static final String ESCAPABLE = "\\`*_{}[]()#+-.!|~<>\"'&";

  private final Map<String, Integer> anchorCounts = new HashMap<>();
  private final Map<String, String> references = new HashMap<>();
  private final Map<String, List<String>> footnoteDefinitions = new HashMap<>();
  private final List<String> footnoteOrder = new ArrayList<>();

  private MarkdownParser () { }

  @NonNull
  public static TdApi.PageBlock[] parse (@NonNull String source) {
    List<String> lines = new ArrayList<>();
    for (String line : source.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
      lines.add(expandLeadingTabs(line));
    }
    if (!lines.isEmpty() && lines.get(0).startsWith("\uFEFF")) {
      lines.set(0, lines.get(0).substring(1));
    }
    MarkdownParser parser = new MarkdownParser();
    parser.collectDefinitions(lines);
    List<TdApi.PageBlock> blocks = parser.parseBlocks(lines, 0);
    parser.appendFootnotes(blocks);
    return blocks.toArray(new TdApi.PageBlock[0]);
  }

  private void collectDefinitions (List<String> lines) {
    List<String> remaining = new ArrayList<>(lines.size());
    String fenceMarker = null;
    for (int i = 0; i < lines.size(); i++) {
      String line = lines.get(i);
      Matcher fence = FENCE.matcher(line);
      if (fenceMarker != null) {
        String trimmed = line.trim();
        if (trimmed.length() >= fenceMarker.length() &&
            runLength(trimmed, 0, fenceMarker.charAt(0)) == trimmed.length()) {
          fenceMarker = null;
        }
        remaining.add(line);
        continue;
      }
      if (fence.matches()) {
        fenceMarker = fence.group(1) != null ? fence.group(1) : fence.group(2);
        remaining.add(line);
        continue;
      }
      Matcher footnote = FOOTNOTE_DEFINITION.matcher(line);
      if (footnote.matches()) {
        List<String> content = new ArrayList<>();
        content.add(footnote.group(2));
        i = collectFootnoteContinuation(lines, i + 1, content) - 1;
        footnoteDefinitions.put(normalizeLabel(footnote.group(1)), content);
        continue;
      }
      Matcher definition = REFERENCE_DEFINITION.matcher(line);
      if (definition.matches()) {
        references.put(
            normalizeLabel(definition.group(1)),
            extractDestination(definition.group(2))
        );
        continue;
      }
      remaining.add(line);
    }
    lines.clear();
    lines.addAll(remaining);
  }

  private static int collectFootnoteContinuation (
      List<String> lines,
      int start,
      List<String> content
  ) {
    int next = start;
    while (next < lines.size()) {
      String candidate = lines.get(next);
      if (candidate.trim().isEmpty()) {
        int following = next + 1;
        while (following < lines.size() && lines.get(following).trim().isEmpty()) {
          following++;
        }
        if (following >= lines.size() ||
            leadingSpaces(lines.get(following)) < INDENTED_CODE_SPACES) {
          break;
        }
        for (; next < following; next++) {
          content.add("");
        }
      } else if (leadingSpaces(candidate) >= INDENTED_CODE_SPACES) {
        content.add(candidate.substring(INDENTED_CODE_SPACES));
        next++;
      } else {
        break;
      }
    }
    return next;
  }

  private static String normalizeLabel (String label) {
    return label.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
  }

  private TdApi.RichText footnoteReference (String id) {
    int index = footnoteOrder.indexOf(id);
    boolean isFirstReference = index == -1;
    if (isFirstReference) {
      footnoteOrder.add(id);
      index = footnoteOrder.size() - 1;
    }
    int number = index + 1;
    TdApi.RichText label = new TdApi.RichTextSuperscript(
        new TdApi.RichTextPlain(String.valueOf(number))
    );
    TdApi.RichText link =
        new TdApi.RichTextAnchorLink(label, FOOTNOTE_ANCHOR_PREFIX + number, "");
    if (!isFirstReference) {
      return link;
    }
    return new TdApi.RichTexts(new TdApi.RichText[] {
        new TdApi.RichTextAnchor(FOOTNOTE_REFERENCE_ANCHOR_PREFIX + number),
        link
    });
  }

  private void appendFootnotes (List<TdApi.PageBlock> blocks) {
    if (footnoteOrder.isEmpty()) {
      return;
    }
    List<TdApi.PageBlockListItem> items = new ArrayList<>();
    for (int index = 0; index < footnoteOrder.size(); index++) {
      List<String> definition = footnoteDefinitions.get(footnoteOrder.get(index));
      List<TdApi.PageBlock> content = parseBlocks(definition, 1);
      int number = index + 1;
      anchorFootnote(content, number);
      items.add(new TdApi.PageBlockListItem(
          number + ".",
          content.toArray(new TdApi.PageBlock[0]),
          false,
          false,
          number,
          ""
      ));
    }
    blocks.add(new TdApi.PageBlockDivider());
    blocks.add(new TdApi.PageBlockList(items.toArray(new TdApi.PageBlockListItem[0])));
  }

  private static void anchorFootnote (List<TdApi.PageBlock> content, int number) {
    if (content.isEmpty()) {
      content.add(new TdApi.PageBlockParagraph(new TdApi.RichTextPlain("")));
    }
    String anchor = FOOTNOTE_ANCHOR_PREFIX + number;
    TdApi.PageBlock first = content.get(0);
    if (first instanceof TdApi.PageBlockParagraph) {
      TdApi.PageBlockParagraph paragraph = (TdApi.PageBlockParagraph) first;
      paragraph.text = new TdApi.RichTexts(
          new TdApi.RichText[] {new TdApi.RichTextAnchor(anchor), paragraph.text}
      );
    } else {
      content.add(0, new TdApi.PageBlockAnchor(anchor));
    }
    TdApi.PageBlock last = content.get(content.size() - 1);
    if (last instanceof TdApi.PageBlockParagraph) {
      TdApi.PageBlockParagraph paragraph = (TdApi.PageBlockParagraph) last;
      paragraph.text = new TdApi.RichTexts(new TdApi.RichText[] {
          paragraph.text,
          new TdApi.RichTextPlain(" "),
          new TdApi.RichTextAnchorLink(
              new TdApi.RichTextPlain(FOOTNOTE_BACK_LABEL),
              FOOTNOTE_REFERENCE_ANCHOR_PREFIX + number,
              ""
          )
      });
    }
  }

  private static String expandLeadingTabs (String line) {
    int tabs = 0;
    while (tabs < line.length() && line.charAt(tabs) == '\t') {
      tabs++;
    }
    if (tabs == 0) {
      return line;
    }
    StringBuilder indent = new StringBuilder(tabs * TAB_WIDTH);
    for (int i = 0; i < tabs * TAB_WIDTH; i++) {
      indent.append(' ');
    }
    return indent.append(line, tabs, line.length()).toString();
  }

  private List<TdApi.PageBlock> parseBlocks (List<String> lines, int depth) {
    List<TdApi.PageBlock> out = new ArrayList<>();
    if (depth > MAX_DEPTH) {
      out.add(new TdApi.PageBlockParagraph(new TdApi.RichTextPlain(TextUtils.join("\n", lines))));
      return out;
    }
    int i = 0;
    while (i < lines.size()) {
      String line = lines.get(i);
      if (line.trim().isEmpty()) {
        i++;
        continue;
      }

      if (leadingSpaces(line) >= INDENTED_CODE_SPACES && !LIST_ITEM.matcher(line).matches()) {
        i = parseIndentedCode(lines, i, out);
        continue;
      }

      Matcher fence = FENCE.matcher(line);
      if (fence.matches()) {
        i = parseFence(lines, i, fence, out);
        continue;
      }

      if (line.trim().startsWith("<")) {
        int next = parseHtmlBlock(lines, i, out, depth);
        if (next > i) {
          i = next;
          continue;
        }
      }

      Matcher heading = HEADING.matcher(stripTrailing(line));
      if (heading.matches()) {
        String text = heading.group(2) == null ? "" : stripClosingHashes(heading.group(2));
        addHeading(out, heading.group(1).length(), text);
        i++;
        continue;
      }

      if (RULE.matcher(line).matches()) {
        out.add(new TdApi.PageBlockDivider());
        i++;
        continue;
      }

      if (QUOTE.matcher(line).matches()) {
        i = parseQuote(lines, i, out, depth);
        continue;
      }

      if (LIST_ITEM.matcher(line).matches()) {
        i = parseList(lines, i, out, depth);
        continue;
      }

      if (isTableStart(lines, i)) {
        int next = parseTable(lines, i, out);
        if (next > i) {
          i = next;
          continue;
        }
      }

      i = parseParagraph(lines, i, out);
    }
    return out;
  }

  private int parseIndentedCode (List<String> lines, int start, List<TdApi.PageBlock> out) {
    StringBuilder code = new StringBuilder();
    int end = start;
    int i = start;
    for (; i < lines.size(); i++) {
      String line = lines.get(i);
      if (line.trim().isEmpty()) {
        continue;
      }
      if (leadingSpaces(line) < INDENTED_CODE_SPACES) {
        break;
      }
      for (int blank = end; blank < i; blank++) {
        code.append('\n');
      }
      if (end > start || code.length() > 0) {
        code.append('\n');
      }
      code.append(line.substring(INDENTED_CODE_SPACES));
      end = i + 1;
    }
    out.add(new TdApi.PageBlockPreformatted(new TdApi.RichTextPlain(code.toString()), ""));
    return end;
  }

  private int parseHtmlBlock (List<String> lines, int start, List<TdApi.PageBlock> out, int depth) {
    String trimmed = lines.get(start).trim();
    if (trimmed.startsWith("<!--")) {
      int i = start;
      while (i < lines.size() && !lines.get(i).contains("-->")) {
        i++;
      }
      return Math.min(i + 1, lines.size());
    }
    if (HTML_RULE.matcher(trimmed).matches()) {
      out.add(new TdApi.PageBlockDivider());
      return start + 1;
    }
    Matcher heading = HTML_HEADING.matcher(trimmed);
    if (heading.matches()) {
      addHeading(out, Integer.parseInt(heading.group(1)), heading.group(2).trim());
      return start + 1;
    }
    if (DETAILS_OPEN.matcher(trimmed).lookingAt()) {
      return parseDetails(lines, start, out, depth);
    }
    return start;
  }

  private int parseDetails (List<String> lines, int start, List<TdApi.PageBlock> out, int depth) {
    StringBuilder source = new StringBuilder();
    int nesting = 0;
    int end = start;
    while (end < lines.size()) {
      String line = lines.get(end);
      nesting += countMatches(DETAILS_OPEN, line) - countMatches(DETAILS_CLOSE, line);
      source.append(line).append('\n');
      end++;
      if (nesting <= 0) {
        break;
      }
    }
    String body = source.toString();
    Matcher open = DETAILS_OPEN.matcher(body);
    open.find();
    boolean isOpen = open.group(1) != null && DETAILS_OPEN_ATTRIBUTE.matcher(open.group(1)).find();
    body = body.substring(0, open.start()) + body.substring(open.end());
    int closeStart = -1;
    int closeEnd = -1;
    Matcher close = DETAILS_CLOSE.matcher(body);
    while (close.find()) {
      closeStart = close.start();
      closeEnd = close.end();
    }
    if (closeStart != -1) {
      body = body.substring(0, closeStart) + body.substring(closeEnd);
    }
    TdApi.RichText header = new TdApi.RichTextPlain("");
    Matcher summary = DETAILS_SUMMARY.matcher(body);
    if (summary.find()) {
      header = parseInline(summary.group(1).trim().replaceAll("\\s+", " "));
      body = body.substring(0, summary.start()) + body.substring(summary.end());
    }
    List<String> bodyLines = new ArrayList<>(Arrays.asList(body.split("\n", -1)));
    List<TdApi.PageBlock> blocks = parseBlocks(bodyLines, depth + 1);
    out.add(new TdApi.PageBlockDetails(header, blocks.toArray(new TdApi.PageBlock[0]), isOpen));
    return end;
  }

  private static int countMatches (Pattern pattern, String text) {
    int count = 0;
    Matcher matcher = pattern.matcher(text);
    while (matcher.find()) {
      count++;
    }
    return count;
  }

  private int parseFence (List<String> lines, int start, Matcher fence, List<TdApi.PageBlock> out) {
    String marker = fence.group(1) != null ? fence.group(1) : fence.group(2);
    String[] info = lines.get(start).trim().substring(marker.length()).trim().split("\\s+", 2);
    String language = info[0];
    StringBuilder code = new StringBuilder();
    int i = start + 1;
    for (; i < lines.size(); i++) {
      String line = lines.get(i);
      String trimmed = line.trim();
      if (trimmed.length() >= marker.length() &&
          runLength(trimmed, 0, marker.charAt(0)) == trimmed.length()) {
        i++;
        break;
      }
      if (i > start + 1) {
        code.append('\n');
      }
      code.append(line);
    }
    out.add(new TdApi.PageBlockPreformatted(new TdApi.RichTextPlain(code.toString()), language));
    return i;
  }

  private int parseQuote (List<String> lines, int start, List<TdApi.PageBlock> out, int depth) {
    List<String> inner = new ArrayList<>();
    int i = start;
    for (; i < lines.size(); i++) {
      Matcher quote = QUOTE.matcher(lines.get(i));
      if (quote.matches()) {
        inner.add(quote.group(1));
      } else if (!lines.get(i).trim().isEmpty() && !inner.isEmpty() &&
          !inner.get(inner.size() - 1).trim().isEmpty() && !startsBlock(lines.get(i)) &&
          !LIST_ITEM.matcher(lines.get(i)).matches()) {
        inner.add(lines.get(i));
      } else {
        break;
      }
    }
    List<TdApi.PageBlock> blocks = parseBlocks(inner, depth + 1);
    out.add(new TdApi.PageBlockBlockQuote(blocks.toArray(new TdApi.PageBlock[0]), null));
    return i;
  }

  private int parseList (List<String> lines, int start, List<TdApi.PageBlock> out, int depth) {
    Matcher first = LIST_ITEM.matcher(lines.get(start));
    first.matches();
    final int listIndent = first.group(1).length();
    final boolean ordered = Character.isDigit(first.group(2).charAt(0));
    final char delimiter = first.group(2).charAt(first.group(2).length() - 1);

    List<TdApi.PageBlockListItem> items = new ArrayList<>();
    int i = start;
    while (i < lines.size()) {
      int itemLine = i;
      while (itemLine < lines.size() && lines.get(itemLine).trim().isEmpty()) {
        itemLine++;
      }
      if (itemLine == lines.size()) {
        break;
      }
      Matcher item = LIST_ITEM.matcher(lines.get(itemLine));
      if (itemLine > i && i > start && !item.matches()) {
        break;
      }
      i = itemLine;
      if (!item.matches() || item.group(1).length() != listIndent ||
          RULE.matcher(lines.get(i)).matches()) {
        break;
      }
      String marker = item.group(2);
      boolean itemOrdered = Character.isDigit(marker.charAt(0));
      if (itemOrdered != ordered ||
          (!itemOrdered && marker.charAt(0) != lines.get(start).trim().charAt(0)) ||
          (itemOrdered && marker.charAt(marker.length() - 1) != delimiter)) {
        break;
      }
      int spaces = item.group(3).length();
      int contentIndent = listIndent + marker.length() + (spaces == 0 || spaces > 4 ? 1 : spaces);
      List<String> content = new ArrayList<>();
      content.add(item.group(4));
      i++;
      while (i < lines.size()) {
        String line = lines.get(i);
        if (line.trim().isEmpty()) {
          int next = i + 1;
          while (next < lines.size() && lines.get(next).trim().isEmpty()) {
            next++;
          }
          if (next < lines.size() && leadingSpaces(lines.get(next)) >= contentIndent) {
            for (; i < next; i++) {
              content.add("");
            }
            continue;
          }
          break;
        }
        if (leadingSpaces(line) >= contentIndent) {
          content.add(line.substring(contentIndent));
        } else if (!content.get(content.size() - 1).trim().isEmpty() && !startsBlock(line) &&
            !LIST_ITEM.matcher(line).matches()) {
          content.add(line.trim());
        } else {
          break;
        }
        i++;
      }

      String label = itemOrdered ? marker : BULLET;
      Matcher task = TASK.matcher(content.get(0));
      if (task.matches()) {
        label = task.group(1).equals(" ") ? CHECKBOX_UNCHECKED : CHECKBOX_CHECKED;
        content.set(0, task.group(2));
      }
      int number = itemOrdered ? parseNumber(marker.substring(0, marker.length() - 1)) : 0;
      List<TdApi.PageBlock> blocks = parseBlocks(content, depth + 1);
      items.add(new TdApi.PageBlockListItem(
          label,
          blocks.toArray(new TdApi.PageBlock[0]),
          false,
          false,
          number,
          ""
      ));
    }
    out.add(new TdApi.PageBlockList(items.toArray(new TdApi.PageBlockListItem[0])));
    return i;
  }

  private int parseTable (List<String> lines, int start, List<TdApi.PageBlock> out) {
    List<String> header = splitRow(lines.get(start));
    List<String> delimiter = splitRow(lines.get(start + 1));
    if (header.size() != delimiter.size()) {
      return start;
    }
    TdApi.PageBlockHorizontalAlignment[] alignments =
        new TdApi.PageBlockHorizontalAlignment[delimiter.size()];
    for (int c = 0; c < alignments.length; c++) {
      String spec = delimiter.get(c);
      boolean left = spec.startsWith(":");
      boolean right = spec.endsWith(":");
      if (left && right) {
        alignments[c] = new TdApi.PageBlockHorizontalAlignmentCenter();
      } else if (right) {
        alignments[c] = new TdApi.PageBlockHorizontalAlignmentRight();
      } else {
        alignments[c] = new TdApi.PageBlockHorizontalAlignmentLeft();
      }
    }

    List<TdApi.PageBlockTableCell[]> rows = new ArrayList<>();
    rows.add(buildRow(header, alignments, true));
    int i = start + 2;
    for (; i < lines.size(); i++) {
      String line = lines.get(i);
      if (line.trim().isEmpty() || line.indexOf('|') == -1 || startsBlock(line)) {
        break;
      }
      rows.add(buildRow(splitRow(line), alignments, false));
    }
    out.add(new TdApi.PageBlockTable(
        null,
        rows.toArray(new TdApi.PageBlockTableCell[0][]),
        true,
        true,
        false
    ));
    return i;
  }

  private TdApi.PageBlockTableCell[] buildRow (
      List<String> cells,
      TdApi.PageBlockHorizontalAlignment[] alignments,
      boolean isHeader
  ) {
    TdApi.PageBlockTableCell[] row = new TdApi.PageBlockTableCell[alignments.length];
    for (int c = 0; c < row.length; c++) {
      String text = c < cells.size() ? cells.get(c) : "";
      row[c] = new TdApi.PageBlockTableCell(
          parseInline(text),
          isHeader,
          1,
          1,
          alignments[c],
          new TdApi.PageBlockVerticalAlignmentMiddle()
      );
    }
    return row;
  }

  private static List<String> splitRow (String line) {
    String trimmed = line.trim();
    if (trimmed.startsWith("|")) {
      trimmed = trimmed.substring(1);
    }
    if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) {
      trimmed = trimmed.substring(0, trimmed.length() - 1);
    }
    List<String> cells = new ArrayList<>();
    StringBuilder cell = new StringBuilder();
    boolean inCode = false;
    for (int i = 0; i < trimmed.length(); i++) {
      char c = trimmed.charAt(i);
      if (c == '\\' && i + 1 < trimmed.length() && trimmed.charAt(i + 1) == '|') {
        cell.append('|');
        i++;
      } else if (c == '`') {
        inCode = !inCode;
        cell.append(c);
      } else if (c == '|' && !inCode) {
        cells.add(cell.toString().trim());
        cell.setLength(0);
      } else {
        cell.append(c);
      }
    }
    cells.add(cell.toString().trim());
    return cells;
  }

  private int parseParagraph (List<String> lines, int start, List<TdApi.PageBlock> out) {
    StringBuilder text = new StringBuilder();
    int i = start;
    for (; i < lines.size(); i++) {
      String line = lines.get(i);
      if (line.trim().isEmpty()) {
        break;
      }
      if (i > start) {
        Matcher setext = SETEXT.matcher(line);
        if (setext.matches()) {
          addHeading(out, setext.group(1).charAt(0) == '=' ? 1 : 2, text.toString());
          return i + 1;
        }
        if (startsBlock(line) || isTableStart(lines, i) ||
            (LIST_ITEM.matcher(line).matches() && isListInterrupt(line))) {
          break;
        }
        boolean hardBreak = lines.get(i - 1).endsWith("  ") || lines.get(i - 1).endsWith("\\");
        text.append(hardBreak ? '\n' : ' ');
      }
      text.append(line.trim());
    }
    String paragraph = text.toString();
    if (isHtmlTagsOnly(paragraph)) {
      return i;
    }
    TdApi.PageBlock image = parseDataImage(paragraph);
    out.add(image != null ? image : new TdApi.PageBlockParagraph(parseInline(paragraph)));
    return i;
  }

  private static boolean isHtmlTagsOnly (String paragraph) {
    return HTML_TAGS_ONLY.matcher(paragraph).matches() &&
        !paragraph.toLowerCase(Locale.ROOT).contains("<img");
  }

  private TdApi.PageBlock parseDataImage (String paragraph) {
    Matcher standalone = STANDALONE_IMAGE.matcher(paragraph);
    if (!standalone.matches()) {
      return null;
    }
    Matcher data = DATA_IMAGE.matcher(standalone.group(2));
    if (!data.matches()) {
      return null;
    }
    byte[] bytes;
    try {
      bytes = Base64.decode(data.group(1), Base64.DEFAULT);
    } catch (IllegalArgumentException e) {
      return null;
    }
    BitmapFactory.Options bounds = new BitmapFactory.Options();
    bounds.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
      return null;
    }
    File file = new File(TD.getCacheDir(false), IMAGE_CACHE_PREFIX + U.bytesToHex(U.sha1(bytes)));
    if (!file.exists() || file.length() != bytes.length) {
      try (FileOutputStream out = new FileOutputStream(file)) {
        out.write(bytes);
      } catch (IOException e) {
        Log.e("Cannot cache markdown image", e);
        return null;
      }
    }
    TdApi.PhotoSize size = new TdApi.PhotoSize(
        "x",
        ImageFileLocal.newFakeLocalFile(file.getPath(), bytes.length),
        bounds.outWidth,
        bounds.outHeight,
        null
    );
    TdApi.Photo photo = new TdApi.Photo(false, null, new TdApi.PhotoSize[] {size});
    String alt = standalone.group(1);
    TdApi.PageBlockCaption caption = alt.isEmpty() ? null : new TdApi.PageBlockCaption(
        parseInline(alt),
        new TdApi.RichTextPlain("")
    );
    return new TdApi.PageBlockPhoto(photo, caption, null, false);
  }

  private static boolean isTableStart (List<String> lines, int index) {
    return index + 1 < lines.size() && lines.get(index).indexOf('|') != -1 &&
        TABLE_DELIMITER.matcher(lines.get(index + 1).trim()).matches() &&
        lines.get(index + 1).indexOf('-') != -1;
  }

  private static boolean isListInterrupt (String line) {
    Matcher item = LIST_ITEM.matcher(line);
    return item.matches() && !item.group(4).trim().isEmpty() &&
        (!Character.isDigit(item.group(2).charAt(0)) || item.group(2).startsWith("1"));
  }

  private static boolean startsBlock (String line) {
    return FENCE.matcher(line).matches() ||
        HEADING.matcher(stripTrailing(line)).matches() ||
        RULE.matcher(line).matches() ||
        QUOTE.matcher(line).matches();
  }

  private static String stripTrailing (String line) {
    int end = line.length();
    while (end > 0 && Character.isWhitespace(line.charAt(end - 1))) {
      end--;
    }
    return line.substring(0, end);
  }

  private static String stripClosingHashes (String text) {
    int end = text.length();
    while (end > 0 && text.charAt(end - 1) == '#') {
      end--;
    }
    if (end == text.length()) {
      return text;
    }
    if (end == 0) {
      return "";
    }
    return text.charAt(end - 1) == ' ' ? text.substring(0, end).trim() : text;
  }

  private static int leadingSpaces (String line) {
    int count = 0;
    while (count < line.length() && line.charAt(count) == ' ') {
      count++;
    }
    return count;
  }

  private static int parseNumber (String value) {
    try {
      return Integer.parseInt(value);
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  private void addHeading (List<TdApi.PageBlock> out, int level, String text) {
    String anchor = uniqueAnchor(slug(text));
    TdApi.RichText content = parseInline(text);
    if (!anchor.isEmpty()) {
      content = new TdApi.RichTexts(
          new TdApi.RichText[] {new TdApi.RichTextAnchor(anchor), content}
      );
    }
    switch (level) {
      case 1:
        out.add(new TdApi.PageBlockTitle(content));
        break;
      case 2:
        out.add(new TdApi.PageBlockHeader(content));
        break;
      default:
        out.add(new TdApi.PageBlockSubheader(content));
        break;
    }
  }

  private String uniqueAnchor (String slug) {
    if (slug.isEmpty()) {
      return slug;
    }
    Integer count = anchorCounts.get(slug);
    anchorCounts.put(slug, count == null ? 1 : count + 1);
    return count == null ? slug : slug + "-" + count;
  }

  private static String slug (String heading) {
    String plain = heading
        .substring(0, Math.min(heading.length(), MAX_SLUG_SOURCE_LENGTH))
        .replaceAll("!?\\[([^\\]]*)\\]\\([^)]*\\)", "$1")
        .replaceAll("[`*_~]", "");
    StringBuilder slug = new StringBuilder();
    for (char c : plain.trim().toLowerCase(Locale.ROOT).toCharArray()) {
      if (Character.isLetterOrDigit(c) || c == '-' || c == '_') {
        slug.append(c);
      } else if (c == ' ') {
        slug.append('-');
      }
    }
    return slug.toString();
  }

  private TdApi.RichText parseInline (String text) {
    return parseInline(text, 0, true);
  }

  private TdApi.RichText parseInlineInChunks (String text, int depth, boolean allowLinks) {
    List<TdApi.RichText> chunks = new ArrayList<>();
    int start = 0;
    while (start < text.length()) {
      int end = Math.min(start + MAX_INLINE_LENGTH, text.length());
      if (end < text.length()) {
        int lastSpace = text.lastIndexOf(' ', end - 1);
        if (lastSpace > start) {
          end = lastSpace + 1;
        }
      }
      chunks.add(parseInline(text.substring(start, end), depth, allowLinks));
      start = end;
    }
    return new TdApi.RichTexts(chunks.toArray(new TdApi.RichText[0]));
  }

  private TdApi.RichText parseInline (String text, int depth, boolean allowLinks) {
    if (depth > MAX_DEPTH) {
      return new TdApi.RichTextPlain(text);
    }
    if (text.length() > MAX_INLINE_LENGTH) {
      return parseInlineInChunks(text, depth, allowLinks);
    }
    List<TdApi.RichText> parts = new ArrayList<>();
    StringBuilder plain = new StringBuilder();
    int i = 0;
    while (i < text.length()) {
      char c = text.charAt(i);

      if (c == '\\' && i + 1 < text.length()) {
        char next = text.charAt(i + 1);
        if (ESCAPABLE.indexOf(next) != -1) {
          plain.append(next);
          i += 2;
          continue;
        }
        if (next == '\n') {
          plain.append('\n');
          i += 2;
          continue;
        }
      }

      if (c == '`') {
        int run = runLength(text, i, '`');
        int close = findBacktickRun(text, i + run, run);
        if (close != -1) {
          flush(parts, plain);
          String code = text.substring(i + run, close).replace('\n', ' ');
          if (code.length() > 2 && code.startsWith(" ") && code.endsWith(" ") &&
              !code.trim().isEmpty()) {
            code = code.substring(1, code.length() - 1);
          }
          parts.add(new TdApi.RichTextFixed(new TdApi.RichTextPlain(code)));
          i = close + run;
          continue;
        }
        plain.append(text, i, i + run);
        i += run;
        continue;
      }

      if (c == '[' && i + 1 < text.length() && text.charAt(i + 1) == '^') {
        Matcher footnote = FOOTNOTE_REFERENCE.matcher(text).region(i, text.length());
        if (footnote.lookingAt()) {
          String id = normalizeLabel(footnote.group(1));
          if (footnoteDefinitions.containsKey(id)) {
            flush(parts, plain);
            parts.add(footnoteReference(id));
            i = footnote.end();
            continue;
          }
        }
      }

      if (c == '[' || (c == '!' && i + 1 < text.length() && text.charAt(i + 1) == '[')) {
        boolean image = c == '!';
        int labelStart = i + (image ? 2 : 1);
        int labelEnd = findClosingBracket(text, labelStart);
        if (labelEnd != -1) {
          String labelSource = text.substring(labelStart, labelEnd);
          int after = labelEnd + 1;
          String destination = null;
          int end = -1;
          if (after < text.length() && text.charAt(after) == '(') {
            int urlEnd = findClosingParen(text, after + 1);
            if (urlEnd != -1) {
              destination = extractDestination(text.substring(after + 1, urlEnd));
              end = urlEnd + 1;
            }
          } else if (after < text.length() && text.charAt(after) == '[') {
            int referenceEnd = findClosingBracket(text, after + 1);
            if (referenceEnd != -1) {
              String id = text.substring(after + 1, referenceEnd);
              destination = references.get(normalizeLabel(id.isEmpty() ? labelSource : id));
              end = referenceEnd + 1;
            }
          } else {
            destination = references.get(normalizeLabel(labelSource));
            end = after;
          }
          if (destination != null) {
            flush(parts, plain);
            parts.add(link(parseInline(labelSource, depth + 1, false), destination));
            i = end;
            continue;
          }
        }
      }

      if (c == '<') {
        if (text.startsWith("<!--", i)) {
          int commentEnd = text.indexOf("-->", i + 4);
          if (commentEnd != -1) {
            i = commentEnd + 3;
            continue;
          }
        }
        Matcher tag = HTML_TAG.matcher(text).region(i, text.length());
        if (tag.lookingAt()) {
          i = parseHtmlTag(tag, text, depth, allowLinks, parts, plain);
          continue;
        }
      }

      if (c == '&') {
        Matcher entity = HTML_ENTITY.matcher(text).region(i, text.length());
        if (entity.lookingAt()) {
          String decoded = decodeEntity(entity.group(1));
          if (decoded != null) {
            plain.append(decoded);
            i = entity.end();
            continue;
          }
        }
      }

      if (c == '<' && allowLinks) {
        int close = text.indexOf('>', i + 1);
        if (close != -1) {
          String inner = text.substring(i + 1, close);
          if (AUTOLINK.matcher(inner).matches() && inner.indexOf(' ') == -1) {
            flush(parts, plain);
            parts.add(link(new TdApi.RichTextPlain(inner), inner));
            i = close + 1;
            continue;
          }
        }
      }

      if (allowLinks && (c == 'h' || c == 'm' || c == 't') &&
          (i == 0 || !Character.isLetterOrDigit(text.charAt(i - 1)))) {
        Matcher autolink = AUTOLINK.matcher(text).region(i, text.length());
        if (autolink.lookingAt()) {
          String url = trimTrailingPunctuation(autolink.group());
          flush(parts, plain);
          parts.add(link(new TdApi.RichTextPlain(url), url));
          i += url.length();
          continue;
        }
      }

      if (c == '*' || c == '_' || c == '~') {
        int run = runLength(text, i, c);
        int length = c == '~' ? (run >= 2 ? 2 : 0) : Math.min(run, 3);
        if (length > 0 && canOpen(text, i, run, c)) {
          int close = findClosingDelimiter(text, i + run, c, length);
          if (close != -1) {
            flush(parts, plain);
            TdApi.RichText inner =
                parseInline(text.substring(i + length, close), depth + 1, allowLinks);
            parts.add(wrap(inner, c, length));
            i = close + length;
            continue;
          }
        }
        plain.append(text, i, i + run);
        i += run;
        continue;
      }

      plain.append(c);
      i++;
    }
    flush(parts, plain);
    if (parts.isEmpty()) {
      return new TdApi.RichTextPlain("");
    }
    return parts.size() == 1
        ? parts.get(0)
        : new TdApi.RichTexts(parts.toArray(new TdApi.RichText[0]));
  }

  private int parseHtmlTag (
      Matcher tag,
      String text,
      int depth,
      boolean allowLinks,
      List<TdApi.RichText> parts,
      StringBuilder plain
  ) {
    String name = tag.group(2).toLowerCase(Locale.ROOT);
    int tagEnd = tag.end();
    if (!tag.group(1).isEmpty()) {
      return tagEnd;
    }
    Map<String, String> attributes = parseHtmlAttributes(tag.group(3));
    if (name.equals("br")) {
      plain.append('\n');
      return tagEnd;
    }
    if (name.equals("img")) {
      String alt = attributes.get("alt");
      String source = attributes.get("src");
      if (alt != null && !alt.isEmpty() && source != null) {
        flush(parts, plain);
        parts.add(link(new TdApi.RichTextPlain(alt), source));
      }
      return tagEnd;
    }
    if (!isFormattingTag(name)) {
      return tagEnd;
    }
    Matcher close = Pattern
        .compile("</" + name + "\\s*>", Pattern.CASE_INSENSITIVE)
        .matcher(text)
        .region(tagEnd, text.length());
    if (!close.find()) {
      return tagEnd;
    }
    flush(parts, plain);
    TdApi.RichText inner =
        parseInline(text.substring(tagEnd, close.start()), depth + 1, allowLinks);
    parts.add(wrapHtml(name, inner, attributes, allowLinks));
    return close.end();
  }

  private static boolean isFormattingTag (String name) {
    switch (name) {
      case "b": case "strong": case "i": case "em": case "cite": case "u": case "ins":
      case "s": case "strike": case "del": case "code": case "kbd": case "tt": case "samp":
      case "sub": case "sup": case "a":
        return true;
    }
    return false;
  }

  private static TdApi.RichText wrapHtml (
      String name,
      TdApi.RichText inner,
      Map<String, String> attributes,
      boolean allowLinks
  ) {
    switch (name) {
      case "b": case "strong":
        return new TdApi.RichTextBold(inner);
      case "i": case "em": case "cite":
        return new TdApi.RichTextItalic(inner);
      case "u": case "ins":
        return new TdApi.RichTextUnderline(inner);
      case "s": case "strike": case "del":
        return new TdApi.RichTextStrikethrough(inner);
      case "code": case "kbd": case "tt": case "samp":
        return new TdApi.RichTextFixed(inner);
      case "sub":
        return new TdApi.RichTextSubscript(inner);
      case "sup":
        return new TdApi.RichTextSuperscript(inner);
      default: {
        String href = attributes.get("href");
        return allowLinks && href != null ? link(inner, href) : inner;
      }
    }
  }

  private static Map<String, String> parseHtmlAttributes (String source) {
    Map<String, String> attributes = new HashMap<>();
    Matcher matcher = HTML_ATTRIBUTE.matcher(source);
    while (matcher.find()) {
      attributes.put(
          matcher.group(1).toLowerCase(Locale.ROOT),
          matcher.group(2) != null ? matcher.group(2) : matcher.group(3)
      );
    }
    return attributes;
  }

  private static String decodeEntity (String entity) {
    if (entity.charAt(0) == '#') {
      try {
        int codePoint = entity.charAt(1) == 'x' || entity.charAt(1) == 'X'
            ? Integer.parseInt(entity.substring(2), 16)
            : Integer.parseInt(entity.substring(1));
        return Character.isValidCodePoint(codePoint) && codePoint > 0
            ? new String(Character.toChars(codePoint))
            : null;
      } catch (NumberFormatException e) {
        return null;
      }
    }
    switch (entity) {
      case "amp": return "&";
      case "lt": return "<";
      case "gt": return ">";
      case "quot": return "\"";
      case "apos": return "'";
      case "nbsp": return "\u00A0";
    }
    return null;
  }

  private static TdApi.RichText wrap (TdApi.RichText inner, char delimiter, int length) {
    if (delimiter == '~') {
      return new TdApi.RichTextStrikethrough(inner);
    }
    switch (length) {
      case 1:
        return new TdApi.RichTextItalic(inner);
      case 2:
        return new TdApi.RichTextBold(inner);
      default:
        return new TdApi.RichTextBold(new TdApi.RichTextItalic(inner));
    }
  }

  private static TdApi.RichText link (TdApi.RichText label, String destination) {
    if (destination.startsWith("#")) {
      return new TdApi.RichTextAnchorLink(
          label,
          destination.substring(1).toLowerCase(Locale.ROOT),
          ""
      );
    }
    if (destination.startsWith("mailto:")) {
      return new TdApi.RichTextEmailAddress(label, destination.substring("mailto:".length()));
    }
    String lower = destination.toLowerCase(Locale.ROOT);
    if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("tg://")) {
      return new TdApi.RichTextUrl(label, destination, false);
    }
    return label;
  }

  private static String extractDestination (String raw) {
    String trimmed = raw.trim();
    if (trimmed.startsWith("<")) {
      int close = trimmed.indexOf('>');
      if (close != -1) {
        return trimmed.substring(1, close);
      }
    }
    int space = trimmed.indexOf(' ');
    return space == -1 ? trimmed : trimmed.substring(0, space);
  }

  private static String trimTrailingPunctuation (String url) {
    int end = url.length();
    int open = countOf(url, end, '(');
    int close = countOf(url, end, ')');
    while (end > 0) {
      char last = url.charAt(end - 1);
      if (last == ')' ? close > open : ".,;:!?]}'\"".indexOf(last) != -1) {
        if (last == ')') {
          close--;
        }
        end--;
      } else {
        break;
      }
    }
    return url.substring(0, end);
  }

  private static int countOf (String text, int end, char c) {
    int count = 0;
    for (int i = 0; i < end; i++) {
      if (text.charAt(i) == c) {
        count++;
      }
    }
    return count;
  }

  private static void flush (List<TdApi.RichText> parts, StringBuilder plain) {
    if (plain.length() > 0) {
      parts.add(new TdApi.RichTextPlain(plain.toString()));
      plain.setLength(0);
    }
  }

  private static int runLength (String text, int from, char c) {
    int end = from;
    while (end < text.length() && text.charAt(end) == c) {
      end++;
    }
    return end - from;
  }

  private static int findBacktickRun (String text, int from, int length) {
    int i = from;
    while (i < text.length()) {
      if (text.charAt(i) == '`') {
        int run = runLength(text, i, '`');
        if (run == length) {
          return i;
        }
        i += run;
      } else {
        i++;
      }
    }
    return -1;
  }

  private static int findClosingBracket (String text, int from) {
    int depth = 1;
    for (int i = from; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '\\') {
        i++;
      } else if (c == '[') {
        depth++;
      } else if (c == ']' && --depth == 0) {
        return i;
      }
    }
    return -1;
  }

  private static int findClosingParen (String text, int from) {
    int depth = 1;
    for (int i = from; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '\\') {
        i++;
      } else if (c == '(') {
        depth++;
      } else if (c == ')' && --depth == 0) {
        return i;
      }
    }
    return -1;
  }

  private static boolean canOpen (String text, int index, int run, char delimiter) {
    int after = index + run;
    if (after >= text.length() || Character.isWhitespace(text.charAt(after))) {
      return false;
    }
    return delimiter != '_' || index == 0 || !Character.isLetterOrDigit(text.charAt(index - 1));
  }

  private static int findClosingDelimiter (String text, int from, char delimiter, int length) {
    int i = from;
    int nested = 0;
    while (i < text.length()) {
      char c = text.charAt(i);
      if (c == '\\') {
        i += 2;
        continue;
      }
      if (c == '`') {
        int run = runLength(text, i, '`');
        int close = findBacktickRun(text, i + run, run);
        i = close == -1 ? i + run : close + run;
        continue;
      }
      if (c == delimiter) {
        int run = runLength(text, i, delimiter);
        boolean closes = i > from && run >= length && !Character.isWhitespace(text.charAt(i - 1));
        if (closes && delimiter == '_') {
          int end = i + length;
          closes = end >= text.length() || !Character.isLetterOrDigit(text.charAt(end));
        }
        if (closes) {
          int unmatched = run - Math.min(nested, run);
          nested -= run - unmatched;
          if (unmatched >= length) {
            return i + run - length;
          }
        } else if (i + run < text.length() && !Character.isWhitespace(text.charAt(i + run))) {
          nested += run;
        }
        i += run;
        continue;
      }
      i++;
    }
    return -1;
  }
}
