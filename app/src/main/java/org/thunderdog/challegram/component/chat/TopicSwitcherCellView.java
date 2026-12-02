package org.thunderdog.challegram.component.chat;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.Gravity;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.component.dialogs.ChatView;
import org.thunderdog.challegram.component.dialogs.TopicView;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.loader.ComplexReceiver;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.util.text.Counter;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSets;
import org.thunderdog.challegram.util.text.TextMedia;

import me.vkryl.core.ColorUtils;
import me.vkryl.core.StringUtils;

public class TopicSwitcherCellView extends TopicView {
  private static final float CLOSED_ALPHA = .55f;
  private static final float SELECTED_FILL_ALPHA = .12f;
  private static final int NAME_MAX_LINES = 2;

  private final ComplexReceiver tileReceiver;
  private final RectF selectionRect = new RectF();
  private @Nullable Text nameText;
  private String nameTextSource;
  private int nameTextWidth;
  private boolean isCurrent;

  public TopicSwitcherCellView (Context context, Tdlib tdlib) {
    super(context, tdlib);
    tileReceiver = new ComplexReceiver(this);
  }

  public void setCurrent (boolean isCurrent) {
    if (this.isCurrent != isCurrent) {
      this.isCurrent = isCurrent;
      invalidate();
    }
  }

  @Override
  public void attach () {
    tileReceiver.attach();
  }

  @Override
  public void detach () {
    tileReceiver.detach();
  }

  @Override
  public void invalidateIcon (Text text, @Nullable TextMedia specificMedia) {
    if (!text.invalidateMediaContent(tileReceiver, specificMedia)) {
      text.requestMedia(tileReceiver);
    }
    invalidate();
  }

  @Override
  public void requestIcon () {
    TGTopic topic = getTopic();
    Text iconText = topic != null ? topic.iconText() : null;
    if (iconText != null) {
      iconText.requestMedia(tileReceiver);
    } else {
      tileReceiver.clear();
    }
  }

  private static int iconSize () {
    return Screen.dp(46f);
  }

  private static int iconTop () {
    return Screen.dp(10f);
  }

  private static int nameTop () {
    return iconTop() + iconSize() + Screen.dp(6f);
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    int width = MeasureSpec.getSize(widthMeasureSpec);
    int height = nameTop() + Screen.dp(15f) * NAME_MAX_LINES + Screen.dp(8f);
    setMeasuredDimension(width, height);
    layoutName(width);
  }

  private void layoutName (int width) {
    TGTopic topic = getTopic();
    String name = topic != null ? topic.name() : null;
    int textWidth = Math.max(0, width - Screen.dp(8f));
    if (StringUtils.isEmpty(name) || textWidth == 0) {
      nameText = null;
      nameTextSource = null;
      return;
    }
    if (nameText != null && name.equals(nameTextSource) && nameTextWidth == textWidth) {
      return;
    }
    nameTextSource = name;
    nameTextWidth = textWidth;
    nameText = new Text.Builder(name, textWidth, Paints.robotoStyleProvider(12), TextColorSets.Regular.NORMAL)
      .maxLineCount(NAME_MAX_LINES)
      .textFlags(Text.FLAG_ALIGN_CENTER)
      .noClickable()
      .build();
  }

  @Override
  public void setTopic (@Nullable TGTopic topic) {
    super.setTopic(topic);
    layoutName(getMeasuredWidth());
  }

  @Override
  protected void onDraw (Canvas c) {
    TGTopic topic = getTopic();
    if (topic == null) {
      return;
    }
    final int width = getMeasuredWidth();
    final float alpha = topic.isClosed() ? CLOSED_ALPHA : 1f;
    final int size = iconSize();

    if (isCurrent) {
      int accent = Theme.getColor(ColorId.iconActive);
      float inset = Screen.dp(1f);
      selectionRect.set(inset, inset, width - inset, getMeasuredHeight() - inset);
      float radius = Screen.dp(14f);
      c.drawRoundRect(selectionRect, radius, radius, Paints.fillingPaint(ColorUtils.alphaColor(SELECTED_FILL_ALPHA, accent)));
      c.drawRoundRect(selectionRect, radius, radius, Paints.getProgressPaint(accent, Screen.dp(2f)));
    }

    float cx = width / 2f;
    float cy = iconTop() + size / 2f;
    Text iconText = topic.iconText();
    if (iconText != null) {
      iconText.draw(c, (int) cx - iconText.getWidth() / 2, (int) cy - iconText.getHeight() / 2, null, alpha, tileReceiver);
    }

    if (nameText != null) {
      nameText.draw(c, Screen.dp(4f), nameTop(), null, alpha);
    }

    Counter counter = topic.counter();
    float radius = ChatView.getCounterRadius();
    float counterRight = cx + size / 2f + radius;
    counter.draw(c, counterRight - radius, iconTop() + radius, Gravity.RIGHT, alpha);
  }
}
