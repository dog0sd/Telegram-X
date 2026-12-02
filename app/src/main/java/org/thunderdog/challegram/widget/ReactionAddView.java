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
package org.thunderdog.challegram.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeInvalidateListener;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;

import me.vkryl.core.ColorUtils;

public class ReactionAddView extends View implements ThemeInvalidateListener {
  private static final float HEIGHT_DP = 104f;
  private static final float CIRCLE_CENTER_Y_DP = 40f;
  private static final float CIRCLE_RADIUS_DP = 22f;
  private static final float CIRCLE_ALPHA = .12f;
  private static final float BADGE_RADIUS_DP = 9f;
  private static final float BADGE_BORDER_DP = 1.5f;
  private static final float CAPTION_BASELINE_DP = 82f;
  private static final float CAPTION_TEXT_SIZE_DP = 11f;
  private static final float CAPTION_PADDING_DP = 4f;

  private final Drawable plusIcon;
  private final Drawable lockIcon;
  private final TextPaint captionPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
  private CharSequence caption = "";
  private CharSequence displayedCaption = "";
  private float captionWidth;
  private boolean locked;

  public static int getDefaultHeight () {
    return Screen.dp(HEIGHT_DP);
  }

  public ReactionAddView (Context context) {
    super(context);
    plusIcon = Drawables.get(getResources(), R.drawable.baseline_add_24);
    lockIcon = Drawables.get(getResources(), R.drawable.baseline_lock_16);
  }

  public void set (CharSequence caption, boolean locked) {
    this.caption = caption != null ? caption : "";
    this.locked = locked;
    updateDisplayedCaption();
    invalidate();
  }

  @Override
  protected void onSizeChanged (int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    updateDisplayedCaption();
  }

  private void updateDisplayedCaption () {
    captionPaint.setTypeface(Fonts.getRobotoRegular());
    captionPaint.setTextSize(Screen.dp(CAPTION_TEXT_SIZE_DP));
    final int availableWidth = getMeasuredWidth() - Screen.dp(CAPTION_PADDING_DP) * 2;
    displayedCaption = availableWidth > 0 ? TextUtils.ellipsize(caption, captionPaint, availableWidth, TextUtils.TruncateAt.END) : "";
    captionWidth = captionPaint.measureText(displayedCaption, 0, displayedCaption.length());
  }

  @Override
  protected void onDraw (@NonNull Canvas c) {
    final int cx = getMeasuredWidth() / 2;
    final int cy = Screen.dp(CIRCLE_CENTER_Y_DP);
    final int radius = Screen.dp(CIRCLE_RADIUS_DP);
    final int accent = Theme.getColor(ColorId.textNeutral);

    c.drawCircle(cx, cy, radius, Paints.fillingPaint(ColorUtils.alphaColor(CIRCLE_ALPHA, accent)));
    Drawables.drawCentered(c, plusIcon, cx, cy, Paints.getPorterDuffPaint(accent));

    if (locked) {
      final float badgeX = cx + radius * .72f;
      final float badgeY = cy + radius * .72f;
      final int badgeRadius = Screen.dp(BADGE_RADIUS_DP);
      c.drawCircle(badgeX, badgeY, badgeRadius, Paints.fillingPaint(Theme.fillingColor()));
      c.drawCircle(badgeX, badgeY, badgeRadius - Screen.dp(BADGE_BORDER_DP), Paints.fillingPaint(accent));
      Drawables.drawCentered(c, lockIcon, badgeX, badgeY, Paints.getPorterDuffPaint(Theme.fillingColor()));
    }

    captionPaint.setColor(Theme.getColor(ColorId.text));
    c.drawText(displayedCaption, 0, displayedCaption.length(), cx - captionWidth / 2f, Screen.dp(CAPTION_BASELINE_DP), captionPaint);
  }

  @Override
  public void onThemeInvalidate (boolean isTempUpdate) {
    invalidate();
  }
}
