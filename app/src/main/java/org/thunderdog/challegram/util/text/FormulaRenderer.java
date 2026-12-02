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
package org.thunderdog.challegram.util.text;

import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.unsorted.AppContext;

import ru.noties.jlatexmath.JLatexMathAndroid;
import ru.noties.jlatexmath.JLatexMathDrawable;

public final class FormulaRenderer {
  private static boolean initialized;

  private FormulaRenderer () { }

  @Nullable
  public static synchronized Drawable render (String expression, float textSizePx, @ColorInt int color) {
    try {
      if (!initialized) {
        JLatexMathAndroid.init(AppContext.get());
        initialized = true;
      }
      return JLatexMathDrawable.builder(expression)
        .textSize(textSizePx)
        .color(color)
        .align(JLatexMathDrawable.ALIGN_CENTER)
        .build();
    } catch (RuntimeException | LinkageError e) {
      Log.e("Unable to render formula", e);
      return null;
    }
  }
}
