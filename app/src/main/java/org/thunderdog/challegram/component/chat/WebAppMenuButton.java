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

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.util.text.Text;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.StringUtils;

public class WebAppMenuButton extends View implements FactorAnimator.Target {
  public interface Callback {
    void onWebAppMenuButtonWidthChanged (WebAppMenuButton button);
  }

  private static final float PILL_HEIGHT = 32f;
  private static final float MARGIN_START = 8f;
  private static final float MARGIN_END = 2f;
  private static final float ICON_PADDING = 7f;
  private static final float TEXT_GAP = 6f;
  private static final float TEXT_PADDING_END = 12f;
  private static final float TEXT_SIZE = 15f;
  private static final float PRESSED_OVERLAY_ALPHA = .15f;
  private static final long ANIMATION_DURATION = 180L;

  private static final int ANIMATOR_EXPAND = 0;
  private static final int ANIMATOR_PRESS = 1;

  private final Drawable icon;
  private final BoolAnimator expandAnimator = new BoolAnimator(ANIMATOR_EXPAND, this, AnimatorUtils.DECELERATE_INTERPOLATOR, ANIMATION_DURATION);
  private final BoolAnimator pressAnimator = new BoolAnimator(ANIMATOR_PRESS, this, AnimatorUtils.DECELERATE_INTERPOLATOR, ANIMATION_DURATION);

  private @Nullable Callback callback;
  private @Nullable String text;
  private @Nullable String displayText;
  private boolean fakeBold;
  private float textWidth;
  private int maxWidth;

  public WebAppMenuButton (Context context) {
    super(context);
    this.icon = Drawables.get(getResources(), R.drawable.baseline_menu_18);
  }

  public void setCallback (@Nullable Callback callback) {
    this.callback = callback;
  }

  public void setText (@Nullable String text) {
    if (StringUtils.equalsOrBothEmpty(this.text, text)) {
      return;
    }
    this.text = text;
    this.fakeBold = !StringUtils.isEmpty(text) && Text.needFakeBold(text);
    setContentDescription(text);
    updateDisplayText();
  }

  public void setMaxWidth (int maxWidth) {
    if (this.maxWidth != maxWidth) {
      this.maxWidth = maxWidth;
      updateDisplayText();
    }
  }

  private void updateDisplayText () {
    float maxTextWidth = maxWidth - getCollapsedWidth() - getTextExtraWidth();
    CharSequence ellipsized = StringUtils.isEmpty(text) || maxTextWidth <= 0 ? null : TextUtils.ellipsize(text, getTextPaint(), maxTextWidth, TextUtils.TruncateAt.END);
    String displayText = StringUtils.isEmpty(ellipsized) ? null : ellipsized.toString();
    if (StringUtils.equalsOrBothEmpty(this.displayText, displayText)) {
      return;
    }
    this.displayText = displayText;
    this.textWidth = displayText != null ? U.measureText(displayText, getTextPaint()) : 0f;
    notifyWidthChanged();
  }

  public void setExpanded (boolean expanded, boolean animated) {
    expandAnimator.setValue(expanded, animated && getVisibility() == View.VISIBLE);
  }

  public int getCurrentWidth () {
    return Screen.dp(MARGIN_START) + (int) getPillWidth() + Screen.dp(MARGIN_END);
  }

  private int getCollapsedWidth () {
    return Screen.dp(MARGIN_START) + (int) getCollapsedPillWidth() + Screen.dp(MARGIN_END);
  }

  private float getTextExtraWidth () {
    return Screen.dp(TEXT_GAP) + Screen.dp(TEXT_PADDING_END) - Screen.dp(ICON_PADDING);
  }

  private float getCollapsedPillWidth () {
    return Screen.dp(ICON_PADDING) * 2 + icon.getMinimumWidth();
  }

  private float getPillWidth () {
    float expandedExtra = displayText != null ? textWidth + getTextExtraWidth() : 0f;
    return getCollapsedPillWidth() + expandedExtra * expandAnimator.getFloatValue();
  }

  private TextPaint getTextPaint () {
    return Paints.getMediumTextPaint(TEXT_SIZE, Theme.getColor(ColorId.circleButtonRegularIcon), fakeBold);
  }

  private void notifyWidthChanged () {
    requestLayout();
    invalidate();
    if (callback != null) {
      callback.onWebAppMenuButtonWidthChanged(this);
    }
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    if (id == ANIMATOR_EXPAND) {
      notifyWidthChanged();
    } else {
      invalidate();
    }
  }

  @Override
  public void setPressed (boolean pressed) {
    super.setPressed(pressed);
    pressAnimator.setValue(pressed, true);
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    setMeasuredDimension(getCurrentWidth(), getDefaultSize(getSuggestedMinimumHeight(), heightMeasureSpec));
  }

  @Override
  public boolean onTouchEvent (MotionEvent e) {
    return getVisibility() == View.VISIBLE && super.onTouchEvent(e);
  }

  @Override
  protected void onDraw (Canvas c) {
    boolean rtl = Lang.rtl();
    float pillWidth = getPillWidth();
    float pillHeight = Screen.dp(PILL_HEIGHT);
    float top = (getMeasuredHeight() - pillHeight) / 2f;
    float left = rtl ? getMeasuredWidth() - Screen.dp(MARGIN_START) - pillWidth : Screen.dp(MARGIN_START);
    float radius = pillHeight / 2f;

    RectF rectF = Paints.getRectF();
    rectF.set(left, top, left + pillWidth, top + pillHeight);
    c.drawRoundRect(rectF, radius, radius, Paints.fillingPaint(Theme.getColor(ColorId.circleButtonRegular)));

    int contentColor = Theme.getColor(ColorId.circleButtonRegularIcon);
    float pressFactor = pressAnimator.getFloatValue();
    if (pressFactor > 0f) {
      c.drawRoundRect(rectF, radius, radius, Paints.fillingPaint(ColorUtils.alphaColor(PRESSED_OVERLAY_ALPHA * pressFactor, contentColor)));
    }

    float iconWidth = icon.getMinimumWidth();
    float iconLeft = rtl ? rectF.right - Screen.dp(ICON_PADDING) - iconWidth : rectF.left + Screen.dp(ICON_PADDING);
    Drawables.draw(c, icon, iconLeft, rectF.centerY() - icon.getMinimumHeight() / 2f, Paints.getPorterDuffPaint(contentColor));

    float expandFactor = expandAnimator.getFloatValue();
    if (displayText == null || expandFactor == 0f) {
      return;
    }
    TextPaint paint = getTextPaint();
    paint.setColor(ColorUtils.alphaColor(expandFactor, contentColor));
    float textLeft = rtl ? iconLeft - Screen.dp(TEXT_GAP) - textWidth : iconLeft + iconWidth + Screen.dp(TEXT_GAP);
    float baseline = rectF.centerY() - (paint.descent() + paint.ascent()) / 2f;
    c.save();
    c.clipRect(rectF);
    c.drawText(displayText, textLeft, baseline, paint);
    c.restore();
  }
}
