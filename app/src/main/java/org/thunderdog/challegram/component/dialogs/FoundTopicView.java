package org.thunderdog.challegram.component.dialogs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.data.TGFoundTopic;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.loader.ComplexReceiver;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSets;
import org.thunderdog.challegram.util.text.TextMedia;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.widget.AttachDelegate;
import org.thunderdog.challegram.widget.BaseView;

import me.vkryl.core.StringUtils;
import me.vkryl.core.lambda.Destroyable;

public class FoundTopicView extends BaseView implements AttachDelegate, Destroyable {
  private static final float HEIGHT = 72f;
  private static final float ICON_LEFT = 11f;
  private static final float ICON_TOP = 10f;
  private static final float ICON_SIZE = 52f;
  private static final float TEXT_LEFT = 72f;
  private static final float TITLE_TOP = 13f;
  private static final float SUBTITLE_TOP = 38f;

  private final ComplexReceiver iconReceiver;
  private @Nullable TGFoundTopic topic;
  private @Nullable Text title, subtitle, iconText;
  private int layoutWidth;

  public FoundTopicView (Context context, Tdlib tdlib) {
    super(context, tdlib);
    iconReceiver = new ComplexReceiver(this);
  }

  public static int getViewHeight () {
    return Screen.dp(HEIGHT);
  }

  @Override
  public void attach () {
    iconReceiver.attach();
  }

  @Override
  public void detach () {
    iconReceiver.detach();
  }

  @Override
  public void performDestroy () {
    iconReceiver.performDestroy();
  }

  public @Nullable TGFoundTopic getTopic () {
    return topic;
  }

  public void setTopic (@Nullable TGFoundTopic topic) {
    this.topic = topic;
    iconText = topic != null ? TGTopic.newIconText(tdlib, topic.customEmojiId(), topic.iconGlyph(), 22, 24, this::onIconInvalidated) : null;
    if (iconText != null) {
      iconText.requestMedia(iconReceiver);
    } else {
      iconReceiver.clear();
    }
    buildLayout(getMeasuredWidth());
    invalidate();
  }

  private void onIconInvalidated (Text text, @Nullable TextMedia specificMedia) {
    if (iconText == text) {
      if (!text.invalidateMediaContent(iconReceiver, specificMedia)) {
        text.requestMedia(iconReceiver);
      }
      invalidate();
    }
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(getViewHeight(), MeasureSpec.EXACTLY));
    if (layoutWidth != getMeasuredWidth()) {
      buildLayout(getMeasuredWidth());
    }
  }

  private void buildLayout (int width) {
    layoutWidth = width;
    int avail = width - Screen.dp(TEXT_LEFT) - ChatView.getTimePaddingRight();
    if (topic == null || avail <= 0) {
      title = subtitle = null;
      return;
    }
    int titleAvail = topic.isClosed() ? avail - Drawables.get(R.drawable.baseline_lock_16).getMinimumWidth() - ChatView.getMutePadding() : avail;
    title = titleAvail > 0 && !StringUtils.isEmpty(topic.name()) ?
      new Text.Builder(topic.name(), titleAvail, Paints.robotoStyleProvider(17f), TextColorSets.Regular.NORMAL)
        .singleLine()
        .allBold()
        .highlight(topic.highlight())
        .noClickable()
        .build() : null;
    String chatTitle = topic.chatTitle();
    subtitle = !StringUtils.isEmpty(chatTitle) ?
      new Text.Builder(chatTitle, avail, Paints.robotoStyleProvider(16f), TextColorSets.Regular.LIGHT)
        .singleLine()
        .noClickable()
        .build() : null;
  }

  @Override
  protected void onDraw (Canvas c) {
    if (topic == null) {
      return;
    }
    final boolean rtl = Lang.rtl();
    final int viewWidth = getMeasuredWidth();
    final int size = Screen.dp(ICON_SIZE);
    final int iconLeft = rtl ? viewWidth - Screen.dp(ICON_LEFT) - size : Screen.dp(ICON_LEFT);
    final int iconTop = Screen.dp(ICON_TOP);
    if (iconText != null) {
      iconText.draw(c, iconLeft + (size - iconText.getWidth()) / 2, iconTop + (size - iconText.getHeight()) / 2, null, 1f, iconReceiver);
    }
    final int textLeft = Screen.dp(TEXT_LEFT);
    final int titleTop = Screen.dp(TITLE_TOP);
    if (title != null) {
      title.draw(c, textLeft, titleTop);
      if (topic.isClosed()) {
        Drawable lock = Drawables.get(R.drawable.baseline_lock_16);
        int lockTop = titleTop + (title.getLineHeight(false) - lock.getMinimumHeight()) / 2;
        Drawables.drawRtl(c, lock, textLeft + title.getWidth() + ChatView.getMutePadding(), lockTop, Paints.getIconLightPorterDuffPaint(), viewWidth, rtl);
      }
    }
    if (subtitle != null) {
      subtitle.draw(c, textLeft, Screen.dp(SUBTITLE_TOP));
    }
  }
}
