package org.thunderdog.challegram.component.dialogs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.support.RippleSupport;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Strings;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSets;
import org.thunderdog.challegram.widget.BaseView;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;

public class ClosedTopicsRowView extends BaseView {
  private static final float HEIGHT = 52f;
  private static final float SIDE_PADDING = 16f;
  private static final float ICON_TEXT_GAP = 20f;
  private static final float LABEL_COUNT_GAP = 12f;

  private final BoolAnimator expanded = new BoolAnimator(0, (id, factor, fraction, callee) -> invalidate(), AnimatorUtils.DECELERATE_INTERPOLATOR, 180L);
  private @Nullable Text label, count;
  private int builtWidth, builtCount = -1;

  public ClosedTopicsRowView (Context context) {
    super(context, null);
    RippleSupport.setTransparentSelector(this);
    setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(HEIGHT)));
  }

  public boolean isExpanded () {
    return expanded.getValue();
  }

  public void setExpanded (boolean isExpanded, boolean animated) {
    expanded.setValue(isExpanded, animated);
  }

  public void setCount (int count) {
    if (builtCount != count) {
      builtCount = count;
      buildLayout();
      invalidate();
    }
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Screen.dp(HEIGHT));
    if (builtWidth != getMeasuredWidth()) {
      buildLayout();
    }
  }

  private void buildLayout () {
    builtWidth = getMeasuredWidth();
    if (builtWidth <= 0 || builtCount < 0) {
      label = count = null;
      return;
    }
    final int available = builtWidth - Screen.dp(SIDE_PADDING) * 2;
    label = new Text.Builder(Lang.getString(R.string.ClosedTopics), available, Paints.robotoStyleProvider(16), TextColorSets.Regular.LIGHT)
      .singleLine()
      .allBold()
      .noClickable()
      .build();
    count = new Text.Builder(Strings.buildCounter(builtCount), available, Paints.robotoStyleProvider(16), TextColorSets.Regular.LIGHT)
      .singleLine()
      .noClickable()
      .build();
  }

  @Override
  protected void onDraw (Canvas c) {
    if (label == null || count == null) {
      return;
    }
    final boolean rtl = Lang.rtl();
    final int width = getMeasuredWidth();
    final int height = getMeasuredHeight();
    final int side = Screen.dp(SIDE_PADDING);

    c.drawRect(0, 0, width, Math.max(1, Screen.dp(.5f)), Paints.fillingPaint(Theme.separatorColor()));

    Drawable lock = Drawables.get(R.drawable.baseline_lock_24);
    Drawables.drawRtl(c, lock, side, (height - lock.getMinimumHeight()) / 2f, Paints.getIconLightPorterDuffPaint(), width, rtl);

    float lead = side + lock.getMinimumWidth() + Screen.dp(ICON_TEXT_GAP);
    final int textTop = (height - label.getHeight()) / 2;
    label.draw(c, (int) (rtl ? width - lead - label.getWidth() : lead), textTop);
    lead += label.getWidth() + Screen.dp(LABEL_COUNT_GAP);
    count.draw(c, (int) (rtl ? width - lead - count.getWidth() : lead), textTop);

    Drawable chevron = Drawables.get(R.drawable.baseline_keyboard_arrow_down_24);
    final float chevronCenterX = rtl ? side + chevron.getMinimumWidth() / 2f : width - side - chevron.getMinimumWidth() / 2f;
    final int saveCount = c.save();
    c.rotate(180f * expanded.getFloatValue(), chevronCenterX, height / 2f);
    Drawables.drawCentered(c, chevron, chevronCenterX, height / 2f, Paints.getIconLightPorterDuffPaint());
    c.restoreToCount(saveCount);
  }
}
