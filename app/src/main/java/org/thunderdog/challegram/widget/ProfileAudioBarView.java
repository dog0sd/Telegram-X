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
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.SparseArray;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.OverScroller;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.navigation.HeaderFilling;
import org.thunderdog.challegram.navigation.PlaybackSpeedLayout;
import org.thunderdog.challegram.player.TGPlayerController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibManager;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.DrawAlgorithms;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.unsorted.Size;
import org.thunderdog.challegram.util.CounterPlaybackSpeedDrawableSet;
import org.thunderdog.challegram.util.PathMorph;
import org.thunderdog.challegram.util.text.Counter;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSets;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.MathUtils;
import me.vkryl.core.StringUtils;
import tgx.td.Td;

import java.util.Collections;
import java.util.List;

public class ProfileAudioBarView extends View implements TGPlayerController.TrackChangeListener, TGPlayerController.TrackListener, FactorAnimator.Target {
  public interface Delegate {
    void onProfileAudioClick (int index);
    void onProfileAudioLoadMore ();
  }

  private static final int LOAD_MORE_THRESHOLD = 5;
  private static final long INDICATOR_HIDE_DELAY = 2000L;
  private static final int BUTTON_SIZE = 24;
  private static final int BUTTON_OFFSET = 12;
  private static final int BUTTON_GAP = 8;
  private static final float ICON_SIZE = 24f;
  private static final float ICON_CENTER_X = 28f;
  private static final float MARK_SIZE = 9f;
  private static final float MARK_STROKE = 2f;
  private static final float TEXT_LEFT = 67f;
  private static final float TEXT_TOP = 9f;
  private static final float TEXT_RIGHT = 16f;
  private static final int MORPH_SAMPLES = 96;

  private static final class Texts {
    private String title, subtitle;
    private Text trimmedTitle, trimmedSubtitle;
    private int trimmedWidth, trimmedPadding;

    boolean set (@Nullable String title, @Nullable String subtitle) {
      if (StringUtils.equalsOrBothEmpty(this.title, title) && StringUtils.equalsOrBothEmpty(this.subtitle, subtitle)) {
        return false;
      }
      this.title = title;
      this.subtitle = subtitle;
      this.trimmedWidth = 0;
      return true;
    }

    boolean sameAs (Texts other) {
      return StringUtils.equalsOrBothEmpty(title, other.title) && StringUtils.equalsOrBothEmpty(subtitle, other.subtitle);
    }

    void trim (int width, int padding) {
      if (width == 0 || (trimmedWidth == width && trimmedPadding == padding)) {
        return;
      }
      trimmedWidth = width;
      trimmedPadding = padding;
      int availWidth = width - padding;
      trimmedTitle = !StringUtils.isEmpty(title) && availWidth > 0 ? new Text.Builder(title, availWidth, Paints.getTitleStyleProvider(), TextColorSets.Regular.NORMAL).singleLine().allBold().build() : null;
      int subtitleWidth = availWidth - (trimmedTitle != null ? trimmedTitle.getWidth() : 0);
      trimmedSubtitle = !StringUtils.isEmpty(subtitle) && subtitleWidth > Screen.dp(16f) ? new Text.Builder(subtitle, subtitleWidth, Paints.getTitleStyleProvider(), TextColorSets.Regular.LIGHT).singleLine().build() : null;
    }

    void draw (Canvas c, int width, int top, float alpha) {
      final boolean rtl = Lang.rtl();
      final int textLeft = Screen.dp(TEXT_LEFT);
      final int titleWidth = trimmedTitle != null ? trimmedTitle.getWidth() : 0;
      if (trimmedTitle != null) {
        trimmedTitle.draw(c, rtl ? width - textLeft - titleWidth : textLeft, top, null, alpha);
      }
      if (trimmedSubtitle != null) {
        trimmedSubtitle.draw(c, rtl ? width - textLeft - titleWidth - trimmedSubtitle.getWidth() : textLeft + titleWidth, top, null, alpha);
      }
    }
  }

  private final Drawable icon, forwardIcon;
  private final Path playPausePath = new Path();
  private final Path morphPath = new Path();
  private final BoolAnimator isPlaying = new BoolAnimator(0, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 160L);
  private final BoolAnimator isSpeedActive = new BoolAnimator(1, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180L);
  private final BoolAnimator isIndicatorVisible = new BoolAnimator(2, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180L);
  private final Runnable hideIndicator = () -> isIndicatorVisible.setValue(false, true);
  private final Counter speedCounter;
  private final Texts emptyTexts = new Texts(), playingTexts = new Texts();
  private final SparseArray<Texts> audioTexts = new SparseArray<>();
  private final OverScroller scroller;
  private final int touchSlop;
  private @Nullable VelocityTracker velocityTracker;
  private boolean isDragging;
  private float touchDownX, touchDownY, touchDownOffset;
  private float scrollOffset;
  private float playPauseDrawFactor = -1f;
  private @Nullable PathMorph iconMorph;
  private int iconMorphHeight;

  private Tdlib tdlib;
  private long userId;
  private List<TdApi.Audio> audios = Collections.emptyList();
  private int totalCount;
  private @Nullable Delegate delegate;
  private float dockFactor;

  private @Nullable Tdlib playingTdlib;
  private @Nullable TdApi.Message playingTrack;
  private boolean isOwnTrack;
  private float seekFactor;

  public ProfileAudioBarView (Context context) {
    super(context);
    this.icon = Drawables.get(getResources(), R.drawable.baseline_music_note_24);
    this.forwardIcon = Drawables.get(getResources(), R.drawable.baseline_fast_forward_24);
    this.speedCounter = new Counter.Builder()
      .noBackground()
      .allBold(true)
      .drawable(Drawables.get(R.drawable.baseline_playback_speed_x_5), 0, Gravity.LEFT)
      .setCustomTextPartBuilder(new CounterPlaybackSpeedDrawableSet())
      .textSize(13f)
      .colorSet(() -> ColorUtils.fromToArgb(Theme.getColor(ColorId.icon), Theme.getColor(ColorId.iconActive), isSpeedActive.getFloatValue()))
      .callback((counter, sizeChanged) -> invalidate())
      .build();
    this.scroller = new OverScroller(context);
    this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    setOnClickListener(v -> {
      if (delegate != null) {
        delegate.onProfileAudioClick(audios.isEmpty() ? -1 : getDisplayedIndex());
      }
    });
  }

  public static int getDefaultHeight () {
    return Size.getHeaderPlayerSize();
  }

  public void setDockFactor (float dockFactor) {
    dockFactor = MathUtils.clamp(dockFactor);
    if (this.dockFactor != dockFactor) {
      boolean paddingChanged = isOwnTrack && (this.dockFactor > 0f) != (dockFactor > 0f);
      this.dockFactor = dockFactor;
      if (paddingChanged) {
        trimTexts();
      }
      if (playingTrack != null) {
        invalidate();
      }
    }
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(getDefaultHeight(), MeasureSpec.EXACTLY));
    trimTexts();
  }

  public void setProfileAudios (@NonNull Tdlib tdlib, long userId, @NonNull List<TdApi.Audio> audios, int totalCount, @Nullable Delegate delegate) {
    boolean changedUser = this.tdlib != tdlib || this.userId != userId;
    this.tdlib = tdlib;
    this.userId = userId;
    this.delegate = delegate;
    this.totalCount = Math.max(totalCount, audios.size());
    if (changedUser || !isSameAudios(this.audios, audios)) {
      boolean becameScrollable = this.audios.size() <= 1 && audios.size() > 1;
      this.audios = audios;
      if (becameScrollable) {
        showIndicator();
      }
      this.audioTexts.clear();
      if (changedUser) {
        scroller.forceFinished(true);
        scrollOffset = 0f;
      }
      setScrollOffset(Math.min(scrollOffset, getMaxScrollOffset()));
    }
    if (changedUser && isAttachedToWindow()) {
      TdlibManager.instance().player().addTrackChangeListener(this);
    }
    this.isOwnTrack = isOwnTrack(playingTdlib, playingTrack);
    updateTexts();
    scrollToPlayingTrack(false);
  }

  private static boolean isSameAudios (List<TdApi.Audio> a, List<TdApi.Audio> b) {
    if (a.size() != b.size()) {
      return false;
    }
    for (int i = 0; i < a.size(); i++) {
      if (a.get(i).audio.id != b.get(i).audio.id) {
        return false;
      }
    }
    return true;
  }

  private int getItemHeight () {
    return getDefaultHeight();
  }

  private int getMaxScrollOffset () {
    return Math.max(0, audios.size() - 1) * getItemHeight();
  }

  private int getDisplayedIndex () {
    return audios.isEmpty() ? -1 : MathUtils.clamp(Math.round(scrollOffset / getItemHeight()), 0, audios.size() - 1);
  }

  private void setScrollOffset (float scrollOffset) {
    scrollOffset = MathUtils.clamp(scrollOffset, 0f, getMaxScrollOffset());
    if (this.scrollOffset != scrollOffset) {
      this.scrollOffset = scrollOffset;
      invalidate();
    }
    if (delegate != null && audios.size() < totalCount && getDisplayedIndex() + LOAD_MORE_THRESHOLD >= audios.size()) {
      delegate.onProfileAudioLoadMore();
    }
  }

  private void scrollToIndex (int index, boolean animated) {
    int target = index * getItemHeight();
    scroller.forceFinished(true);
    if (animated && isAttachedToWindow()) {
      scroller.startScroll(0, (int) scrollOffset, 0, target - (int) scrollOffset);
      postInvalidateOnAnimation();
    } else {
      setScrollOffset(target);
    }
  }

  private int indexOfAudio (@Nullable TdApi.Message track) {
    int fileId = TD.getFileId(track);
    for (int i = 0; i < audios.size(); i++) {
      if (audios.get(i).audio.id == fileId) {
        return i;
      }
    }
    return -1;
  }

  private void scrollToPlayingTrack (boolean animated) {
    if (!isOwnTrack || isDragging) {
      return;
    }
    int index = indexOfAudio(playingTrack);
    if (index != -1 && index != getDisplayedIndex()) {
      scrollToIndex(index, animated);
    }
  }

  private void settle (float velocityY) {
    int itemHeight = getItemHeight();
    scroller.forceFinished(true);
    scroller.fling(0, (int) scrollOffset, 0, (int) -velocityY, 0, 0, 0, getMaxScrollOffset());
    int target = MathUtils.clamp(Math.round((float) scroller.getFinalY() / itemHeight), 0, Math.max(0, audios.size() - 1)) * itemHeight;
    scroller.forceFinished(true);
    scroller.startScroll(0, (int) scrollOffset, 0, target - (int) scrollOffset);
    postInvalidateOnAnimation();
  }

  @Override
  public void computeScroll () {
    if (scroller.computeScrollOffset()) {
      setScrollOffset(scroller.getCurrY());
      postInvalidateOnAnimation();
    }
  }

  @Override
  public boolean onTouchEvent (MotionEvent e) {
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN: {
        touchDownX = e.getX();
        touchDownY = e.getY();
        touchDownOffset = scrollOffset;
        isDragging = false;
        scroller.forceFinished(true);
        if (velocityTracker == null) {
          velocityTracker = VelocityTracker.obtain();
        } else {
          velocityTracker.clear();
        }
        velocityTracker.addMovement(e);
        if (audios.size() > 1) {
          setParentInterceptAllowed(false);
          showIndicator();
        }
        super.onTouchEvent(e);
        return true;
      }
      case MotionEvent.ACTION_MOVE: {
        if (velocityTracker != null) {
          velocityTracker.addMovement(e);
        }
        if (!isDragging && audios.size() > 1) {
          float dx = e.getX() - touchDownX;
          float dy = e.getY() - touchDownY;
          if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx)) {
            isDragging = true;
            touchDownY = e.getY();
            touchDownOffset = scrollOffset;
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);
            cancel.recycle();
          }
        }
        if (isDragging) {
          setScrollOffset(touchDownOffset + touchDownY - e.getY());
          showIndicator();
          return true;
        }
        return super.onTouchEvent(e);
      }
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL: {
        if (audios.size() > 1) {
          setParentInterceptAllowed(true);
        }
        if (isDragging) {
          isDragging = false;
          float velocityY = 0f;
          if (velocityTracker != null && e.getActionMasked() == MotionEvent.ACTION_UP) {
            velocityTracker.computeCurrentVelocity(1000);
            velocityY = velocityTracker.getYVelocity();
          }
          settle(velocityY);
          recycleVelocityTracker();
          return true;
        }
        recycleVelocityTracker();
        return super.onTouchEvent(e);
      }
    }
    return super.onTouchEvent(e);
  }

  private void showIndicator () {
    removeCallbacks(hideIndicator);
    isIndicatorVisible.setValue(true, isAttachedToWindow());
    postDelayed(hideIndicator, INDICATOR_HIDE_DELAY);
  }

  private void setParentInterceptAllowed (boolean allowed) {
    ViewParent parent = getParent();
    if (parent != null) {
      parent.requestDisallowInterceptTouchEvent(!allowed);
    }
  }

  private void recycleVelocityTracker () {
    if (velocityTracker != null) {
      velocityTracker.recycle();
      velocityTracker = null;
    }
  }

  @Override
  protected void onAttachedToWindow () {
    super.onAttachedToWindow();
    updateSpeed(TdlibManager.instance().player().getSpeed(), false);
    if (tdlib != null) {
      TdlibManager.instance().player().addTrackChangeListener(this);
    }
    if (audios.size() > 1) {
      showIndicator();
    }
  }

  @Override
  protected void onDetachedFromWindow () {
    super.onDetachedFromWindow();
    TdlibManager.instance().player().removeTrackChangeListener(this);
    setPlayingTrack(null, null, false, 0f);
    scroller.forceFinished(true);
    isDragging = false;
    recycleVelocityTracker();
    removeCallbacks(hideIndicator);
    isIndicatorVisible.setValue(false, false);
  }

  private boolean isOwnTrack (@Nullable Tdlib tdlib, @Nullable TdApi.Message track) {
    if (tdlib == null || tdlib != this.tdlib || !TGPlayerController.isProfileAudioTrack(track) || ((TdApi.MessageSenderUser) track.senderId).userId != userId) {
      return false;
    }
    TGPlayerController.ProfileAudioSource source = TdlibManager.instance().player().getProfileAudioSource(tdlib);
    return source != null && source.userId == userId;
  }

  @Override
  public void onTrackChanged (Tdlib tdlib, @Nullable TdApi.Message newTrack, int fileId, int state, float progress, boolean byUser) {
    UI.execute(() -> {
      boolean isActive = newTrack != null && state != TGPlayerController.STATE_NONE;
      setPlayingTrack(isActive ? tdlib : null, isActive ? newTrack : null, state == TGPlayerController.STATE_PLAYING, progress);
    });
  }

  @Override
  public void onPlaybackSpeedChanged (int newSpeed) {
    UI.execute(() -> updateSpeed(newSpeed, isAttachedToWindow()));
  }

  @Override
  public void onTrackStateChanged (Tdlib tdlib, long chatId, long messageId, int fileId, int state) { }

  @Override
  public void onTrackPlayProgress (Tdlib tdlib, long chatId, long messageId, int fileId, float progress, long position, long totalDuration, boolean isBuffering) {
    UI.execute(() -> {
      if (playingTrack != null && !Td.isVideoNote(playingTrack.content) && TD.getFileId(playingTrack) == fileId) {
        setSeekFactor(progress);
      }
    });
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    invalidate();
  }

  private void updateSpeed (int speed, boolean animated) {
    isSpeedActive.setValue(speed != TGPlayerController.PLAY_SPEED_NORMAL, animated);
    speedCounter.setCount(speed, false, PlaybackSpeedLayout.getSpeedText(speed), animated);
  }

  private void setPlayingTrack (@Nullable Tdlib tdlib, @Nullable TdApi.Message track, boolean isPlaying, float progress) {
    boolean changed = playingTdlib != tdlib || !TGPlayerController.compareTracks(playingTrack, track);
    if (changed) {
      if (playingTrack != null) {
        TdlibManager.instance().player().removeTrackListener(playingTdlib, playingTrack, this);
      }
      playingTdlib = tdlib;
      playingTrack = track;
      if (track != null) {
        TdlibManager.instance().player().addTrackListener(tdlib, track, this);
      }
    }
    isOwnTrack = isOwnTrack(tdlib, track);
    updateTexts();
    scrollToPlayingTrack(true);
    this.isPlaying.setValue(isPlaying, isAttachedToWindow() && !changed);
    setSeekFactor(track != null && !Td.isVideoNote(track.content) ? progress : 0f);
    invalidate();
  }

  private void setSeekFactor (float seekFactor) {
    if (this.seekFactor != seekFactor) {
      this.seekFactor = seekFactor;
      invalidate();
    }
  }

  private void updateTexts () {
    boolean changed;
    if (playingTrack != null) {
      String[] texts = HeaderFilling.buildOngoingTexts(playingTdlib, playingTrack);
      changed = playingTexts.set(texts[0], texts[1]);
    } else {
      changed = playingTexts.set(null, null);
    }
    setContentDescription(audios.isEmpty() ? emptyTexts.title : TD.getPerformerAndTitle(audios.get(Math.max(0, getDisplayedIndex()))));
    if (changed) {
      trimTexts();
      invalidate();
    }
  }

  private Texts getAudioTexts (int index) {
    Texts texts = audioTexts.get(index);
    if (texts == null) {
      texts = new Texts();
      String[] values = HeaderFilling.buildOngoingTexts(tdlib, TGPlayerController.newProfileAudioTrack(userId, audios.get(index)));
      texts.set(values[0], values[1]);
      audioTexts.put(index, texts);
    }
    texts.trim(getMeasuredWidth(), getIdleTextPadding());
    return texts;
  }

  private int getIdleTextPadding () {
    return isOwnTrack && dockFactor > 0f ? HeaderFilling.getOngoingTextPadding() : Screen.dp(TEXT_LEFT + TEXT_RIGHT);
  }

  private void trimTexts () {
    int width = getMeasuredWidth();
    emptyTexts.trim(width, getIdleTextPadding());
    playingTexts.trim(width, HeaderFilling.getOngoingTextPadding());
  }

  private int getRightButtonCenter (int width, int index) {
    return width - Screen.dp(BUTTON_OFFSET + BUTTON_SIZE * (index + 1) + BUTTON_GAP * index) + Screen.dp(BUTTON_SIZE / 2f);
  }

  private static Paint newMarkPaint () {
    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(Screen.dp(MARK_STROKE));
    if (ProgressComponent.USE_ROUNDED_CAP) {
      paint.setStrokeCap(Paint.Cap.ROUND);
    }
    return paint;
  }

  @Nullable
  private PathMorph getIconMorph (int height) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) {
      return null;
    }
    if (iconMorph != null && iconMorphHeight == height) {
      return iconMorph;
    }
    float cx = Screen.dp(ICON_CENTER_X);
    float cy = height / 2f;
    float iconSize = Screen.dp(ICON_SIZE);
    Path note = Drawables.getVectorPath(getResources(), R.drawable.baseline_music_note_24, iconSize);
    if (note == null) {
      return null;
    }
    note.offset(cx - iconSize / 2f, cy - iconSize / 2f);

    int lineRadius = Screen.dp(MARK_SIZE) / 2;
    Path lines = new Path();
    lines.moveTo(cx + lineRadius, cy - lineRadius);
    lines.lineTo(cx - lineRadius, cy + lineRadius);
    lines.moveTo(cx - lineRadius, cy - lineRadius);
    lines.lineTo(cx + lineRadius, cy + lineRadius);
    Path stroke = new Path();
    newMarkPaint().getFillPath(lines, stroke);
    Path mark = new Path();
    if (!mark.op(stroke, new Path(), Path.Op.UNION)) {
      return null;
    }
    try {
      iconMorph = new PathMorph(note, mark, MORPH_SAMPLES, true);
      iconMorphHeight = height;
    } catch (IllegalArgumentException e) {
      Log.e("Cannot build profile audio icon morph", e);
      iconMorph = null;
    }
    return iconMorph;
  }

  @Override
  protected void onDraw (@NonNull Canvas c) {
    final int width = getMeasuredWidth();
    final int height = getMeasuredHeight();
    final boolean rtl = Lang.rtl();
    final int centerY = height / 2;
    final float morphFactor = playingTrack != null ? dockFactor : 0f;
    final int iconColor = Theme.iconColor();

    if (rtl) {
      c.save();
      c.scale(-1f, 1f, width / 2f, centerY);
    }

    float seekAlpha = isOwnTrack ? 1f : morphFactor;
    if (playingTrack != null && seekFactor > 0f && seekAlpha > 0f) {
      c.drawRect(0, height - (Screen.dp(1f) + 1), (int) (width * seekFactor), height, Paints.fillingPaint(ColorUtils.alphaColor(seekAlpha, Theme.getColor(ColorId.headerBarCallActive))));
    }

    final float iconCenterX = Screen.dp(ICON_CENTER_X);
    PathMorph morph = morphFactor > 0f && morphFactor < 1f ? getIconMorph(height) : null;
    if (morph != null) {
      morph.getPath(morphFactor, morphPath);
      c.drawPath(morphPath, Paints.fillingPaint(iconColor));
    } else if (morphFactor >= .5f) {
      DrawAlgorithms.drawMark(c, iconCenterX, centerY, 1f, Screen.dp(MARK_SIZE), Paints.getProgressPaint(ColorUtils.alphaColor(morphFactor, iconColor), Screen.dp(MARK_STROKE)));
    } else {
      Drawables.draw(c, icon, iconCenterX - icon.getMinimumWidth() / 2f, centerY - icon.getMinimumHeight() / 2f, Paints.getPorterDuffPaint(ColorUtils.alphaColor(1f - morphFactor, iconColor)));
    }

    if (morphFactor > 0f) {
      TdApi.File file = TD.getFile(playingTrack);
      float playFactor = isPlaying.getFloatValue();
      DrawAlgorithms.drawPlayPause(c, getRightButtonCenter(width, 0), centerY, Screen.dp(12f), playPausePath, playPauseDrawFactor, playPauseDrawFactor = playFactor, file != null ? TD.getFileProgress(file) : 1f, ColorUtils.alphaColor(morphFactor, iconColor));
      Drawables.draw(c, forwardIcon, getRightButtonCenter(width, 1) - Screen.dp(BUTTON_SIZE / 2f), centerY - forwardIcon.getMinimumHeight() / 2f, Paints.getPorterDuffPaint(ColorUtils.alphaColor(morphFactor, iconColor)));
      speedCounter.draw(c, getRightButtonCenter(width, 2), centerY, Gravity.CENTER, morphFactor);
    }

    final float indicatorAlpha = (1f - morphFactor) * isIndicatorVisible.getFloatValue();
    if (audios.size() > 1 && indicatorAlpha > 0f) {
      final int itemCount = totalCount;
      DrawAlgorithms.drawSegmentedScrollIndicator(c, height, getItemHeight(), itemCount, itemCount - 1 - scrollOffset / getItemHeight(), indicatorAlpha, position -> Theme.chatVerticalLineColor());
    }

    if (rtl) {
      c.restore();
    }

    final int textTop = Screen.dp(TEXT_TOP);
    final int displayedIndex = getDisplayedIndex();
    final Texts restingTexts = displayedIndex != -1 ? getAudioTexts(displayedIndex) : emptyTexts;
    final float pushFactor = playingTrack != null && !restingTexts.sameAs(playingTexts) ? morphFactor : 0f;
    c.save();
    c.clipRect(0, 0, width, height);
    if (pushFactor < 1f) {
      drawIdleTexts(c, width, textTop - (int) (height * pushFactor), 1f - pushFactor);
    }
    if (pushFactor > 0f) {
      playingTexts.draw(c, width, textTop + (int) (height * (1f - pushFactor)), pushFactor);
    }
    c.restore();
  }

  private void drawIdleTexts (Canvas c, int width, int textTop, float alpha) {
    if (audios.isEmpty()) {
      emptyTexts.draw(c, width, textTop, alpha);
      return;
    }
    final int itemHeight = getItemHeight();
    final int firstIndex = (int) (scrollOffset / itemHeight);
    for (int index = firstIndex; index <= firstIndex + 1 && index < audios.size(); index++) {
      getAudioTexts(index).draw(c, width, textTop + (int) (index * itemHeight - scrollOffset), alpha);
    }
  }
}
