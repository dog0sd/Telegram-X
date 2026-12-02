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
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextWrapper;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

import me.vkryl.core.ColorUtils;

final class RichMessageTable {
  private static final float PADDING_HORIZONTAL_DP = 10f;
  private static final float PADDING_VERTICAL_DP = 8f;
  private static final float PADDING_COMPACT_FACTOR = .6f;
  private static final float MIN_COLUMN_WIDTH_DP = 56f;
  private static final float BORDER_ALPHA = .3f;
  private static final float HEADER_ALPHA = .12f;
  private static final float STRIPE_ALPHA = .05f;

  private static final class Cell {
    final TdApi.PageBlockTableCell data;
    final int row;
    final int column;
    final int columnSpan;
    final int rowSpan;
    final TextWrapper text;
    int x, y, width, height;

    Cell (TdApi.PageBlockTableCell data, int row, int column, int columnSpan, int rowSpan, TextWrapper text) {
      this.data = data;
      this.row = row;
      this.column = column;
      this.columnSpan = columnSpan;
      this.rowSpan = rowSpan;
      this.text = text;
    }
  }

  private final TGMessage owner;
  private final TdApi.PageBlockTable table;
  private final List<Cell> cells = new ArrayList<>();
  private int rowCount;
  private int columnCount;
  private int width;
  private int height;

  RichMessageTable (TGMessage owner, TdApi.PageBlockTable table) {
    this.owner = owner;
    this.table = table;
    place();
  }

  private void place () {
    rowCount = table.cells.length;
    List<BitSet> occupied = new ArrayList<>(rowCount);
    for (int i = 0; i < rowCount; i++) {
      occupied.add(new BitSet());
    }
    for (int row = 0; row < rowCount; row++) {
      int column = 0;
      for (TdApi.PageBlockTableCell data : table.cells[row]) {
        column = occupied.get(row).nextClearBit(column);
        int columnSpan = Math.max(1, data.colspan);
        int rowSpan = Math.max(1, Math.min(data.rowspan, rowCount - row));
        for (int r = row; r < row + rowSpan; r++) {
          occupied.get(r).set(column, column + columnSpan);
        }
        cells.add(new Cell(data, row, column, columnSpan, rowSpan, data.text != null ? createText(data) : null));
        columnCount = Math.max(columnCount, column + columnSpan);
        column += columnSpan;
      }
    }
  }

  private TextWrapper createText (TdApi.PageBlockTableCell data) {
    TdApi.RichText richText = data.isHeader ? new TdApi.RichTextBold(data.text) : data.text;
    TextWrapper wrapper = TextWrapper.parseRichText(owner.controller(), owner.clickCallback(), richText, TGMessage.getTextStyleProvider(), owner.getTextColorSet(), owner.openParameters(), (w, text, media) -> owner.invalidate());
    wrapper.setViewProvider(owner.currentViews);
    switch (data.align != null ? data.align.getConstructor() : TdApi.PageBlockHorizontalAlignmentLeft.CONSTRUCTOR) {
      case TdApi.PageBlockHorizontalAlignmentCenter.CONSTRUCTOR:
        wrapper.addTextFlags(Text.FLAG_ALIGN_CENTER);
        break;
      case TdApi.PageBlockHorizontalAlignmentRight.CONSTRUCTOR:
        wrapper.addTextFlags(Text.FLAG_ALIGN_RIGHT);
        break;
      default:
        break;
    }
    return wrapper;
  }

  int getWidth () {
    return width;
  }

  int getHeight () {
    return height;
  }

  private int paddingHorizontal () {
    return Screen.dp(table.isCompact ? PADDING_HORIZONTAL_DP * PADDING_COMPACT_FACTOR : PADDING_HORIZONTAL_DP);
  }

  private int paddingVertical () {
    return Screen.dp(table.isCompact ? PADDING_VERTICAL_DP * PADDING_COMPACT_FACTOR : PADDING_VERTICAL_DP);
  }

  int build (int maxWidth) {
    if (columnCount == 0 || maxWidth <= 0) {
      width = height = 0;
      return 0;
    }
    final int paddingHorizontal = paddingHorizontal();
    final int paddingVertical = paddingVertical();
    int[] columnWidths = computeColumnWidths(maxWidth, paddingHorizontal);
    int[] columnX = prefixSums(columnWidths);

    int[] rowHeights = new int[rowCount];
    for (Cell cell : cells) {
      cell.x = columnX[cell.column];
      cell.width = columnX[cell.column + cell.columnSpan] - columnX[cell.column];
      int contentHeight = 0;
      if (cell.text != null) {
        cell.text.prepare(Math.max(1, cell.width - paddingHorizontal * 2));
        contentHeight = cell.text.getHeight();
      }
      cell.height = contentHeight + paddingVertical * 2;
      if (cell.rowSpan == 1) {
        rowHeights[cell.row] = Math.max(rowHeights[cell.row], cell.height);
      }
    }
    for (Cell cell : cells) {
      if (cell.rowSpan > 1) {
        int spanned = 0;
        for (int r = cell.row; r < cell.row + cell.rowSpan; r++) {
          spanned += rowHeights[r];
        }
        if (spanned < cell.height) {
          rowHeights[cell.row + cell.rowSpan - 1] += cell.height - spanned;
        }
      }
    }
    int[] rowY = prefixSums(rowHeights);
    for (Cell cell : cells) {
      cell.y = rowY[cell.row];
      cell.height = rowY[cell.row + cell.rowSpan] - rowY[cell.row];
    }
    width = columnX[columnCount];
    height = rowY[rowCount];
    return height;
  }

  private static int[] prefixSums (int[] sizes) {
    int[] sums = new int[sizes.length + 1];
    for (int i = 0; i < sizes.length; i++) {
      sums[i + 1] = sums[i] + sizes[i];
    }
    return sums;
  }

  private int[] computeColumnWidths (int maxWidth, int paddingHorizontal) {
    int[] natural = new int[columnCount];
    for (Cell cell : cells) {
      if (cell.text != null) {
        cell.text.prepare(maxWidth);
        int needed = cell.text.getWidth() + paddingHorizontal * 2;
        if (cell.columnSpan == 1) {
          natural[cell.column] = Math.max(natural[cell.column], needed);
        }
      }
    }
    for (Cell cell : cells) {
      if (cell.text != null && cell.columnSpan > 1) {
        int needed = cell.text.getWidth() + paddingHorizontal * 2;
        int spanned = 0;
        for (int c = cell.column; c < cell.column + cell.columnSpan; c++) {
          spanned += natural[c];
        }
        if (spanned < needed) {
          int share = (needed - spanned) / cell.columnSpan;
          int remainder = (needed - spanned) - share * cell.columnSpan;
          for (int c = cell.column; c < cell.column + cell.columnSpan; c++) {
            natural[c] += share + (c == cell.column + cell.columnSpan - 1 ? remainder : 0);
          }
        }
      }
    }
    int naturalTotal = 0;
    for (int value : natural) {
      naturalTotal += value;
    }
    if (naturalTotal <= maxWidth) {
      return natural;
    }
    return shrink(natural, maxWidth);
  }

  private static int[] shrink (int[] natural, int maxWidth) {
    final int minimum = Screen.dp(MIN_COLUMN_WIDTH_DP);
    int[] floors = new int[natural.length];
    int floorTotal = 0;
    long flexibleTotal = 0;
    for (int i = 0; i < natural.length; i++) {
      floors[i] = Math.min(natural[i], minimum);
      floorTotal += floors[i];
      flexibleTotal += natural[i] - floors[i];
    }
    if (floorTotal >= maxWidth) {
      return floors;
    }
    int[] result = new int[natural.length];
    int used = 0;
    for (int i = 0; i < natural.length; i++) {
      if (flexibleTotal > 0) {
        result[i] = floors[i] + (int) ((long) (maxWidth - floorTotal) * (natural[i] - floors[i]) / flexibleTotal);
      } else {
        result[i] = floors[i];
      }
      used += result[i];
    }
    result[result.length - 1] += maxWidth - used;
    return result;
  }

  void draw (Canvas c, int startX, int startY, int textColor, float alpha) {
    final int paddingHorizontal = paddingHorizontal();
    final int paddingVertical = paddingVertical();
    RectF rect = Paints.getRectF();
    for (Cell cell : cells) {
      rect.set(startX + cell.x, startY + cell.y, startX + cell.x + cell.width, startY + cell.y + cell.height);
      if (cell.data.isHeader) {
        c.drawRect(rect, Paints.fillingPaint(ColorUtils.alphaColor(alpha * HEADER_ALPHA, textColor)));
      } else if (table.isStriped && cell.row % 2 == 1) {
        c.drawRect(rect, Paints.fillingPaint(ColorUtils.alphaColor(alpha * STRIPE_ALPHA, textColor)));
      }
      if (table.isBordered) {
        c.drawRect(rect, Paints.strokeSeparatorPaint(ColorUtils.alphaColor(alpha * BORDER_ALPHA, textColor)));
      }
      if (cell.text != null) {
        int textHeight = cell.text.getHeight();
        int textTop = startY + cell.y + verticalOffset(cell, textHeight, paddingVertical);
        int left = startX + cell.x + paddingHorizontal;
        int right = startX + cell.x + cell.width - paddingHorizontal;
        cell.text.draw(c, left, right, 0, textTop, null, alpha, null);
      }
    }
  }

  private static int verticalOffset (Cell cell, int textHeight, int paddingVertical) {
    switch (cell.data.valign != null ? cell.data.valign.getConstructor() : TdApi.PageBlockVerticalAlignmentTop.CONSTRUCTOR) {
      case TdApi.PageBlockVerticalAlignmentMiddle.CONSTRUCTOR:
        return (cell.height - textHeight) / 2;
      case TdApi.PageBlockVerticalAlignmentBottom.CONSTRUCTOR:
        return cell.height - paddingVertical - textHeight;
      default:
        return paddingVertical;
    }
  }

  boolean onTouchEvent (View view, MotionEvent e) {
    for (Cell cell : cells) {
      if (cell.text != null && cell.text.onTouchEvent(view, e)) {
        return true;
      }
    }
    return false;
  }

  boolean performLongPress (View view) {
    for (Cell cell : cells) {
      if (cell.text != null && cell.text.performLongPress(view)) {
        return true;
      }
    }
    return false;
  }

  void destroy () {
    for (Cell cell : cells) {
      if (cell.text != null) {
        cell.text.performDestroy();
      }
    }
  }
}
