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
package org.thunderdog.challegram.component.chat;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.util.DrawableProvider;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.core.ColorUtils;

public final class TranscribeButton implements FactorAnimator.Target {
  public static final float WIDTH = 28f;
  public static final float HEIGHT = 22f;
  private static final float RADIUS = 6f;
  private static final float ICON_SCALE = .8f;

  private static final float GLYPH_GRID = 24f;
  private static final float GLYPH_STROKE = 2.4f;
  private static final float[][] GLYPH_BARS = {{2f, 9f, 6f}, {5.8f, 5f, 14f}, {9.6f, 7.8f, 8.4f}};
  private static final float[][] GLYPH_LINES = {{14.2f, 6.6f, 7.8f}, {14.2f, 10.8f, 7.8f}, {14.2f, 15f, 4.8f}};
  private static final long PULSE_DURATION_MS = 1200L;

  private final Runnable invalidate;
  private final BoolAnimator isOpen = new BoolAnimator(0, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180L);
  private final BoolAnimator isLoading = new BoolAnimator(1, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180L);

  private final RectF bounds = new RectF();

  private boolean caught;
  private float caughtX, caughtY;

  public TranscribeButton (@NonNull Runnable invalidate) {
    this.invalidate = invalidate;
  }

  public void setState (boolean isOpen, boolean isLoading, boolean animated) {
    this.isOpen.setValue(isOpen, animated);
    this.isLoading.setValue(isLoading, animated);
  }

  public static int getWidth () {
    return Screen.dp(WIDTH);
  }

  public static int getHeight () {
    return Screen.dp(HEIGHT);
  }

  public void getBounds (RectF outRect) {
    outRect.set(bounds);
  }

  public <T extends View & DrawableProvider> void draw (T view, Canvas c, float left, float top, int backgroundColor, int iconColor, float alpha) {
    bounds.set(left, top, left + getWidth(), top + getHeight());
    if (alpha <= 0f) {
      return;
    }
    final float radius = Screen.dp(RADIUS);
    c.drawRoundRect(bounds, radius, radius, Paints.fillingPaint(ColorUtils.alphaColor(alpha, backgroundColor)));

    final float openFactor = isOpen.getFloatValue();
    final float loadingFactor = isLoading.getFloatValue();
    final float cx = bounds.centerX(), cy = bounds.centerY();
    if (openFactor < 1f) {
      drawGlyph(c, cx, cy, 1f - openFactor, loadingFactor, iconColor, alpha);
    }
    if (openFactor > 0f) {
      drawIcon(view, c, R.drawable.baseline_keyboard_arrow_up_24, cx, cy, openFactor, iconColor, alpha);
    }
    if (loadingFactor > 0f) {
      invalidate.run();
    }
  }

  private static float pulse (long now, float phase) {
    return .5f - .5f * (float) Math.cos(2 * Math.PI * ((now % PULSE_DURATION_MS) / (float) PULSE_DURATION_MS + phase));
  }

  private static void drawGlyph (Canvas c, float cx, float cy, float factor, float loadingFactor, int color, float alpha) {
    final float unit = Screen.dp(24f * ICON_SCALE) / GLYPH_GRID * (.6f + .4f * factor);
    final float left = cx - GLYPH_GRID / 2f * unit, top = cy - GLYPH_GRID / 2f * unit;
    final float stroke = GLYPH_STROKE * unit, radius = stroke / 2f;
    final long now = SystemClock.uptimeMillis();
    final RectF rect = Paints.getRectF();
    for (int i = 0; i < GLYPH_BARS.length; i++) {
      float[] bar = GLYPH_BARS[i];
      float scale = 1f - loadingFactor * (1f - (.35f + .65f * pulse(now, i / 6f)));
      float height = bar[2] * scale, barTop = bar[1] + (bar[2] - height) / 2f;
      rect.set(left + bar[0] * unit, top + barTop * unit, left + bar[0] * unit + stroke, top + (barTop + height) * unit);
      c.drawRoundRect(rect, radius, radius, Paints.fillingPaint(ColorUtils.alphaColor(alpha * factor, color)));
    }
    for (int i = 0; i < GLYPH_LINES.length; i++) {
      float[] line = GLYPH_LINES[i];
      float lineAlpha = 1f - loadingFactor * (1f - (.3f + .7f * pulse(now, i / 8f)));
      rect.set(left + line[0] * unit, top + line[1] * unit, left + (line[0] + line[2]) * unit, top + line[1] * unit + stroke);
      c.drawRoundRect(rect, radius, radius, Paints.fillingPaint(ColorUtils.alphaColor(alpha * factor * lineAlpha, color)));
    }
  }

  private static <T extends View & DrawableProvider> void drawIcon (T view, Canvas c, int res, float cx, float cy, float factor, int color, float alpha) {
    Drawable drawable = view.getSparseDrawable(res, 0);
    final float scale = (.6f + .4f * factor) * ICON_SCALE;
    final int saveCount = Views.save(c);
    c.scale(scale, scale, cx, cy);
    Drawables.draw(c, drawable, cx - drawable.getMinimumWidth() / 2f, cy - drawable.getMinimumHeight() / 2f, Paints.getPorterDuffPaint(ColorUtils.alphaColor(alpha * factor, color)));
    Views.restore(c, saveCount);
  }

  public boolean onTouchEvent (View view, MotionEvent e, Runnable onClick) {
    final float x = e.getX(), y = e.getY();
    switch (e.getAction()) {
      case MotionEvent.ACTION_DOWN: {
        final float padding = Screen.dp(4f);
        caught = x >= bounds.left - padding && x <= bounds.right + padding && y >= bounds.top - padding && y <= bounds.bottom + padding;
        caughtX = x;
        caughtY = y;
        return caught;
      }
      case MotionEvent.ACTION_MOVE: {
        if (caught && Math.max(Math.abs(x - caughtX), Math.abs(y - caughtY)) > Screen.getTouchSlop()) {
          caught = false;
        }
        return caught;
      }
      case MotionEvent.ACTION_UP: {
        if (caught) {
          caught = false;
          onClick.run();
          return true;
        }
        return false;
      }
      case MotionEvent.ACTION_CANCEL: {
        boolean wasCaught = caught;
        caught = false;
        return wasCaught;
      }
    }
    return false;
  }

  public void clearTouch () {
    caught = false;
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    invalidate.run();
  }
}
