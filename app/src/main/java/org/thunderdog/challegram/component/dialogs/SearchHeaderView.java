package org.thunderdog.challegram.component.dialogs;

import android.content.Context;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSets;
import org.thunderdog.challegram.widget.BaseView;

import android.graphics.Canvas;

public class SearchHeaderView extends BaseView {
  private static final float HEIGHT = 40f;
  private static final float SIDE_PADDING = 16f;
  private static final float TEXT_SIZE = 15f;

  private @Nullable String title;
  private int count = -1;
  private @Nullable Text titleText, countText;

  public SearchHeaderView (Context context) {
    super(context, null);
    setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(HEIGHT)));
  }

  public void setHeader (String title, int count) {
    this.title = title;
    this.count = count;
    buildLayout();
    invalidate();
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(Screen.dp(HEIGHT), MeasureSpec.EXACTLY));
    buildLayout();
  }

  private void buildLayout () {
    final int width = getMeasuredWidth();
    if (width <= 0 || title == null) {
      titleText = countText = null;
      return;
    }
    final int available = width - Screen.dp(SIDE_PADDING) * 2;
    final boolean accent = count >= 0;
    countText = accent ?
      new Text.Builder(String.valueOf(count), available, Paints.robotoStyleProvider(TEXT_SIZE), TextColorSets.Regular.LINK)
        .singleLine()
        .noClickable()
        .build() : null;
    final int titleAvail = available - (countText != null ? countText.getWidth() + Screen.dp(SIDE_PADDING) : 0);
    titleText = titleAvail > 0 ?
      new Text.Builder(title, titleAvail, Paints.robotoStyleProvider(TEXT_SIZE), accent ? TextColorSets.Regular.LINK : TextColorSets.Regular.NEUTRAL)
        .singleLine()
        .allBold()
        .noClickable()
        .build() : null;
  }

  @Override
  protected void onDraw (Canvas c) {
    if (titleText == null) {
      return;
    }
    final boolean rtl = Lang.rtl();
    final int width = getMeasuredWidth();
    final int side = Screen.dp(SIDE_PADDING);
    final int top = (getMeasuredHeight() - titleText.getHeight()) / 2;
    titleText.draw(c, rtl ? width - side - titleText.getWidth() : side, top);
    if (countText != null) {
      countText.draw(c, rtl ? side : width - side - countText.getWidth(), (getMeasuredHeight() - countText.getHeight()) / 2);
    }
  }
}
