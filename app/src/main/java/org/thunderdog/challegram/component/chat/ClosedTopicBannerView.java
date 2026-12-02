package org.thunderdog.challegram.component.chat;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.support.RippleSupport;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.widget.NoScrollTextView;

import me.vkryl.android.widget.FrameLayoutFix;

public class ClosedTopicBannerView extends LinearLayout {
  private final TextView textView;
  private final TextView actionView;

  public ClosedTopicBannerView (Context context, ViewController<?> parent, View.OnClickListener reopenListener) {
    super(context);
    setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, getViewHeight()));
    setOrientation(HORIZONTAL);
    setGravity(Gravity.CENTER_VERTICAL);
    setPadding(Screen.dp(14f), 0, Screen.dp(6f), 0);
    ViewSupport.setThemedBackground(this, ColorId.filling, parent);
    Views.setClickable(this);

    ImageView icon = new ImageView(context);
    icon.setScaleType(ImageView.ScaleType.CENTER);
    icon.setImageResource(R.drawable.baseline_lock_16);
    icon.setColorFilter(org.thunderdog.challegram.theme.Theme.getColor(ColorId.textLight));
    parent.addThemeFilterListener(icon, ColorId.textLight);
    addView(icon, new LayoutParams(Screen.dp(16f), Screen.dp(16f)));

    TextView text = textView = new NoScrollTextView(context);
    text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
    text.setSingleLine(true);
    text.setEllipsize(android.text.TextUtils.TruncateAt.END);
    text.setText(Lang.getString(R.string.TopicClosedBanner));
    text.setTextColor(org.thunderdog.challegram.theme.Theme.getColor(ColorId.textLight));
    parent.addThemeTextColorListener(text, ColorId.textLight);
    LayoutParams textParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    textParams.leftMargin = Screen.dp(8f);
    addView(text, textParams);

    actionView = new NoScrollTextView(context);
    actionView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
    actionView.setTypeface(Fonts.getRobotoMedium());
    actionView.setGravity(Gravity.CENTER);
    actionView.setPadding(Screen.dp(10f), 0, Screen.dp(10f), 0);
    actionView.setText(Lang.uppercase(Lang.getString(R.string.TopicReopenShort)));
    actionView.setTextColor(org.thunderdog.challegram.theme.Theme.getColor(ColorId.textNeutral));
    parent.addThemeTextColorListener(actionView, ColorId.textNeutral);
    actionView.setOnClickListener(reopenListener);
    RippleSupport.setTransparentSelector(actionView);
    addView(actionView, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
  }

  public void setState (boolean hiddenGeneral, boolean actionVisible) {
    textView.setText(Lang.getString(hiddenGeneral ? R.string.GeneralTopicHiddenBanner : R.string.TopicClosedBanner));
    actionView.setId(hiddenGeneral ? R.id.btn_toggleGeneralTopicHidden : R.id.btn_reopenTopic);
    actionView.setText(Lang.uppercase(Lang.getString(hiddenGeneral ? R.string.TopicUnhideShort : R.string.TopicReopenShort)));
    actionView.setVisibility(actionVisible ? VISIBLE : GONE);
  }

  public static int getViewHeight () {
    return Screen.dp(36f);
  }
}
