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
package org.thunderdog.challegram.webapp;

import android.content.Context;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class WebAppHaptics {
  private static final Set<String> IMPACT_STYLES = new HashSet<>(Arrays.asList("light", "medium", "heavy", "rigid", "soft"));
  private static final Set<String> NOTIFICATION_TYPES = new HashSet<>(Arrays.asList("error", "success", "warning"));

  private WebAppHaptics () { }

  public static void perform (View view, @Nullable JSONObject data) {
    if (data == null) {
      return;
    }
    String type = data.optString("type");
    switch (type) {
      case "impact": {
        String style = data.optString("impact_style");
        if (IMPACT_STYLES.contains(style)) {
          impact(view, style);
        }
        break;
      }
      case "notification": {
        String notificationType = data.optString("notification_type");
        if (NOTIFICATION_TYPES.contains(notificationType)) {
          notification(view, notificationType);
        }
        break;
      }
      case "selection_change":
        selectionChange(view);
        break;
    }
  }

  private static void impact (View view, String style) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      int primitive;
      float scale;
      switch (style) {
        case "light":
          primitive = VibrationEffect.Composition.PRIMITIVE_TICK;
          scale = .6f;
          break;
        case "heavy":
          primitive = VibrationEffect.Composition.PRIMITIVE_CLICK;
          scale = 1f;
          break;
        case "rigid":
          primitive = VibrationEffect.Composition.PRIMITIVE_TICK;
          scale = 1f;
          break;
        case "soft":
          primitive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? VibrationEffect.Composition.PRIMITIVE_LOW_TICK : VibrationEffect.Composition.PRIMITIVE_TICK;
          scale = .5f;
          break;
        case "medium":
        default:
          primitive = VibrationEffect.Composition.PRIMITIVE_CLICK;
          scale = .7f;
          break;
      }
      if (compose(view, new int[] {primitive}, new float[] {scale}, new int[] {0})) {
        return;
      }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      int effect;
      switch (style) {
        case "light":
        case "soft":
          effect = VibrationEffect.EFFECT_TICK;
          break;
        case "heavy":
        case "rigid":
          effect = VibrationEffect.EFFECT_HEAVY_CLICK;
          break;
        default:
          effect = VibrationEffect.EFFECT_CLICK;
          break;
      }
      if (vibrate(view, VibrationEffect.createPredefined(effect))) {
        return;
      }
    }
    switch (style) {
      case "light":
      case "soft":
        view.performHapticFeedback(Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP ? HapticFeedbackConstants.CLOCK_TICK : HapticFeedbackConstants.KEYBOARD_TAP);
        break;
      case "heavy":
      case "rigid":
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        break;
      default:
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        break;
    }
  }

  private static void notification (View view, String type) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      boolean composed;
      switch (type) {
        case "error":
          composed = compose(view,
            new int[] {VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_CLICK},
            new float[] {.8f, .8f, 1f}, new int[] {0, 70, 70});
          break;
        case "warning":
          composed = compose(view,
            new int[] {VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK},
            new float[] {1f, .7f}, new int[] {0, 110});
          break;
        case "success":
        default:
          composed = compose(view,
            new int[] {VibrationEffect.Composition.PRIMITIVE_TICK, VibrationEffect.Composition.PRIMITIVE_CLICK},
            new float[] {.6f, 1f}, new int[] {0, 90});
          break;
      }
      if (composed) {
        return;
      }
      view.performHapticFeedback("error".equals(type) ? HapticFeedbackConstants.REJECT : HapticFeedbackConstants.CONFIRM);
      return;
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      long[] timings;
      int[] amplitudes;
      switch (type) {
        case "error":
          timings = new long[] {0, 30, 60, 30, 60, 40};
          amplitudes = new int[] {0, 200, 0, 200, 0, 255};
          break;
        case "warning":
          timings = new long[] {0, 40, 100, 25};
          amplitudes = new int[] {0, 255, 0, 160};
          break;
        default:
          timings = new long[] {0, 20, 80, 35};
          amplitudes = new int[] {0, 140, 0, 255};
          break;
      }
      if (vibrate(view, VibrationEffect.createWaveform(timings, amplitudes, -1))) {
        return;
      }
    }
    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
  }

  private static void selectionChange (View view) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK);
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && compose(view, new int[] {VibrationEffect.Composition.PRIMITIVE_TICK}, new float[] {.4f}, new int[] {0})) {
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      view.performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE);
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    } else {
      view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }
  }

  @RequiresApi(Build.VERSION_CODES.R)
  private static boolean compose (View view, int[] primitives, float[] scales, int[] delays) {
    Vibrator vibrator = vibrator(view.getContext());
    if (vibrator == null || !vibrator.areAllPrimitivesSupported(primitives)) {
      return false;
    }
    VibrationEffect.Composition composition = VibrationEffect.startComposition();
    for (int i = 0; i < primitives.length; i++) {
      composition.addPrimitive(primitives[i], scales[i], delays[i]);
    }
    return vibrate(view, composition.compose());
  }

  @RequiresApi(Build.VERSION_CODES.O)
  private static boolean vibrate (View view, VibrationEffect effect) {
    Vibrator vibrator = vibrator(view.getContext());
    if (vibrator == null) {
      return false;
    }
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
      } else {
        vibrator.vibrate(effect);
      }
      return true;
    } catch (Throwable t) {
      return false;
    }
  }

  private static @Nullable Vibrator vibrator (Context context) {
    Vibrator vibrator;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      VibratorManager manager = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
      vibrator = manager != null ? manager.getDefaultVibrator() : null;
    } else {
      vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
    }
    return vibrator != null && vibrator.hasVibrator() ? vibrator : null;
  }
}
