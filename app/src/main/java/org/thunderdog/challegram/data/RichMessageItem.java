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
import java.util.List;

public abstract class RichMessageItem {
  public enum Style {
    BODY,
    CAPTION,
    CREDIT,
    HEADING
  }

  private String[] anchorNames;

  private RichMessageItem () { }

  @Nullable
  public String[] getAnchorNames () {
    return anchorNames;
  }

  void setAnchorNames (@Nullable String[] anchorNames) {
    this.anchorNames = anchorNames;
  }

  public static final class Text extends RichMessageItem {
    public final TdApi.FormattedText text;
    public final Style style;
    public final int level;

    Text (@NonNull TdApi.FormattedText text, @NonNull Style style) {
      this(text, style, 0);
    }

    Text (@NonNull TdApi.FormattedText text, @NonNull Style style, int level) {
      this.text = text;
      this.style = style;
      this.level = level;
    }
  }

  public static final class Rich extends RichMessageItem {
    public final TdApi.RichText richText;

    Rich (@NonNull TdApi.RichText richText) {
      this.richText = richText;
    }
  }

  public static final class Quote extends RichMessageItem {
    public final TdApi.FormattedText text;
    public final TdApi.FormattedText credit;

    Quote (@NonNull TdApi.FormattedText text, @Nullable TdApi.FormattedText credit) {
      this.text = text;
      this.credit = credit;
    }
  }

  public static final class ExpandableQuote extends RichMessageItem {
    public final TdApi.FormattedText text;
    public final TdApi.FormattedText credit;

    ExpandableQuote (@NonNull TdApi.FormattedText text, @Nullable TdApi.FormattedText credit) {
      this.text = text;
      this.credit = credit;
    }
  }

  public static final class Details extends RichMessageItem {
    public final TdApi.RichText header;
    public final TdApi.PageBlock[] blocks;
    public final boolean isOpen;

    Details (@NonNull TdApi.RichText header, @NonNull TdApi.PageBlock[] blocks, boolean isOpen) {
      this.header = header;
      this.blocks = blocks;
      this.isOpen = isOpen;
    }
  }

  public static final class Media extends RichMessageItem {
    public final List<TdApi.PageBlock> blocks = new ArrayList<>();

    Media (@NonNull List<TdApi.PageBlock> blocks) {
      this.blocks.addAll(blocks);
    }
  }

  public static final class Slideshow extends RichMessageItem {
    public final List<TdApi.PageBlock> blocks = new ArrayList<>();

    Slideshow (@NonNull List<TdApi.PageBlock> blocks) {
      this.blocks.addAll(blocks);
    }
  }

  public static final class Formula extends RichMessageItem {
    public final String expression;

    Formula (@NonNull String expression) {
      this.expression = expression;
    }
  }

  public static final class Code extends RichMessageItem {
    public final String language;
    public final String code;

    Code (@NonNull String language, @NonNull String code) {
      this.language = language;
      this.code = code;
    }
  }

  public static final class Divider extends RichMessageItem {
    Divider () { }
  }

  public static final class File extends RichMessageItem {
    public final TdApi.PageBlock block;

    File (@NonNull TdApi.PageBlock block) {
      this.block = block;
    }
  }

  public static final class Table extends RichMessageItem {
    public final TdApi.PageBlockTable table;

    Table (@NonNull TdApi.PageBlockTable table) {
      this.table = table;
    }
  }

  public static final class Map extends RichMessageItem {
    public final TdApi.PageBlockMap map;

    Map (@NonNull TdApi.PageBlockMap map) {
      this.map = map;
    }
  }

  public static final class ButtonRow extends RichMessageItem {
    public final TdApi.InlineButton[] buttons;

    ButtonRow (@NonNull TdApi.InlineButton[] buttons) {
      this.buttons = buttons;
    }
  }
}
