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
 *
 * File created on 02/12/2026
 */
package org.thunderdog.challegram.widget;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.widget.FrameLayoutFix;

public class FloatingVideoLayout extends FrameLayoutFix implements FactorAnimator.Target {
  private static final long SNAP_DURATION_MS = 220L;
  private static final float SNAP_FACTOR_START = 0f, SNAP_FACTOR_END = 1f;

  private final int touchSlop;
  private final FactorAnimator snapAnimator = new FactorAnimator(0, this, AnimatorUtils.DECELERATE_INTERPOLATOR, SNAP_DURATION_MS);
  private View attachedParent;
  private final View.OnLayoutChangeListener parentLayoutListener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
    if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
      applyCorner();
    }
  };

  private boolean isRight = true, isBottom = true;
  private int margin, insetTop, insetBottom;
  private boolean isDragging;
  private float downRawX, downRawY, startTranslationX, startTranslationY;
  private float snapFromX, snapFromY, snapToX, snapToY;

  public FloatingVideoLayout (@NonNull Context context) {
    super(context);
    touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
  }

  public void setBounds (int margin, int insetTop, int insetBottom) {
    if (this.margin != margin || this.insetTop != insetTop || this.insetBottom != insetBottom) {
      this.margin = margin;
      this.insetTop = insetTop;
      this.insetBottom = insetBottom;
      applyCorner();
    }
  }

  @Override
  protected void onAttachedToWindow () {
    super.onAttachedToWindow();
    if (getParent() instanceof View) {
      attachedParent = (View) getParent();
      attachedParent.addOnLayoutChangeListener(parentLayoutListener);
      applyCorner();
    }
  }

  @Override
  protected void onDetachedFromWindow () {
    super.onDetachedFromWindow();
    if (attachedParent != null) {
      attachedParent.removeOnLayoutChangeListener(parentLayoutListener);
      attachedParent = null;
    }
    snapAnimator.cancel();
    isDragging = false;
    applyCorner();
  }

  @Override
  protected void onLayout (boolean changed, int left, int top, int right, int bottom) {
    super.onLayout(changed, left, top, right, bottom);
    if (changed) {
      applyCorner();
    }
  }

  private float cornerX (boolean isRight) {
    final View parent = (View) getParent();
    return isRight ? parent.getMeasuredWidth() - getMeasuredWidth() - margin : margin;
  }

  private float cornerY (boolean isBottom) {
    final View parent = (View) getParent();
    return isBottom ? parent.getMeasuredHeight() - getMeasuredHeight() - insetBottom - margin : insetTop + margin;
  }

  private void applyCorner () {
    if (!(getParent() instanceof View) || isDragging || snapAnimator.isAnimating()) {
      return;
    }
    setTranslationX(cornerX(isRight));
    setTranslationY(cornerY(isBottom));
  }

  @Override
  public boolean onInterceptTouchEvent (MotionEvent e) {
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        downRawX = e.getRawX();
        downRawY = e.getRawY();
        isDragging = false;
        break;
      case MotionEvent.ACTION_MOVE:
        if (!isDragging && Math.hypot(e.getRawX() - downRawX, e.getRawY() - downRawY) > touchSlop) {
          startDragging(e);
          getParent().requestDisallowInterceptTouchEvent(true);
          return true;
        }
        break;
    }
    return false;
  }

  @Override
  public boolean onTouchEvent (MotionEvent e) {
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_MOVE:
        if (isDragging) {
          setTranslationX(startTranslationX + e.getRawX() - downRawX);
          setTranslationY(startTranslationY + e.getRawY() - downRawY);
        }
        return true;
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL:
        if (isDragging) {
          isDragging = false;
          snapToNearestCorner();
        }
        return true;
    }
    return isDragging;
  }

  private void startDragging (MotionEvent e) {
    snapAnimator.cancel();
    isDragging = true;
    downRawX = e.getRawX();
    downRawY = e.getRawY();
    startTranslationX = getTranslationX();
    startTranslationY = getTranslationY();
  }

  private void snapToNearestCorner () {
    final View parent = (View) getParent();
    final float centerX = getTranslationX() + getMeasuredWidth() / 2f;
    final float centerY = getTranslationY() + getMeasuredHeight() / 2f;
    isRight = centerX > parent.getMeasuredWidth() / 2f;
    isBottom = centerY > parent.getMeasuredHeight() / 2f;
    snapFromX = getTranslationX();
    snapFromY = getTranslationY();
    snapToX = cornerX(isRight);
    snapToY = cornerY(isBottom);
    snapAnimator.forceFactor(SNAP_FACTOR_START);
    snapAnimator.animateTo(SNAP_FACTOR_END);
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    setTranslationX(snapFromX + (snapToX - snapFromX) * factor);
    setTranslationY(snapFromY + (snapToY - snapFromY) * factor);
  }

  @Override
  public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
    if (finalFactor == SNAP_FACTOR_END) {
      applyCorner();
    }
  }
}
