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
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.chat.TranscribeButton;
import org.thunderdog.challegram.component.chat.Waveform;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.util.DrawableProvider;
import org.thunderdog.challegram.util.text.TextColorSet;
import org.thunderdog.challegram.util.text.TextWrapper;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.animator.ListAnimator;
import me.vkryl.android.animator.ReplaceAnimator;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.MathUtils;
import me.vkryl.core.StringUtils;
import tgx.td.ChatId;

public final class SpeechRecognition implements FactorAnimator.Target {
  public interface Callback {
    void onTranscriptionLayoutChanged ();
    void invalidateTranscribeButton ();
  }

  private static final float TEXT_MARGIN = 8f;

  private static final int MAX_SKELETON_LINES = 3;
  private static final float SKELETON_LINE_HEIGHT = 20f;
  private static final float SKELETON_BAR_HEIGHT = 10f;
  private static final float[] SKELETON_LINE_WIDTHS = {1f, .84f, .58f};
  private static final long SHIMMER_DURATION_MS = 1100L;

  private static final long DRIP_DURATION_MS = 420L;
  private static final long DRIP_DURATION_VARIANCE_MS = 180L;
  private static final long DRIP_CHUNK_DELAY_MS = 5L;
  private static final long DRIP_SKELETON_DELAY_MS = 200L;
  private static final long DRIP_SKELETON_FADE_MS = 150L;
  private static final float DRIP_SPREAD = 34f;

  private static final long TOOLTIP_DURATION_MS = 3500L;
  private static final String ERROR_PREMIUM = "PREMIUM";
  private static final String ERROR_TRIAL = "TRIAL";
  private static final String ERROR_FLOOD = "FLOOD";

  private final TGMessage context;
  private final TdApi.Message message;
  private final Callback callback;
  private final TranscribeButton button;
  private final ReplaceAnimator<TextWrapper> text;

  private @Nullable TdApi.SpeechRecognitionResult result;
  private int duration;
  private boolean isExpanded, isAwaitingResult, isRated;
  private @Nullable TextWrapper textWrapper;
  private @Nullable String displayedText;
  private int maxWidth;

  private final FactorAnimator skeleton = new FactorAnimator(0, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 200L);
  private int skeletonLines;
  private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Matrix shimmerMatrix = new Matrix();
  private int shimmerColor, shimmerWidth;
  private long dripStartTime;

  public SpeechRecognition (@NonNull TGMessage context, @NonNull TdApi.Message message, @NonNull Callback callback) {
    this.context = context;
    this.message = message;
    this.callback = callback;
    this.button = new TranscribeButton(callback::invalidateTranscribeButton);
    this.text = new ReplaceAnimator<>(animator -> callback.onTranscriptionLayoutChanged(), AnimatorUtils.DECELERATE_INTERPOLATOR, 200L);
  }

  public boolean isAvailable () {
    return context.getChatId() != 0 &&
      context.isRealMessage() &&
      !context.isSending() &&
      !context.isFailed() &&
      !context.isScheduled() &&
      !ChatId.isSecret(message.chatId) &&
      !TD.isSelfDestructTypeImmediately(message);
  }

  public void setResult (@Nullable TdApi.SpeechRecognitionResult result, int duration, boolean animated) {
    this.duration = duration;
    this.result = result;
    if (result != null) {
      switch (result.getConstructor()) {
        case TdApi.SpeechRecognitionResultText.CONSTRUCTOR: {
          isAwaitingResult = false;
          break;
        }
        case TdApi.SpeechRecognitionResultError.CONSTRUCTOR: {
          if (isAwaitingResult) {
            isAwaitingResult = false;
            showError(((TdApi.SpeechRecognitionResultError) result).error);
          }
          isExpanded = false;
          break;
        }
        case TdApi.SpeechRecognitionResultPending.CONSTRUCTOR:
          break;
      }
    }
    update(animated);
  }

  private boolean isLoading () {
    return isAwaitingResult || (result != null && result.getConstructor() == TdApi.SpeechRecognitionResultPending.CONSTRUCTOR);
  }

  private boolean hasResult () {
    return result != null && result.getConstructor() != TdApi.SpeechRecognitionResultError.CONSTRUCTOR;
  }

  public @Nullable String getRecognizedText () {
    if (isExpanded && result != null && result.getConstructor() == TdApi.SpeechRecognitionResultText.CONSTRUCTOR) {
      String text = ((TdApi.SpeechRecognitionResultText) result).text;
      return StringUtils.isEmpty(text) ? null : text;
    }
    return null;
  }

  public boolean canBeRated () {
    return !isRated && getRecognizedText() != null;
  }

  private void update (boolean animated) {
    button.setState(isExpanded && hasResult() && !isLoading(), isLoading(), animated);
    String newText = null;
    boolean isEmpty = false;
    if (isExpanded && result != null) {
      switch (result.getConstructor()) {
        case TdApi.SpeechRecognitionResultText.CONSTRUCTOR: {
          newText = ((TdApi.SpeechRecognitionResultText) result).text;
          if (StringUtils.isEmpty(newText)) {
            newText = Lang.getString(R.string.TranscriptionEmpty);
            isEmpty = true;
          }
          break;
        }
        case TdApi.SpeechRecognitionResultPending.CONSTRUCTOR: {
          String partialText = ((TdApi.SpeechRecognitionResultPending) result).partialText;
          if (!StringUtils.isEmpty(partialText)) {
            newText = partialText;
          }
          break;
        }
      }
    }
    final boolean textChanged = !StringUtils.equalsOrBothEmpty(displayedText, newText);
    if (textChanged) {
      displayedText = newText;
      if (newText != null) {
        textWrapper = new TextWrapper(newText, TGMessage.getTextStyleProvider(), isEmpty ? context.getDecentColorSet() : context.getTextColorSet());
        textWrapper.setViewProvider(context.currentViews);
        if (maxWidth > 0) {
          textWrapper.prepare(maxWidth);
        }
      } else {
        textWrapper = null;
      }
      text.replace(textWrapper, animated && maxWidth > 0);
    }
    final boolean skeletonChanged = updateSkeleton(animated && maxWidth > 0);
    if (textChanged || skeletonChanged) {
      callback.onTranscriptionLayoutChanged();
    } else {
      callback.invalidateTranscribeButton();
    }
  }

  private boolean updateSkeleton (boolean animated) {
    int lines = 0;
    if (isExpanded && isLoading()) {
      int textLines = textWrapper != null && maxWidth > 0 ? textWrapper.getLineCount() : 0;
      lines = Math.max(1, MAX_SKELETON_LINES - textLines);
    }
    if (skeletonLines == lines) {
      return false;
    }
    skeletonLines = lines;
    if (animated) {
      skeleton.animateTo(lines);
    } else {
      skeleton.forceFactor(lines);
    }
    return true;
  }

  public void buildLayout (int maxWidth) {
    this.maxWidth = maxWidth;
    for (ListAnimator.Entry<TextWrapper> entry : text) {
      entry.item.prepare(maxWidth);
    }
    text.measure(false);
    updateSkeleton(false);
  }

  public int getTextWidth () {
    return textWrapper != null ? textWrapper.getWidth() : 0;
  }

  public int getTextHeight () {
    if (textWrapper == null && skeletonLines == 0) {
      return 0;
    }
    return Screen.dp(TEXT_MARGIN) + (textWrapper != null ? textWrapper.getHeight() : 0) + skeletonLines * Screen.dp(SKELETON_LINE_HEIGHT);
  }

  private float getAnimatedContentHeight () {
    float height = 0;
    for (ListAnimator.Entry<TextWrapper> entry : text) {
      height += entry.item.getHeight() * entry.getVisibility();
    }
    return height;
  }

  public float getAnimatedTextHeight () {
    float visibility = 0f;
    for (ListAnimator.Entry<TextWrapper> entry : text) {
      visibility += entry.getVisibility();
    }
    final float skeletonFactor = skeleton.getFactor();
    visibility = MathUtils.clamp(Math.max(visibility, skeletonFactor));
    return Screen.dp(TEXT_MARGIN) * visibility + getAnimatedContentHeight() + skeletonFactor * Screen.dp(SKELETON_LINE_HEIGHT);
  }

  public int getLastLineWidth () {
    if (skeletonLines > 0) {
      return TGMessage.BOTTOM_LINE_EXPAND_HEIGHT;
    }
    if (textWrapper == null) {
      return 0;
    }
    if (textWrapper.getLastLineIsRtl() != Lang.rtl()) {
      return TGMessage.BOTTOM_LINE_EXPAND_HEIGHT;
    }
    return textWrapper.getLastLineWidth();
  }

  public boolean hasContent () {
    return textWrapper != null || skeletonLines > 0;
  }

  public void drawText (Canvas c, int startX, int endX, int startY, int skeletonColor, float alpha) {
    for (ListAnimator.Entry<TextWrapper> entry : text) {
      entry.item.draw(c, startX, endX, 0, startY + Screen.dp(TEXT_MARGIN), null, alpha * entry.getVisibility());
    }
    final float skeletonFactor = skeleton.getFactor();
    if (skeletonFactor <= 0f) {
      return;
    }
    float skeletonAlpha = alpha;
    if (dripStartTime != 0) {
      skeletonAlpha *= MathUtils.clamp((SystemClock.uptimeMillis() - dripStartTime - DRIP_SKELETON_DELAY_MS) / (float) DRIP_SKELETON_FADE_MS);
    }
    if (skeletonAlpha > 0f) {
      drawSkeleton(c, startX, endX, startY + Screen.dp(TEXT_MARGIN) + Math.round(getAnimatedContentHeight()), skeletonFactor, skeletonColor, skeletonAlpha);
    }
    callback.invalidateTranscribeButton();
  }

  private void drawSkeleton (Canvas c, int startX, int endX, int startY, float lineCount, int color, float alpha) {
    final int width = endX - startX;
    if (width <= 0) {
      return;
    }
    if (shimmerPaint.getShader() == null || shimmerColor != color || shimmerWidth != width) {
      shimmerColor = color;
      shimmerWidth = width;
      final int base = ColorUtils.alphaColor(.13f, color), highlight = ColorUtils.alphaColor(.34f, color);
      shimmerPaint.setShader(new LinearGradient(0, 0, width, 0, new int[] {base, highlight, base}, null, Shader.TileMode.CLAMP));
    }
    final float progress = (SystemClock.uptimeMillis() % SHIMMER_DURATION_MS) / (float) SHIMMER_DURATION_MS;
    shimmerMatrix.setTranslate(startX - width + progress * width * 2, 0);
    shimmerPaint.getShader().setLocalMatrix(shimmerMatrix);

    final float barHeight = Screen.dp(SKELETON_BAR_HEIGHT), radius = barHeight / 2f;
    final float lineHeight = Screen.dp(SKELETON_LINE_HEIGHT);
    final RectF rect = Paints.getRectF();
    for (int i = 0; i < Math.min(MAX_SKELETON_LINES, (int) Math.ceil(lineCount)); i++) {
      final float visibility = MathUtils.clamp(lineCount - i);
      final float top = startY + i * lineHeight + (lineHeight - barHeight) / 2f;
      rect.set(startX, top, startX + width * SKELETON_LINE_WIDTHS[i] * (.6f + .4f * visibility), top + barHeight);
      shimmerPaint.setAlpha((int) (255 * alpha * visibility));
      c.drawRoundRect(rect, radius, radius, shimmerPaint);
    }
  }

  private static float pseudoRandom (int index, int seed) {
    return ((index * 7919 + seed * 104729) % 97) / 96f;
  }

  public void drawDrip (Canvas c, Waveform waveform, int waveformLeft, int centerY, int targetY, int color, float alpha) {
    if (dripStartTime == 0) {
      return;
    }
    final long elapsed = SystemClock.uptimeMillis() - dripStartTime;
    final int chunkWidth = Waveform.getChunkWidth(), chunkStep = Waveform.getChunkStep();
    final float radius = Waveform.getChunkRadius();
    final RectF rect = Paints.getRectF();
    boolean isRunning = false;
    for (int i = 0; i < waveform.getChunkCount(); i += 2) {
      final float duration = DRIP_DURATION_MS + DRIP_DURATION_VARIANCE_MS * pseudoRandom(i, 1);
      final float t = (elapsed - i * DRIP_CHUNK_DELAY_MS) / duration;
      if (t >= 1f) {
        continue;
      }
      isRunning = true;
      if (t <= 0f) {
        continue;
      }
      final float fall = targetY - centerY + Screen.dp(DRIP_SPREAD) * pseudoRandom(i, 2);
      final float e = t * t;
      final float dy, scaleX, scaleY, dropAlpha;
      if (e < .8f) {
        final float f = e / .8f;
        dy = fall * f;
        scaleX = 1f;
        scaleY = 1f - .75f * f;
        dropAlpha = 1f - .1f * f;
      } else {
        final float f = (e - .8f) / .2f;
        dy = fall + Screen.dp(4f) * f;
        scaleX = 1f + 3f * f;
        scaleY = .25f - .1f * f;
        dropAlpha = .9f * (1f - f);
      }
      final float cx = waveformLeft + i * chunkStep + chunkWidth / 2f;
      final float halfWidth = chunkWidth / 2f * scaleX, halfHeight = waveform.getChunkHalfHeight(i) * scaleY;
      final float cy = centerY + dy;
      rect.set(cx - halfWidth, cy - halfHeight, cx + halfWidth, cy + halfHeight);
      c.drawRoundRect(rect, radius, radius, Paints.fillingPaint(ColorUtils.alphaColor(alpha * dropAlpha, color)));
    }
    if (isRunning || elapsed < DRIP_SKELETON_DELAY_MS + DRIP_SKELETON_FADE_MS) {
      callback.invalidateTranscribeButton();
    } else {
      dripStartTime = 0;
    }
  }

  public <T extends View & DrawableProvider> void drawButton (T view, Canvas c, float left, float top, int backgroundColor, int iconColor, float alpha) {
    button.draw(view, c, left, top, backgroundColor, iconColor, alpha);
  }

  public boolean onTouchEvent (View view, MotionEvent e) {
    return isAvailable() && button.onTouchEvent(view, e, () -> {
      context.performClickSoundFeedback();
      onButtonClick();
    });
  }

  public void clearTouch () {
    button.clearTouch();
  }

  private void onButtonClick () {
    if (hasResult()) {
      isExpanded = !isExpanded;
      update(true);
      return;
    }
    if (isAwaitingResult) {
      return;
    }
    final Tdlib tdlib = context.tdlib();
    final TdApi.UpdateSpeechRecognitionTrial trial = tdlib.speechRecognitionTrial();
    if (trial != null && trial.weeklyCount <= 0 && showPremiumAlert()) {
      return;
    }
    final CharSequence restriction = getRestrictionText();
    if (restriction != null) {
      showTooltip(restriction, R.drawable.baseline_warning_24);
      return;
    }
    isExpanded = true;
    isAwaitingResult = true;
    dripStartTime = context.needAnimateChanges() && !Settings.instance().needReduceMotion() ? SystemClock.uptimeMillis() : 0;
    update(true);
    tdlib.send(new TdApi.RecognizeSpeech(message.chatId, message.id), (ok, error) -> context.runOnUiThreadOptional(() -> {
      if (error != null) {
        if (isAwaitingResult) {
          isAwaitingResult = false;
          isExpanded = false;
          update(true);
          showError(error);
        }
      } else if (!tdlib.hasPremium()) {
        TdApi.UpdateSpeechRecognitionTrial trialAfter = tdlib.speechRecognitionTrial();
        if (trialAfter != null && trialAfter.weeklyCount > 0 && (trial == null || trial.leftCount != trialAfter.leftCount)) {
          showTooltip(Lang.getMarkdownPlural(context.controller(), R.string.TranscriptionTrialLeft, trialAfter.leftCount), R.drawable.baseline_info_24);
        }
      }
    }));
  }

  private @Nullable CharSequence getRestrictionText () {
    final Tdlib tdlib = context.tdlib();
    if (tdlib.hasPremium()) {
      return null;
    }
    final TdApi.UpdateSpeechRecognitionTrial trial = tdlib.speechRecognitionTrial();
    if (trial == null) {
      return null;
    }
    if (trial.weeklyCount <= 0) {
      return null;
    }
    if (trial.leftCount <= 0 && trial.nextResetDate != 0) {
      return Lang.getMarkdownString(context.controller(), R.string.TranscriptionTrialEnd, Lang.dateYearShortTime(trial.nextResetDate, TimeUnit.SECONDS));
    }
    if (trial.maxMediaDuration > 0 && duration > trial.maxMediaDuration) {
      return Lang.getMarkdownString(context.controller(), R.string.TranscriptionTrialTooLong, Lang.getDuration(trial.maxMediaDuration));
    }
    return null;
  }

  private void showError (TdApi.Error error) {
    final String code = error.message != null ? error.message.toUpperCase(Locale.ROOT) : "";
    final boolean isPremiumRequired = code.contains(ERROR_PREMIUM) || code.contains(ERROR_TRIAL);
    final boolean isRestricted = isPremiumRequired || code.startsWith(ERROR_FLOOD);
    final CharSequence text = isRestricted ? getRestrictionText() : null;
    if (text != null) {
      showTooltip(text, R.drawable.baseline_warning_24);
    } else if (!isPremiumRequired || !showPremiumAlert()) {
      UI.showError(error);
    }
  }

  private boolean showPremiumAlert () {
    final View view = context.findCurrentView();
    return view != null && context.tdlib().ui().showPremiumAlert(context.controller(), view, TdlibUi.PremiumFeature.SPEECH_RECOGNITION);
  }

  private void showTooltip (CharSequence text, int iconRes) {
    View view = context.findCurrentView();
    if (view == null) {
      return;
    }
    RectF bounds = new RectF();
    button.getBounds(bounds);
    context.context().tooltipManager()
      .builder(view, context.currentViews)
      .icon(iconRes)
      .controller(context.controller())
      .locate((targetView, outRect) -> {
        button.getBounds(bounds);
        bounds.round(outRect);
      })
      .show(context.tdlib(), text)
      .hideDelayed(TOOLTIP_DURATION_MS, TimeUnit.MILLISECONDS);
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    callback.invalidateTranscribeButton();
  }

  public void rate (boolean isGood) {
    if (isRated) {
      return;
    }
    isRated = true;
    context.tdlib().send(new TdApi.RateSpeechRecognition(message.chatId, message.id, isGood), (ok, error) -> {
      if (error != null) {
        context.runOnUiThreadOptional(() -> isRated = false);
      }
    });
  }
}
