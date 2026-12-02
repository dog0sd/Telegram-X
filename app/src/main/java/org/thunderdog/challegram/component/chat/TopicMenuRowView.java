package org.thunderdog.challegram.component.chat;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.Gravity;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.component.dialogs.ChatView;
import org.thunderdog.challegram.component.dialogs.TopicView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.support.RippleSupport;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.util.text.Counter;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSets;

import me.vkryl.core.StringUtils;

public class TopicMenuRowView extends TopicView {
  private static final float ROW_HEIGHT = 44f;
  private static final float ICON_SIZE = 30f;
  private static final float CONTENT_PADDING = 16f;
  private static final float ICON_TEXT_GAP = 16f;
  private static final float COUNTER_GAP = 8f;
  private static final float TEXT_SIZE = 15f;
  private static final float MIN_WIDTH = 140f;

  private @Nullable Text nameText;
  private String nameTextSource;
  private int nameTextWidth;
  private boolean isCurrent;

  public static int getRowHeight () {
    return Screen.dp(ROW_HEIGHT);
  }

  public TopicMenuRowView (Context context, Tdlib tdlib) {
    super(context, tdlib);
    RippleSupport.setTransparentBlackSelector(this);
  }

  public void setCurrent (boolean isCurrent) {
    if (this.isCurrent != isCurrent) {
      this.isCurrent = isCurrent;
      nameTextSource = null;
      layoutName(getMeasuredWidth());
      invalidate();
    }
  }

  public void setHighlighted (boolean isHighlighted) {
    setPressed(isHighlighted);
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    int width = MeasureSpec.getSize(widthMeasureSpec);
    setMeasuredDimension(width, getRowHeight());
    layoutName(width);
  }

  @Override
  public void setTopic (@Nullable TGTopic topic) {
    super.setTopic(topic);
    layoutName(getMeasuredWidth());
  }

  @Override
  public void onTopicChanged () {
    layoutName(getMeasuredWidth());
    invalidate();
  }

  private int textLeft () {
    return Screen.dp(CONTENT_PADDING + ICON_SIZE + ICON_TEXT_GAP);
  }

  private static int pinWidth () {
    return Drawables.get(R.drawable.deproko_baseline_pin_16).getMinimumWidth() + ChatView.getMutePadding();
  }

  private static int rightReserve (TGTopic topic) {
    return (topic.isPinned() ? pinWidth() : 0) + Math.round(topic.counter().getScaledOrTargetWidth(Screen.dp(COUNTER_GAP), true));
  }

  public static int widthFor (TGTopic topic) {
    int nameWidth = (int) Math.ceil(U.measureText(topic.name(), namePaint()));
    return Math.max(Screen.dp(MIN_WIDTH), Screen.dp(CONTENT_PADDING + ICON_SIZE + ICON_TEXT_GAP + CONTENT_PADDING) + nameWidth + rightReserve(topic));
  }

  private static TextPaint namePaint () {
    TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    paint.setTypeface(Fonts.getRobotoMedium());
    paint.setTextSize(Screen.dp(TEXT_SIZE));
    return paint;
  }

  private void layoutName (int width) {
    TGTopic topic = getTopic();
    String name = topic != null ? topic.name() : null;
    int textWidth = topic != null ? width - textLeft() - Screen.dp(CONTENT_PADDING) - rightReserve(topic) : 0;
    if (StringUtils.isEmpty(name) || textWidth <= 0) {
      nameText = null;
      nameTextSource = null;
      return;
    }
    if (nameText != null && name.equals(nameTextSource) && nameTextWidth == textWidth) {
      return;
    }
    nameTextSource = name;
    nameTextWidth = textWidth;
    nameText = new Text.Builder(name, textWidth, Paints.robotoStyleProvider(TEXT_SIZE), isCurrent ? TextColorSets.Regular.NEUTRAL : TextColorSets.Regular.LIGHT)
      .singleLine()
      .allBold()
      .noClickable()
      .build();
  }

  @Override
  protected void onDraw (Canvas c) {
    TGTopic topic = getTopic();
    if (topic == null) {
      return;
    }
    final boolean rtl = Lang.rtl();
    final int width = getMeasuredWidth();
    final int height = getMeasuredHeight();

    final int padding = Screen.dp(CONTENT_PADDING);
    final int iconSize = Screen.dp(ICON_SIZE);
    final float iconCx = rtl ? width - padding - iconSize / 2f : padding + iconSize / 2f;
    final float cy = height / 2f;
    Text iconText = topic.iconText();
    if (iconText != null) {
      iconText.draw(c, (int) iconCx - iconText.getWidth() / 2, (int) cy - iconText.getHeight() / 2, null, 1f, iconReceiver);
    }

    if (nameText != null) {
      int textLeft = rtl ? width - textLeft() - nameText.getWidth() : textLeft();
      nameText.draw(c, textLeft, (int) cy - nameText.getHeight() / 2, null, 1f);
      int markLeft = textLeft() + nameText.getWidth() + ChatView.getMutePadding();
      if (topic.isPinned()) {
        drawPin(c, markLeft, cy, width, rtl);
      }
    }

    Counter counter = topic.counter();
    float radius = ChatView.getCounterRadius();
    counter.draw(c, width - padding - radius, cy, Gravity.RIGHT, 1f);
  }

  private static void drawPin (Canvas c, int left, float cy, int viewWidth, boolean rtl) {
    Drawable drawable = Drawables.get(R.drawable.deproko_baseline_pin_16);
    Drawables.drawRtl(c, drawable, left, (int) cy - drawable.getMinimumHeight() / 2, Paints.getIconLightPorterDuffPaint(), viewWidth, rtl);
  }
}
