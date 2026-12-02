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

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.ColorState;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeChangeListener;
import org.thunderdog.challegram.theme.ThemeManager;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.widget.AvatarView;
import org.thunderdog.challegram.widget.RootFrameLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.drinkless.tdlib.TdApi;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.widget.FrameLayoutFix;

import tgx.td.Td;

public class WebAppDock extends FrameLayoutFix implements RootFrameLayout.InsetsChangeListener, RootFrameLayout.MarginModifier, ThemeChangeListener {
  public interface Entry {
    Tdlib getDockTdlib ();
    long getDockBotUserId ();
    String getDockTitle ();
    void restoreFromDock ();
    void closeFromDock ();
  }

  private static final int MAX_ENTRIES = 5;
  private static final int MAX_STACK_AVATARS = 3;
  private static final long ANIMATION_DURATION = 220L;

  private static final float ROW_HEIGHT = 56f;
  private static final float SIDE_WIDTH = 56f;
  private static final float AVATAR_SIZE = 28f;
  private static final float AVATAR_RING = 2f;
  private static final float AVATAR_STEP = 18f;
  private static final float BADGE_SIZE = 20f;
  private static final float SWIPE_DISTANCE = 40f;
  private static final float SWIPE_VELOCITY = 600f;
  private static final float SWIPE_MAX_OFFSET = 48f;
  private static final float SWIPE_RESISTANCE = .6f;

  private final BaseActivity context;
  private final List<Entry> entries = new ArrayList<>();
  private final Map<Entry, FrameLayoutFix> stackAvatars = new HashMap<>(), rowAvatars = new HashMap<>();

  private final LinearLayout card;
  private final View topSeparator;
  private final LinearLayout list;
  private final View listSeparator;
  private final SwipeHeader header;
  private final ImageView closeView;
  private final FrameLayoutFix avatarStack;
  private final TextView titleView;
  private final View titleBalance;
  private final ImageView actionView;

  private boolean isShown, isExpanded, isKeyboardVisible;
  private int navigationInset, contentInset;

  public WebAppDock (BaseActivity context) {
    super(context);
    this.context = context;
    setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    setClipChildren(false);

    card = new LinearLayout(context);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    addView(card);

    topSeparator = newSeparator(0);
    card.addView(topSeparator);

    list = new LinearLayout(context);
    list.setOrientation(LinearLayout.VERTICAL);
    list.setVisibility(View.GONE);
    card.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    listSeparator = newSeparator(Screen.dp(16f));
    listSeparator.setVisibility(View.GONE);
    card.addView(listSeparator);

    header = new SwipeHeader(context);
    Views.setClickable(header);
    header.setOnClickListener(v -> onHeaderClick());
    card.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(ROW_HEIGHT)));

    closeView = newIconButton(R.drawable.baseline_close_24, Gravity.START);
    closeView.setContentDescription(Lang.getString(R.string.WebAppClose));
    closeView.setOnClickListener(v -> onCloseClick());
    header.addView(closeView);

    LinearLayout center = new LinearLayout(context);
    center.setOrientation(LinearLayout.HORIZONTAL);
    center.setGravity(Gravity.CENTER_VERTICAL);
    FrameLayoutFix.LayoutParams centerParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
    centerParams.leftMargin = centerParams.rightMargin = Screen.dp(SIDE_WIDTH);
    header.addView(center, centerParams);

    avatarStack = new FrameLayoutFix(context);
    center.addView(avatarStack, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    titleView = newTitleView(context);
    LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    titleParams.leftMargin = Screen.dp(8f);
    center.addView(titleView, titleParams);

    titleBalance = new View(context);
    center.addView(titleBalance, new LinearLayout.LayoutParams(0, 1));

    actionView = newIconButton(R.drawable.baseline_keyboard_arrow_up_24, Gravity.END);
    actionView.setOnClickListener(v -> onHeaderClick());
    header.addView(actionView);

    updateColors();
  }

  private View newSeparator (int horizontalMargin) {
    View view = new View(context);
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Screen.dp(.5f)));
    params.leftMargin = params.rightMargin = horizontalMargin;
    view.setLayoutParams(params);
    return view;
  }

  public boolean isEmpty () {
    return entries.isEmpty();
  }

  public @Nullable Entry find (Tdlib tdlib, long botUserId) {
    for (Entry entry : entries) {
      if (entry.getDockTdlib() == tdlib && entry.getDockBotUserId() == botUserId) {
        return entry;
      }
    }
    return null;
  }

  public void add (Entry entry) {
    entries.remove(entry);
    entries.add(entry);
    while (entries.size() > MAX_ENTRIES) {
      entries.remove(0).closeFromDock();
    }
    setExpanded(false);
    rebuild();
    show();
  }

  public void remove (Entry entry) {
    if (!entries.remove(entry)) {
      return;
    }
    if (entries.size() <= 1) {
      setExpanded(false);
    }
    rebuild();
    if (entries.isEmpty()) {
      hide();
    }
  }

  public void applyCameraTranslation (float translationY) {
    setTranslationY(translationY);
  }

  @Override
  public boolean needsTempUpdates () {
    return false;
  }

  @Override
  public void onThemeColorsChanged (boolean areTemp, @Nullable ColorState state) {
    if (!areTemp) {
      updateColors();
    }
  }

  private void updateColors () {
    card.setBackgroundColor(Theme.fillingColor());
    topSeparator.setBackgroundColor(Theme.separatorColor());
    listSeparator.setBackgroundColor(Theme.separatorColor());
    titleView.setTextColor(Theme.textAccentColor());
    closeView.setColorFilter(Theme.iconColor());
    actionView.setColorFilter(Theme.iconColor());
    rebuild();
  }


  private void show () {
    if (isShown) {
      return;
    }
    isShown = true;
    RootFrameLayout root = context.getRootView();
    root.addInsetsChangeListener(this);
    ThemeManager.instance().addThemeListener(this);
    updateNavigationInset(root.getSystemInsetsWithoutIme().bottom);
    context.addToRoot(this, false);
    animate().cancel();
    setAlpha(1f);
    setTranslationY(Screen.dp(120f));
    animate().translationY(0f).setDuration(ANIMATION_DURATION).setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR).start();
  }

  private void hide () {
    if (!isShown) {
      return;
    }
    isShown = false;
    context.getRootView().removeInsetsChangeListener(this);
    ThemeManager.instance().removeThemeListener(this);
    setContentInset(0);
    animate().cancel();
    animate().translationY(getMeasuredHeight()).setDuration(ANIMATION_DURATION).setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR).withEndAction(() -> {
      if (!isShown) {
        context.removeFromRoot(this);
      }
    }).start();
  }

  @Override
  public void onInsetsChanged (RootFrameLayout viewGroup, Rect effectiveInsets, Rect effectiveInsetsWithoutIme, Rect systemInsets, Rect systemInsetsWithoutIme, boolean isUpdate) {
    updateNavigationInset(effectiveInsetsWithoutIme.bottom);
    boolean keyboardVisible = effectiveInsets.bottom > effectiveInsetsWithoutIme.bottom;
    if (isKeyboardVisible != keyboardVisible) {
      isKeyboardVisible = keyboardVisible;
      setVisibility(keyboardVisible ? View.INVISIBLE : View.VISIBLE);
      updateContentInset();
    }
  }

  @Override
  public void onApplyMarginInsets (View child, FrameLayout.LayoutParams params, Rect legacyInsets, Rect insets, Rect insetsWithoutIme) {
    Views.setMargins(params, legacyInsets.left, 0, legacyInsets.right, 0);
  }

  private void updateNavigationInset (int inset) {
    if (navigationInset != inset) {
      navigationInset = inset;
      card.setPadding(0, 0, 0, inset);
    }
  }

  @Override
  protected void onLayout (boolean changed, int left, int top, int right, int bottom) {
    super.onLayout(changed, left, top, right, bottom);
    updateContentInset();
  }

  private void updateContentInset () {
    if (isShown) {
      setContentInset(isKeyboardVisible ? 0 : getMeasuredHeight() - navigationInset);
    }
  }

  private void setContentInset (int inset) {
    if (contentInset != inset) {
      contentInset = inset;
      post(() -> context.setContentBottomInset(contentInset));
    }
  }


  private void setExpanded (boolean expanded) {
    if (isExpanded == expanded) {
      return;
    }
    isExpanded = expanded;
    list.setVisibility(expanded ? View.VISIBLE : View.GONE);
    listSeparator.setVisibility(expanded ? View.VISIBLE : View.GONE);
    updateAction();
  }

  private void updateAction () {
    boolean isStack = entries.size() > 1;
    actionView.setImageResource(isStack && isExpanded ? R.drawable.baseline_keyboard_arrow_down_24 : R.drawable.baseline_keyboard_arrow_up_24);
    actionView.setContentDescription(Lang.getString(isStack ? R.string.WebAppMore : R.string.WebAppExpand));
    closeView.setVisibility(isStack ? View.INVISIBLE : View.VISIBLE);
  }

  private void rebuild () {
    releaseAvatars(stackAvatars);
    releaseAvatars(rowAvatars);
    avatarStack.removeAllViews();
    list.removeAllViews();

    int count = entries.size();
    int avatarCount = Math.min(count, MAX_STACK_AVATARS);
    for (int i = 0; i < avatarCount; i++) {
      Entry entry = entries.get(count - 1 - i);
      View avatar = obtainAvatar(stackAvatars, entry);
      FrameLayoutFix.LayoutParams params = (FrameLayoutFix.LayoutParams) avatar.getLayoutParams();
      params.leftMargin = Screen.dp(AVATAR_STEP) * i;
      avatarStack.addView(avatar, 0);
    }

    LinearLayout.LayoutParams balanceParams = (LinearLayout.LayoutParams) titleBalance.getLayoutParams();
    int balanceWidth = Screen.dp(AVATAR_SIZE + AVATAR_RING * 2 + AVATAR_STEP * Math.max(0, avatarCount - 1) + 8f);
    if (balanceParams.width != balanceWidth) {
      balanceParams.width = balanceWidth;
      titleBalance.setLayoutParams(balanceParams);
    }

    if (count == 1) {
      titleView.setText(entries.get(0).getDockTitle());
      applyBadge(titleView, entries.get(0));
    } else {
      StringBuilder title = new StringBuilder();
      for (int i = count - 1; i >= 0; i--) {
        if (title.length() > 0) {
          title.append(", ");
        }
        title.append(entries.get(i).getDockTitle());
      }
      titleView.setText(title);
      applyBadge(titleView, null);
    }

    for (int i = 0; i < count; i++) {
      list.addView(newRow(entries.get(i)));
    }

    updateAction();
  }

  private void applyBadge (TextView view, @Nullable Entry entry) {
    TdApi.User bot = entry != null ? entry.getDockTdlib().cache().user(entry.getDockBotUserId()) : null;
    if (bot == null || !Td.isVerified(bot)) {
      view.setCompoundDrawablesRelative(null, null, null, null);
      return;
    }
    Drawable badge = Drawables.get(R.drawable.deproko_baseline_verify_24).mutate();
    int size = Screen.dp(BADGE_SIZE);
    badge.setBounds(0, 0, size, size);
    badge.setColorFilter(Theme.getColor(ColorId.textLink), PorterDuff.Mode.SRC_IN);
    view.setCompoundDrawablesRelative(null, null, badge, null);
    view.setContentDescription(Lang.getString(R.string.WebAppVerifiedBot) + ", " + entry.getDockTitle());
  }

  private View newRow (Entry entry) {
    FrameLayoutFix row = new FrameLayoutFix(context);
    row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(ROW_HEIGHT)));
    Views.setClickable(row);
    row.setOnClickListener(v -> restore(entry));

    ImageView close = newIconButton(R.drawable.baseline_close_24, Gravity.START);
    close.setContentDescription(Lang.getString(R.string.WebAppClose));
    close.setOnClickListener(v -> close(entry));
    row.addView(close);

    View avatar = obtainAvatar(rowAvatars, entry);
    ((FrameLayoutFix.LayoutParams) avatar.getLayoutParams()).leftMargin = Screen.dp(SIDE_WIDTH);
    row.addView(avatar);

    TextView title = newTitleView(context);
    title.setTextColor(Theme.textAccentColor());
    title.setText(entry.getDockTitle());
    applyBadge(title, entry);
    FrameLayoutFix.LayoutParams titleParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL);
    titleParams.leftMargin = Screen.dp(SIDE_WIDTH + AVATAR_SIZE + AVATAR_RING * 2 + 8f);
    titleParams.rightMargin = Screen.dp(16f);
    row.addView(title, titleParams);

    return row;
  }

  private View obtainAvatar (Map<Entry, FrameLayoutFix> cache, Entry entry) {
    FrameLayoutFix wrap = cache.get(entry);
    if (wrap == null) {
      int ring = Screen.dp(AVATAR_RING);
      wrap = new FrameLayoutFix(context);
      wrap.setLayoutParams(FrameLayoutFix.newParams(Screen.dp(AVATAR_SIZE) + ring * 2, Screen.dp(AVATAR_SIZE) + ring * 2, Gravity.START | Gravity.CENTER_VERTICAL));
      wrap.setPadding(ring, ring, ring, ring);

      AvatarView avatar = new AvatarView(context);
      avatar.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
      avatar.setUser(entry.getDockTdlib(), entry.getDockBotUserId(), false);
      wrap.addView(avatar);
      cache.put(entry, wrap);
    } else if (wrap.getParent() instanceof ViewGroup) {
      ((ViewGroup) wrap.getParent()).removeView(wrap);
    }
    GradientDrawable ringBackground = new GradientDrawable();
    ringBackground.setShape(GradientDrawable.OVAL);
    ringBackground.setColor(Theme.fillingColor());
    wrap.setBackground(ringBackground);
    return wrap;
  }

  private void releaseAvatars (Map<Entry, FrameLayoutFix> cache) {
    Iterator<Map.Entry<Entry, FrameLayoutFix>> it = cache.entrySet().iterator();
    while (it.hasNext()) {
      Map.Entry<Entry, FrameLayoutFix> item = it.next();
      if (!entries.contains(item.getKey())) {
        ((AvatarView) item.getValue().getChildAt(0)).performDestroy();
        it.remove();
      }
    }
  }

  private static TextView newTitleView (BaseActivity context) {
    TextView view = new TextView(context);
    view.setGravity(Gravity.CENTER_VERTICAL);
    view.setSingleLine(true);
    view.setEllipsize(TextUtils.TruncateAt.END);
    view.setTextSize(19f);
    view.setCompoundDrawablePadding(Screen.dp(4f));
    return view;
  }

  private ImageView newIconButton (int iconRes, int gravity) {
    ImageView view = new ImageView(context);
    view.setScaleType(ImageView.ScaleType.CENTER);
    view.setImageResource(iconRes);
    view.setColorFilter(Theme.iconColor());
    view.setLayoutParams(FrameLayoutFix.newParams(Screen.dp(SIDE_WIDTH), ViewGroup.LayoutParams.MATCH_PARENT, gravity));
    Views.setClickable(view);
    return view;
  }


  private void onHeaderClick () {
    if (entries.size() == 1) {
      restore(entries.get(0));
    } else if (entries.size() > 1) {
      setExpanded(!isExpanded);
    }
  }

  private void onCloseClick () {
    if (entries.size() == 1) {
      close(entries.get(0));
    }
  }

  private void restore (Entry entry) {
    setExpanded(false);
    entry.restoreFromDock();
  }

  private void close (Entry entry) {
    entry.closeFromDock();
  }

  private int swipeDirection () {
    return isExpanded ? 1 : -1;
  }


  private final class SwipeHeader extends FrameLayoutFix {
    private final int touchSlop;
    private final float distance = Screen.dp(SWIPE_DISTANCE), maxOffset = Screen.dp(SWIPE_MAX_OFFSET), minVelocity = Screen.dp(SWIPE_VELOCITY);

    private float downX, downY;
    private boolean isDragging;
    private @Nullable VelocityTracker velocityTracker;

    public SwipeHeader (Context context) {
      super(context);
      touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @Override
    public boolean onInterceptTouchEvent (MotionEvent e) {
      switch (e.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
          downX = e.getX();
          downY = e.getY();
          isDragging = false;
          obtainTracker().addMovement(e);
          break;
        case MotionEvent.ACTION_MOVE: {
          obtainTracker().addMovement(e);
          float dx = e.getX() - downX, dy = e.getY() - downY;
          if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) && dy * swipeDirection() > 0) {
            isDragging = true;
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
          }
          break;
        }
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          releaseTracker();
          break;
      }
      return false;
    }

    @Override
    public boolean onTouchEvent (MotionEvent e) {
      if (!isDragging) {
        return super.onTouchEvent(e);
      }
      obtainTracker().addMovement(e);
      float progress = Math.max(0f, (e.getY() - downY) * swipeDirection());
      switch (e.getActionMasked()) {
        case MotionEvent.ACTION_MOVE:
          card.setTranslationY(swipeDirection() * Math.min(progress * SWIPE_RESISTANCE, maxOffset));
          break;
        case MotionEvent.ACTION_UP: {
          velocityTracker.computeCurrentVelocity(1000);
          float velocity = velocityTracker.getYVelocity() * swipeDirection();
          isDragging = false;
          releaseTracker();
          settle();
          if (progress >= distance || velocity >= minVelocity) {
            onHeaderClick();
          }
          break;
        }
        case MotionEvent.ACTION_CANCEL:
          isDragging = false;
          releaseTracker();
          settle();
          break;
      }
      return true;
    }

    private VelocityTracker obtainTracker () {
      if (velocityTracker == null) {
        velocityTracker = VelocityTracker.obtain();
      }
      return velocityTracker;
    }

    private void releaseTracker () {
      if (velocityTracker != null) {
        velocityTracker.recycle();
        velocityTracker = null;
      }
    }

    private void settle () {
      ValueAnimator animator = ValueAnimator.ofFloat(card.getTranslationY(), 0f);
      animator.setDuration(ANIMATION_DURATION);
      animator.setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR);
      animator.addUpdateListener(a -> card.setTranslationY((float) a.getAnimatedValue()));
      animator.start();
    }
  }
}
