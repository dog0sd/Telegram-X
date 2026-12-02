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
package org.thunderdog.challegram.ui;

import android.Manifest;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.DownloadManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.BroadcastReceiver;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.Settings.Secure;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.GeolocationPermissions;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.view.WindowCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.drinkless.tdlib.TdApi;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.helper.LocationHelper;
import org.thunderdog.challegram.navigation.SettingsWrapBuilder;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.ColorState;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeChangeListener;
import org.thunderdog.challegram.theme.ThemeManager;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Intents;
import org.thunderdog.challegram.tool.Keyboard;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.ui.camera.CameraController;
import org.thunderdog.challegram.webapp.WebAppBiometry;
import org.thunderdog.challegram.webapp.WebAppCreateBot;
import org.thunderdog.challegram.webapp.WebAppDock;
import org.thunderdog.challegram.webapp.WebAppFilePicker;
import org.thunderdog.challegram.webapp.WebAppHaptics;
import org.thunderdog.challegram.webapp.WebAppOauth;
import org.thunderdog.challegram.webapp.WebAppSensors;
import org.thunderdog.challegram.webapp.WebAppStorage;
import org.thunderdog.challegram.widget.PopupLayout;
import org.thunderdog.challegram.widget.RootFrameLayout;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.StringUtils;
import me.vkryl.core.lambda.RunnableBool;
import tgx.td.ChatId;
import tgx.td.Td;

public class WebAppController extends ViewController<WebAppController.Args> implements PopupLayout.DismissListener, RootFrameLayout.InsetsChangeListener, ThemeChangeListener, WebAppDock.Entry {

  public static class Args {
    public final long botUserId;
    public final long chatId;
    public final String botName;
    public final @Nullable String keyboardButtonText; // non-null only for reply-keyboard web apps (SendWebAppData)
    public final @Nullable RunnableBool ageVerificationCallback; // non-null only for the age verification flow
    public final @Nullable TdApi.WebAppOpenMode mode; // non-null only for deep links carrying an open mode

    public Args (long botUserId, long chatId, String botName, @Nullable String keyboardButtonText, @Nullable RunnableBool ageVerificationCallback, @Nullable TdApi.WebAppOpenMode mode) {
      this.botUserId = botUserId;
      this.chatId = chatId;
      this.botName = botName;
      this.keyboardButtonText = keyboardButtonText;
      this.ageVerificationCallback = ageVerificationCallback;
      this.mode = mode;
    }
  }

  private PopupLayout popupLayout;
  private FrameLayoutFix rootView;
  private WebView webView;
  private ProgressBar progressBar;
  private FrameLayoutFix topBar;
  private TextView titleView;
  private ImageView closeButton;
  private LinearLayout fullscreenControls;
  private ImageView fullscreenCloseButton;
  private LinearLayout bottomBar;
  private BottomButton mainButton, secondaryButton;
  private @Nullable View customView;
  private @Nullable WebChromeClient.CustomViewCallback customViewCallback;

  private long launchId;
  private long documentGeneration;
  private boolean initialLoadFinished;
  private boolean restrictBridgeToOrigin;
  private @Nullable String trustedOrigin;
  private boolean backButtonVisible, settingsButtonVisible;
  private boolean needCloseConfirmation;
  private boolean isFullscreen, isOrientationLocked;
  private boolean isMinimized;
  private boolean compactMode, isExpanded;
  private String secondaryButtonPosition = "left";

  private int headerColor, backgroundColor, bottomBarColor;
  private @Nullable String headerColorKey;
  private @Nullable Drawable verifiedBadge;
  private @Nullable BroadcastReceiver shortcutReceiver;
  private String botPrivacyPolicyUrl = "";
  private int botBackgroundLight = -1, botBackgroundDark = -1, botHeaderLight = -1, botHeaderDark = -1;

  private WebAppStorage storage;
  private WebAppBiometry biometry;
  private WebAppSensors sensors;
  private WebAppFilePicker filePicker;

  public WebAppController (Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override
  public int getId () {
    return R.id.controller_webApp;
  }

  private static final class BottomButton extends FrameLayoutFix {
    private final TextView textView;
    private final ProgressBar progressView;
    private boolean isActive = true, isShown, inProgress;
    private int customColor, customTextColor;

    BottomButton (Context context) {
      super(context);
      textView = new TextView(context);
      textView.setGravity(Gravity.CENTER);
      textView.setSingleLine(true);
      textView.setEllipsize(TextUtils.TruncateAt.END);
      textView.setTextSize(15f);
      textView.setTypeface(Fonts.getRobotoMedium());
      textView.setPadding(Screen.dp(12f), 0, Screen.dp(12f), 0);
      textView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
      addView(textView);
      progressView = new ProgressBar(context);
      progressView.setAlpha(0f);
      progressView.setVisibility(View.GONE);
      progressView.setLayoutParams(FrameLayoutFix.newParams(Screen.dp(22f), Screen.dp(22f), Gravity.CENTER));
      addView(progressView);
      setVisibility(View.GONE);
    }

    void apply (JSONObject data, int defaultColor, int defaultTextColor) {
      isActive = data.optBoolean("is_active", true);
      String text = data.optString("text", "");
      customColor = parseColor(data.optString("color", null));
      customTextColor = parseColor(data.optString("text_color", null));
      if (!text.contentEquals(textView.getText())) {
        textView.setText(text);
      }
      setContentDescription(text);
      setInProgress(data.optBoolean("is_progress_visible", false));
      setEnabled(isActive);
      animate().alpha(isActive ? 1f : .5f).setDuration(ANIMATION_DURATION).start();
      isShown = data.optBoolean("is_visible", false) && !text.trim().isEmpty();
      applyColors(defaultColor, defaultTextColor);
    }

    private void setInProgress (boolean inProgress) {
      if (this.inProgress == inProgress) {
        return;
      }
      this.inProgress = inProgress;
      textView.animate().alpha(inProgress ? 0f : 1f).scaleX(inProgress ? .8f : 1f).scaleY(inProgress ? .8f : 1f).setDuration(ANIMATION_DURATION).start();
      progressView.setVisibility(View.VISIBLE);
      progressView.animate().alpha(inProgress ? 1f : 0f).setDuration(ANIMATION_DURATION).withEndAction(() -> {
        if (!this.inProgress) {
          progressView.setVisibility(View.GONE);
        }
      }).start();
    }

    void applyColors (int defaultColor, int defaultTextColor) {
      int color = customColor != 0 ? customColor : defaultColor;
      int textColor = customTextColor != 0 ? customTextColor : defaultTextColor;
      float radius = Screen.dp(10f);
      GradientDrawable shape = new GradientDrawable();
      shape.setCornerRadius(radius);
      shape.setColor(color);
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radius);
        mask.setColor(Color.WHITE);
        setBackground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.alphaColor(.25f, textColor)), shape, mask));
        progressView.setIndeterminateTintList(ColorStateList.valueOf(textColor));
      } else {
        setBackground(shape);
      }
      textView.setTextColor(textColor);
    }
  }

  private static final long ANIMATION_DURATION = 180L;

  private static int parseColor (@Nullable String color) {
    if (StringUtils.isEmpty(color)) {
      return 0;
    }
    try {
      return Color.parseColor(color);
    } catch (Throwable t) {
      return 0;
    }
  }

  private ImageView newIconButton (Context context, int iconRes, int width, int height, int gravity) {
    ImageView view = new ImageView(context);
    view.setScaleType(ImageView.ScaleType.CENTER);
    view.setImageResource(iconRes);
    view.setColorFilter(Theme.iconColor());
    addThemeFilterListener(view, ColorId.icon);
    view.setLayoutParams(FrameLayoutFix.newParams(width, height, gravity));
    Views.setClickable(view);
    return view;
  }

  @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
  @Override
  protected View onCreateView (Context context) {
    Args args = getArgumentsStrict();
    storage = new WebAppStorage(tdlib.myUserId(), args.botUserId);
    biometry = new WebAppBiometry(storage, tdlib.myUserId(), args.botUserId);
    sensors = new WebAppSensors(context, (type, data) -> notifyEvent(type, data));
    filePicker = new WebAppFilePicker(this);
    WebAppFilePicker.cleanup();

    rootView = new FrameLayoutFix(context);
    rootView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    webView = new WebView(context);
    WebSettings settings = webView.getSettings();
    settings.setJavaScriptEnabled(true);
    settings.setDomStorageEnabled(true);
    settings.setDatabaseEnabled(true);
    settings.setGeolocationEnabled(true);
    settings.setMediaPlaybackRequiresUserGesture(false);
    settings.setAllowFileAccess(false);
    settings.setAllowContentAccess(false);
    settings.setAllowFileAccessFromFileURLs(false);
    settings.setAllowUniversalAccessFromFileURLs(false);
    settings.setCacheMode(WebSettings.LOAD_DEFAULT);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    }
    FrameLayoutFix.LayoutParams webParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    webParams.topMargin = getTopBarHeight();
    webView.setLayoutParams(webParams);
    webView.setWebViewClient(new WebViewClient() {
      @Override
      public void onPageStarted (WebView view, String url, Bitmap favicon) {
        super.onPageStarted(view, url, favicon);
        documentGeneration++;
        if (!initialLoadFinished) {
          trustedOrigin = getOriginHost(url);
        }
      }

      @Override
      public void onPageFinished (WebView view, String url) {
        super.onPageFinished(view, url);
        initialLoadFinished = true;
        hideProgress();
      }

      @Override
      public boolean shouldOverrideUrlLoading (WebView view, WebResourceRequest request) {
        return handleNavigation(request.getUrl());
      }

      @SuppressWarnings("deprecation")
      @Override
      public boolean shouldOverrideUrlLoading (WebView view, String url) {
        return handleNavigation(Uri.parse(url));
      }
    });
    webView.setWebChromeClient(new ChromeClient());
    webView.setOnTouchListener((v, event) -> {
      if (event.getActionMasked() == MotionEvent.ACTION_UP) {
        lastUserGestureTime = SystemClock.elapsedRealtime();
      }
      return false;
    });
    setupBridge();
    webView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
      if (bottom - top != oldBottom - oldTop) {
        sendViewportChanged();
      }
    });
    rootView.addView(webView);

    progressBar = new ProgressBar(context);
    progressBar.setLayoutParams(FrameLayoutFix.newParams(Screen.dp(40f), Screen.dp(40f), Gravity.CENTER));
    rootView.addView(progressBar);

    bottomBar = new LinearLayout(context);
    bottomBar.setOrientation(LinearLayout.HORIZONTAL);
    bottomBar.setPadding(Screen.dp(12f), Screen.dp(8f), Screen.dp(12f), Screen.dp(8f));
    bottomBar.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    bottomBar.setVisibility(View.GONE);
    mainButton = new BottomButton(context);
    mainButton.setOnClickListener(v -> {
      if (mainButton.isActive) {
        notifyEvent("main_button_pressed", (String) null);
      }
    });
    secondaryButton = new BottomButton(context);
    secondaryButton.setOnClickListener(v -> {
      if (secondaryButton.isActive) {
        notifyEvent("secondary_button_pressed", (String) null);
      }
    });
    rootView.addView(bottomBar);

    topBar = new FrameLayoutFix(context);
    topBar.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, getTopBarHeight(), Gravity.TOP));
    topBar.setPadding(0, Screen.getStatusBarHeight(), 0, 0);
    Views.setClickable(topBar);
    rootView.addView(topBar);

    closeButton = newIconButton(context, R.drawable.baseline_close_24, Screen.dp(56f), Screen.dp(56f), Gravity.START);
    closeButton.setOnClickListener(v -> onCloseOrBackPressed());
    closeButton.setContentDescription(Lang.getString(R.string.WebAppClose));
    topBar.addView(closeButton);

    ImageView moreButton = newIconButton(context, R.drawable.baseline_more_vert_24, Screen.dp(56f), Screen.dp(56f), Gravity.END);
    moreButton.setOnClickListener(v -> showMoreMenu());
    moreButton.setContentDescription(Lang.getString(R.string.WebAppMore));
    topBar.addView(moreButton);

    ImageView minimizeButton = newIconButton(context, R.drawable.baseline_keyboard_arrow_down_24, Screen.dp(48f), Screen.dp(56f), Gravity.END);
    ((FrameLayoutFix.LayoutParams) minimizeButton.getLayoutParams()).rightMargin = Screen.dp(56f);
    minimizeButton.setOnClickListener(v -> minimize());
    minimizeButton.setContentDescription(Lang.getString(R.string.WebAppMinimize));
    topBar.addView(minimizeButton);

    titleView = new TextView(context);
    titleView.setGravity(Gravity.CENTER);
    titleView.setSingleLine(true);
    titleView.setEllipsize(TextUtils.TruncateAt.END);
    titleView.setTextSize(19f);
    titleView.setText(args.botName);
    titleView.setCompoundDrawablePadding(Screen.dp(4f));
    FrameLayoutFix.LayoutParams titleParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.WRAP_CONTENT, Screen.dp(56f), Gravity.CENTER);
    titleParams.leftMargin = titleParams.rightMargin = Screen.dp(56f + 48f);
    titleView.setLayoutParams(titleParams);
    topBar.addView(titleView);

    fullscreenControls = new LinearLayout(context);
    fullscreenControls.setOrientation(LinearLayout.HORIZONTAL);
    GradientDrawable pill = new GradientDrawable();
    pill.setCornerRadius(Screen.dp(18f));
    pill.setColor(0x66000000);
    fullscreenControls.setBackground(pill);
    FrameLayoutFix.LayoutParams pillParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.WRAP_CONTENT, Screen.dp(36f), Gravity.TOP | Gravity.END);
    pillParams.topMargin = Screen.getStatusBarHeight() + Screen.dp(8f);
    pillParams.rightMargin = Screen.dp(12f);
    fullscreenControls.setLayoutParams(pillParams);
    fullscreenControls.setVisibility(View.GONE);
    fullscreenCloseButton = new ImageView(context);
    fullscreenCloseButton.setScaleType(ImageView.ScaleType.CENTER);
    fullscreenCloseButton.setImageResource(R.drawable.baseline_close_24);
    fullscreenCloseButton.setColorFilter(Color.WHITE);
    fullscreenCloseButton.setLayoutParams(new LinearLayout.LayoutParams(Screen.dp(40f), Screen.dp(36f)));
    fullscreenCloseButton.setOnClickListener(v -> onCloseOrBackPressed());
    fullscreenCloseButton.setContentDescription(Lang.getString(R.string.WebAppClose));
    fullscreenControls.addView(fullscreenCloseButton);
    ImageView fullscreenMinimizeButton = new ImageView(context);
    fullscreenMinimizeButton.setScaleType(ImageView.ScaleType.CENTER);
    fullscreenMinimizeButton.setImageResource(R.drawable.baseline_keyboard_arrow_down_24);
    fullscreenMinimizeButton.setColorFilter(Color.WHITE);
    fullscreenMinimizeButton.setLayoutParams(new LinearLayout.LayoutParams(Screen.dp(36f), Screen.dp(36f)));
    fullscreenMinimizeButton.setOnClickListener(v -> minimize());
    fullscreenMinimizeButton.setContentDescription(Lang.getString(R.string.WebAppMinimize));
    fullscreenControls.addView(fullscreenMinimizeButton);
    ImageView fullscreenMoreButton = new ImageView(context);
    fullscreenMoreButton.setScaleType(ImageView.ScaleType.CENTER);
    fullscreenMoreButton.setImageResource(R.drawable.baseline_more_vert_24);
    fullscreenMoreButton.setColorFilter(Color.WHITE);
    fullscreenMoreButton.setLayoutParams(new LinearLayout.LayoutParams(Screen.dp(40f), Screen.dp(36f)));
    fullscreenMoreButton.setOnClickListener(v -> showMoreMenu());
    fullscreenMoreButton.setContentDescription(Lang.getString(R.string.WebAppMore));
    fullscreenControls.addView(fullscreenMoreButton);
    rootView.addView(fullscreenControls);

    ThemeManager.instance().addThemeListener(this);
    updateVerifiedBadge();
    applyColors();
    loadBotInfo();

    return rootView;
  }

  private void hideProgress () {
    if (progressBar.getVisibility() == View.VISIBLE) {
      fadeView(progressBar, false);
    }
  }

  private static int getTopBarHeight () {
    return Screen.dp(56f) + Screen.getStatusBarHeight();
  }

  private static final float COMPACT_HEIGHT_FACTOR = 0.6f;

  private static boolean isCompactMode (@Nullable TdApi.WebAppOpenMode mode) {
    return mode != null && mode.getConstructor() == TdApi.WebAppOpenModeCompact.CONSTRUCTOR;
  }

  private static int compactSheetHeight (int screenHeight) {
    return (int) (screenHeight * COMPACT_HEIGHT_FACTOR);
  }

  private void setRootViewHeight (int height) {
    ViewGroup.LayoutParams params = rootView.getLayoutParams();
    if (params == null) {
      params = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
    } else {
      params.height = height;
    }
    rootView.setLayoutParams(params);
  }

  private void onExpandRequested () {
    if (!compactMode || isExpanded || isFullscreen) {
      return;
    }
    isExpanded = true;
    int targetHeight = Screen.currentActualHeight();
    if (rootView.getLayoutParams().height == targetHeight) {
      sendViewportChanged();
      return;
    }
    ValueAnimator animator = ValueAnimator.ofInt(rootView.getLayoutParams().height, targetHeight);
    animator.setDuration(220L);
    animator.setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR);
    animator.addUpdateListener(animation -> setRootViewHeight((int) animation.getAnimatedValue()));
    animator.start();
  }

  public void show () {
    getValue();
    popupLayout = new PopupLayout(context());
    popupLayout.setDismissListener(this);
    popupLayout.setHideUnderCamera(true);
    popupLayout.setBackListener((fromTop, commit) -> {
      if (customView != null) {
        if (commit) {
          hideCustomView();
        }
        return true;
      }
      if (backButtonVisible) {
        if (commit) {
          notifyEvent("back_button_pressed", (String) null);
        }
        return true;
      }
      if (webView != null && webView.canGoBack()) {
        if (commit) {
          webView.goBack();
        }
        return true;
      }
      if (needCloseConfirmation) {
        if (commit) {
          confirmClose();
        }
        return true;
      }
      return false;
    });
    popupLayout.init(true);
    popupLayout.setNeedRootInsets();
    Args args = getArgumentsStrict();
    compactMode = isCompactMode(args.mode);
    int popupHeight = Screen.currentActualHeight();
    if (compactMode) {
      popupHeight = compactSheetHeight(popupHeight);
      setRootViewHeight(popupHeight);
    }
    popupLayout.showSimplePopupView(getValue(), popupHeight);
    context().getRootView().addInsetsChangeListener(this);
    updateStatusBar();
    if (isOrientationLocked) {
      context().setOrientationLockFlagEnabled(BaseActivity.ORIENTATION_FLAG_WEB_APP, true);
    }
  }


  public void onWebAppReceived (TdApi.WebAppInfo info) {
    this.launchId = info.launchId;
    if (webView != null && info.url != null) {
      documentGeneration++;
      restrictBridgeToOrigin = true;
      trustedOrigin = getOriginHost(info.url.url);
      initialLoadFinished = false;
      webView.loadUrl(info.url.url);
    }
  }

  public void openFullscreen () {
    if (!isFullscreen) {
      setFullscreen(true);
    }
  }

  public void onWebAppError (TdApi.Error error) {
    UI.showError(error);
    closeWebApp();
  }

  private static final Set<String> EXTERNAL_APP_SCHEMES = new HashSet<>(Arrays.asList("mailto", "tel"));
  private static final Set<String> OPEN_LINK_SCHEMES = new HashSet<>(Arrays.asList("http", "https", "tg"));
  private static final String TELEGRAM_LINK_HOST = "t.me";
  private static final long USER_GESTURE_TIMEOUT_MS = 10_000L;

  private long lastUserGestureTime;
  private boolean popupOpen;
  private boolean invoiceOpen;

  private boolean consumeUserGesture () {
    long time = lastUserGestureTime;
    lastUserGestureTime = 0;
    return time != 0 && SystemClock.elapsedRealtime() - time <= USER_GESTURE_TIMEOUT_MS;
  }

  private boolean handleNavigation (Uri uri) {
    String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase() : "";
    String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
    if ("tg".equals(scheme) || host.equals("t.me") || host.equals("telegram.me") || host.equals("telegram.dog")) {
      minimize();
      tdlib.ui().openUrl(this, uri.toString(), null);
      return true;
    }
    if ("http".equals(scheme) || "https".equals(scheme)) {
      return false;
    }
    if (!EXTERNAL_APP_SCHEMES.contains(scheme)) {
      return true;
    }
    try {
      Intent intent = new Intent(Intent.ACTION_VIEW, uri);
      intent.addCategory(Intent.CATEGORY_BROWSABLE);
      intent.setComponent(null);
      intent.setSelector(null);
      context().startActivity(intent);
    } catch (Throwable t) {
      Log.e(t);
    }
    return true;
  }


  private void showMoreMenu () {
    List<Integer> ids = new ArrayList<>();
    List<String> titles = new ArrayList<>();
    List<Integer> icons = new ArrayList<>();
    if (settingsButtonVisible) {
      ids.add(R.id.btn_settings);
      titles.add(Lang.getString(R.string.Settings));
      icons.add(R.drawable.baseline_settings_24);
    }
    ids.add(R.id.btn_retry);
    titles.add(Lang.getString(R.string.Reload));
    icons.add(R.drawable.baseline_replay_24);
    ids.add(R.id.btn_addToHomeScreen);
    titles.add(Lang.getString(R.string.WebAppAddToHomeScreen));
    icons.add(R.drawable.baseline_add_24);
    ids.add(R.id.btn_privacySettings);
    titles.add(Lang.getString(R.string.WebAppPermissions));
    icons.add(R.drawable.baseline_lock_24);
    ids.add(R.id.btn_webAppTerms);
    titles.add(Lang.getString(R.string.WebAppTermsOfUse));
    icons.add(R.drawable.baseline_info_24);
    TdApi.AttachmentMenuBot menuBot = tdlib.attachmentMenuBot(getArgumentsStrict().botUserId);
    if (menuBot != null && menuBot.isAdded) {
      ids.add(R.id.btn_removeFromAttachmentMenu);
      titles.add(Lang.getString(R.string.WebAppRemoveFromAttachmentMenu));
      icons.add(R.drawable.baseline_delete_24);
    }
    if (!StringUtils.isEmpty(botPrivacyPolicyUrl)) {
      ids.add(R.id.btn_webAppPrivacyPolicy);
      titles.add(Lang.getString(R.string.WebAppPrivacyPolicy));
      icons.add(R.drawable.baseline_policy_24);
    }
    ids.add(R.id.btn_close);
    titles.add(Lang.getString(R.string.WebAppClose));
    icons.add(R.drawable.baseline_close_24);

    int[] idsArray = new int[ids.size()];
    int[] iconsArray = new int[icons.size()];
    for (int i = 0; i < ids.size(); i++) {
      idsArray[i] = ids.get(i);
      iconsArray[i] = icons.get(i);
    }
    showOptions(null, idsArray, titles.toArray(new String[0]), null, iconsArray, (itemView, id) -> {
      if (id == R.id.btn_settings) {
        notifyEvent("settings_button_pressed", (String) null);
      } else if (id == R.id.btn_retry) {
        if (webView != null) {
          progressBar.animate().cancel();
          progressBar.setAlpha(1f);
          progressBar.setVisibility(View.VISIBLE);
          webView.reload();
        }
      } else if (id == R.id.btn_addToHomeScreen) {
        addToHomeScreen(createRequestContext());
      } else if (id == R.id.btn_privacySettings) {
        showPermissionsMenu();
      } else if (id == R.id.btn_webAppTerms) {
        openExternalUrl(Lang.getStringSecure(R.string.url_miniAppsTerms));
      } else if (id == R.id.btn_webAppPrivacyPolicy) {
        openExternalUrl(botPrivacyPolicyUrl);
      } else if (id == R.id.btn_removeFromAttachmentMenu) {
        removeFromAttachmentMenu();
      } else if (id == R.id.btn_close) {
        onCloseRequested();
      }
      return true;
    });
  }

  private void removeFromAttachmentMenu () {
    long botUserId = getArgumentsStrict().botUserId;
    tdlib.send(new TdApi.ToggleBotIsAddedToAttachmentMenu(botUserId, false, false), (ok, error) -> runOnUiThreadOptional(() -> {
      if (error != null) {
        UI.showError(error);
      } else {
        UI.showToast(R.string.WebAppRemovedFromAttachmentMenu, android.widget.Toast.LENGTH_SHORT);
      }
    }));
  }

  private static final String[] PERMISSION_KEYS = {
    WebAppStorage.PERMISSION_CAMERA,
    WebAppStorage.PERMISSION_MICROPHONE,
    WebAppStorage.PERMISSION_LOCATION,
    WebAppStorage.PERMISSION_BIOMETRY
  };
  private static final int[] PERMISSION_NAMES = {
    R.string.WebAppPermissionNameCamera,
    R.string.WebAppPermissionNameMicrophone,
    R.string.WebAppPermissionNameLocation,
    R.string.WebAppPermissionNameBiometry
  };
  private static final int[] PERMISSION_IDS = {
    R.id.btn_webAppPermissionCamera,
    R.id.btn_webAppPermissionMicrophone,
    R.id.btn_webAppPermissionLocation,
    R.id.btn_webAppPermissionBiometry
  };

  private static final int[] PERMISSION_ICONS = {
    R.drawable.baseline_camera_alt_24,
    R.drawable.baseline_mic_24,
    R.drawable.baseline_location_on_24,
    R.drawable.baseline_fingerprint_24
  };

  private void showPermissionsMenu () {
    ListItem[] items = new ListItem[PERMISSION_KEYS.length];
    boolean[] initial = new boolean[PERMISSION_KEYS.length];
    for (int i = 0; i < PERMISSION_KEYS.length; i++) {
      boolean allowed = isPermissionEffective(PERMISSION_KEYS[i]);
      initial[i] = allowed;
      items[i] = new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, PERMISSION_IDS[i], PERMISSION_ICONS[i], PERMISSION_NAMES[i], allowed);
    }
    showSettings(new SettingsWrapBuilder(R.id.btn_privacySettings)
      .setAllowResize(false)
      .setDisableToggles(true)
      .addHeaderItem(new ListItem(ListItem.TYPE_HEADER, 0, 0, R.string.WebAppPermissions))
      .setRawItems(items)
      .setSaveStr(R.string.Save)
      .setSettingProcessor((item, view, isUpdate) -> {
        view.getToggler().setRadioEnabled(item.isSelected(), isUpdate);
        int index = indexOfPermissionItem(item.getId());
        boolean blocked = !item.isSelected() && index != -1 && isPermissionBlockedBySystem(PERMISSION_KEYS[index]);
        view.setData(item.isSelected() ? R.string.Allow : blocked ? R.string.WebAppPermissionBlocked : R.string.WebAppPermissionAsk);
      })
      .setOnSettingItemClick((view, settingsId, item, doneButton, adapter, window) -> {
        item.setSelected(!item.isSelected());
        adapter.updateValuedSetting(item);
      })
      .setIntDelegate((id, result) -> {
        for (int i = 0; i < PERMISSION_KEYS.length; i++) {
          if (items[i].isSelected() != initial[i]) {
            applyPermission(PERMISSION_KEYS[i], items[i].isSelected());
          }
        }
      })
    );
  }

  private static int indexOfPermissionItem (int id) {
    for (int i = 0; i < PERMISSION_IDS.length; i++) {
      if (PERMISSION_IDS[i] == id) {
        return i;
      }
    }
    return -1;
  }

  private static @Nullable String[] systemPermissionsFor (String key) {
    switch (key) {
      case WebAppStorage.PERMISSION_CAMERA:
        return new String[] {Manifest.permission.CAMERA};
      case WebAppStorage.PERMISSION_MICROPHONE:
        return new String[] {Manifest.permission.RECORD_AUDIO};
      case WebAppStorage.PERMISSION_LOCATION:
        return LOCATION_PERMISSIONS;
    }
    return null;
  }

  private boolean isPermissionBlockedBySystem (String key) {
    String[] permissions = systemPermissionsFor(key);
    if (permissions == null || storage.getAccess(key) != WebAppStorage.Access.GRANTED) {
      return false;
    }
    for (String permission : permissions) {
      if (context().permissions().checkPermission(permission)) {
        return false;
      }
    }
    return true;
  }

  private boolean isPermissionEffective (String key) {
    return storage.getAccess(key) == WebAppStorage.Access.GRANTED && !isPermissionBlockedBySystem(key);
  }

  private void applyPermission (String key, boolean allowed) {
    int current = storage.getAccess(key);
    if (allowed == (current == WebAppStorage.Access.GRANTED)) {
      return;
    }
    storage.setAccess(key, allowed ? WebAppStorage.Access.GRANTED : WebAppStorage.Access.UNKNOWN);
    if (WebAppStorage.PERMISSION_BIOMETRY.equals(key)) {
      sendBiometryInfo(createRequestContext());
    }
  }


  private void onCloseOrBackPressed () {
    if (backButtonVisible) {
      notifyEvent("back_button_pressed", (String) null);
    } else {
      onCloseRequested();
    }
  }

  private void onCloseRequested () {
    if (needCloseConfirmation) {
      confirmClose();
    } else {
      closeWebApp();
    }
  }

  private void confirmClose () {
    showDialog(getArgumentsStrict().botName, Lang.getString(R.string.WebAppCloseConfirm), Lang.getString(R.string.WebAppCloseAnyway), Lang.getString(R.string.Cancel), true, confirmed -> {
      if (confirmed) {
        closeWebApp();
      }
    });
  }

  private void closeWebApp () {
    if (isMinimized) {
      closeMinimized();
    } else if (popupLayout != null) {
      popupLayout.hideWindow(true);
    }
  }


  private void minimize () {
    if (popupLayout == null || isMinimized) {
      return;
    }
    isMinimized = true;
    resetStatusBar();
    Keyboard.hide(webView);
    sensors.setPaused(true);
    notifyVisibility(false);
    context().webAppDock().add(this);
    popupLayout.hideWindow(true);
  }

  private void restore () {
    if (!isMinimized || popupLayout != null) {
      return;
    }
    context().webAppDock().remove(this);
    isMinimized = false;
    show();
    sensors.setPaused(false);
    notifyVisibility(true);
  }

  private void closeMinimized () {
    context().webAppDock().remove(this);
    onWebAppClosed();
  }

  private void notifyVisibility (boolean isVisible) {
    notifyEvent("visibility_changed", json("is_visible", isVisible));
  }

  @Override
  public Tdlib getDockTdlib () {
    return tdlib;
  }

  @Override
  public long getDockBotUserId () {
    return getArgumentsStrict().botUserId;
  }

  @Override
  public String getDockTitle () {
    return getArgumentsStrict().botName;
  }

  @Override
  public void restoreFromDock () {
    restore();
  }

  @Override
  public void closeFromDock () {
    closeMinimized();
  }

  public static boolean restoreMinimized (BaseActivity context, Tdlib tdlib, long botUserId) {
    WebAppDock.Entry entry = context.webAppDock().find(tdlib, botUserId);
    if (entry != null) {
      entry.restoreFromDock();
      return true;
    }
    return false;
  }

  private int bottomInset;

  @Override
  public void onInsetsChanged (RootFrameLayout viewGroup, Rect effectiveInsets, Rect effectiveInsetsWithoutIme, Rect systemInsets, Rect systemInsetsWithoutIme, boolean isUpdate) {
    if (bottomInset != effectiveInsetsWithoutIme.bottom) {
      bottomInset = effectiveInsetsWithoutIme.bottom;
      sendSafeAreaChanged();
    }
  }


  @Override
  public boolean needsTempUpdates () {
    return false;
  }

  @Override
  public void onThemeColorsChanged (boolean areTemp, @Nullable ColorState state) {
    if (!areTemp && !isDestroyed()) {
      applyColors();
      sendThemeChanged();
    }
  }

  private void updateVerifiedBadge () {
    TdApi.User bot = tdlib.cache().user(getArgumentsStrict().botUserId);
    if (bot == null || !Td.isVerified(bot)) {
      verifiedBadge = null;
      titleView.setCompoundDrawablesRelative(null, null, null, null);
      return;
    }
    verifiedBadge = Drawables.get(R.drawable.deproko_baseline_verify_24).mutate();
    int size = Screen.dp(20f);
    verifiedBadge.setBounds(0, 0, size, size);
    titleView.setCompoundDrawablesRelative(null, null, verifiedBadge, null);
    titleView.setContentDescription(Lang.getString(R.string.WebAppVerifiedBot) + ", " + bot.firstName);
  }

  private void loadBotInfo () {
    tdlib.cache().userFull(getArgumentsStrict().botUserId, userFull -> runOnUiThreadOptional(() -> {
      updateVerifiedBadge();
      if (userFull == null || userFull.botInfo == null) {
        return;
      }
      TdApi.BotInfo botInfo = userFull.botInfo;
      botPrivacyPolicyUrl = botInfo.privacyPolicyUrl;
      botBackgroundLight = botInfo.webAppBackgroundLightColor;
      botBackgroundDark = botInfo.webAppBackgroundDarkColor;
      botHeaderLight = botInfo.webAppHeaderLightColor;
      botHeaderDark = botInfo.webAppHeaderDarkColor;
      applyColors();
    }));
  }

  private static int themed (int lightColor, int darkColor) {
    int color = Theme.isDark() ? darkColor : lightColor;
    return color != -1 ? 0xFF000000 | color : 0;
  }

  private int resolveBackgroundColor () {
    if (backgroundColor != 0) {
      return backgroundColor;
    }
    int botColor = themed(botBackgroundLight, botBackgroundDark);
    return botColor != 0 ? botColor : Theme.backgroundColor();
  }

  private int resolveHeaderColor () {
    if (headerColorKey != null) {
      return "secondary_bg_color".equals(headerColorKey) ? Theme.fillingColor() : Theme.backgroundColor();
    }
    if (headerColor != 0) {
      return headerColor;
    }
    int botColor = themed(botHeaderLight, botHeaderDark);
    return botColor != 0 ? botColor : Theme.backgroundColor();
  }

  private boolean isVisibleOnScreen () {
    return popupLayout != null && !isMinimized;
  }

  private void updateStatusBar () {
    if (!isVisibleOnScreen() || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
      return;
    }
    int color = customView != null ? Color.BLACK : isFullscreen ? resolveBackgroundColor() : resolveHeaderColor();
    setLightStatusBar(isLightColor(color));
    updateNavigationBar();
  }

  private void resetStatusBar () {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      setLightStatusBar(Theme.needLightStatusBar());
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      setLightNavigationBar(!Theme.isDark());
    }
  }

  private void updateNavigationBar () {
    if (!isVisibleOnScreen() || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      return;
    }
    int color = customView != null ? Color.BLACK : isBottomBarVisible() && bottomBarColor != 0 ? bottomBarColor : isBottomBarVisible() ? Theme.fillingColor() : resolveBackgroundColor();
    setLightNavigationBar(isLightColor(color));
  }

  private void setLightNavigationBar (boolean isLight) {
    android.view.Window window = context().getWindow();
    WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightNavigationBars(isLight);
  }

  private void setLightStatusBar (boolean isLight) {
    android.view.Window window = context().getWindow();
    WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightStatusBars(isLight);
  }

  private void applyColors () {
    if (rootView == null) {
      return;
    }
    int background = resolveBackgroundColor();
    rootView.setBackgroundColor(background);
    webView.setBackgroundColor(background);
    int header = resolveHeaderColor();
    topBar.setBackgroundColor(header);
    int headerContentColor = isLightColor(header) ? 0xFF000000 : 0xFFFFFFFF;
    titleView.setTextColor(headerContentColor);
    if (verifiedBadge != null) {
      verifiedBadge.setColorFilter(Theme.getColor(ColorId.textLink), PorterDuff.Mode.SRC_IN);
    }
    for (int i = 0; i < topBar.getChildCount(); i++) {
      View child = topBar.getChildAt(i);
      if (child instanceof ImageView) {
        ((ImageView) child).setColorFilter(headerContentColor);
      }
    }
    bottomBar.setBackgroundColor(bottomBarColor != 0 ? bottomBarColor : Theme.fillingColor());
    updateNavigationBar();
    int buttonColor = Theme.getColor(ColorId.textLink);
    mainButton.applyColors(buttonColor, Color.WHITE);
    secondaryButton.applyColors(Theme.fillingColor(), buttonColor);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      progressBar.setIndeterminateTintList(ColorStateList.valueOf(buttonColor));
    }
    updateStatusBar();
  }

  private static boolean isLightColor (int color) {
    double luminance = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255;
    return luminance > .6;
  }

  private void onSetHeaderColor (@Nullable JSONObject data) {
    if (data == null) {
      return;
    }
    String key = data.optString("color_key", null);
    if ("bg_color".equals(key) || "secondary_bg_color".equals(key)) {
      headerColorKey = key;
    } else {
      int color = parseColor(data.optString("color", null));
      if (color == 0) {
        return;
      }
      headerColor = color;
      headerColorKey = null;
    }
    applyColors();
  }

  private void onSetBackgroundColor (@Nullable JSONObject data) {
    int color = data != null ? parseColor(data.optString("color", null)) : 0;
    if (color != 0) {
      backgroundColor = color;
      applyColors();
    }
  }

  private void onSetBottomBarColor (@Nullable JSONObject data) {
    int color = data != null ? parseColor(data.optString("color", null)) : 0;
    bottomBarColor = color;
    applyColors();
  }


  private static String json (Object... keyValues) {
    JSONObject object = new JSONObject();
    try {
      for (int i = 0; i < keyValues.length; i += 2) {
        object.put((String) keyValues[i], keyValues[i + 1] != null ? keyValues[i + 1] : JSONObject.NULL);
      }
    } catch (Throwable ignored) { }
    return object.toString();
  }

  private void notifyEvent (String type, @Nullable JSONObject data) {
    notifyEvent(type, data != null ? data.toString() : null);
  }

  private void notifyEvent (RequestContext request, String type, @Nullable String jsonData) {
    if (isRequestContextCurrent(request)) {
      notifyEvent(type, jsonData);
    }
  }

  public void notifyEvent (String type, @Nullable String jsonData) {
    if (webView == null || !isTrustedDocumentCurrent()) {
      return;
    }
    String data = jsonData != null ? jsonData : "null";
    String js = "window.Telegram&&window.Telegram.WebView&&window.Telegram.WebView.receiveEvent(" + JSONObject.quote(type) + ", " + data + ")";
    webView.evaluateJavascript(js, null);
  }

  private void sendThemeChanged () {
    try {
      JSONObject payload = new JSONObject();
      payload.put("theme_params", TdlibUi.newWebAppThemeJson());
      notifyEvent("theme_changed", payload);
    } catch (Throwable ignored) { }
  }

  private void sendViewportChanged () {
    if (webView == null) {
      return;
    }
    notifyEvent("viewport_changed", json(
      "height", webView.getHeight() / Screen.density(),
      "is_expanded", isExpanded || !compactMode,
      "is_state_stable", true
    ));
  }

  private void sendSafeAreaChanged () {
    float density = Screen.density();
    int top = isFullscreen ? Screen.getStatusBarHeight() : 0;
    int bottom = isBottomBarVisible() ? 0 : bottomInset;
    notifyEvent("safe_area_changed", json("top", top / density, "bottom", bottom / density, "left", 0, "right", 0));
    int contentTop = isFullscreen ? Screen.dp(8f + 36f + 8f) : 0;
    notifyEvent("content_safe_area_changed", json("top", contentTop / density, "bottom", 0, "left", 0, "right", 0));
  }


  private static final String BRIDGE_NAME = "TelegramWebviewProxyMessage";
  private static final int MAX_BRIDGE_MESSAGE_LENGTH = 1024 * 1024;
  private static final int OAUTH_VERSION = 1;
  private static final String BRIDGE_SHIM =
    "window.TelegramWebviewProxy={postEvent:function(eventType,eventData){" +
      "window." + BRIDGE_NAME + ".postMessage(JSON.stringify({eventType:eventType,eventData:eventData}));" +
    "}};";

  private void setupBridge () {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
      return;
    }
    Set<String> allowedOrigins = Collections.singleton("*");
    WebViewCompat.addWebMessageListener(webView, BRIDGE_NAME, allowedOrigins, (view, message, sourceOrigin, isMainFrame, replyProxy) ->
      onBridgeMessage(view, message, sourceOrigin, isMainFrame)
    );
    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
      WebViewCompat.addDocumentStartJavaScript(webView, BRIDGE_SHIM, allowedOrigins);
    }
  }

  private void onBridgeMessage (WebView sourceWebView, WebMessageCompat message, @Nullable Uri sourceOrigin, boolean isMainFrame) {
    if (!isMainFrame || sourceWebView != webView || message == null || message.getType() != WebMessageCompat.TYPE_STRING) {
      return;
    }
    String normalizedSourceOrigin = getOriginHost(sourceOrigin != null ? sourceOrigin.toString() : null);
    if (restrictBridgeToOrigin && (
      StringUtils.isEmpty(trustedOrigin) ||
      !TextUtils.equals(trustedOrigin, normalizedSourceOrigin) ||
      !TextUtils.equals(trustedOrigin, getOriginHost())
    )) {
      return;
    }
    RequestContext request = createRequestContext();
    String payload = message.getData();
    if (payload == null || payload.length() > MAX_BRIDGE_MESSAGE_LENGTH) {
      return;
    }
    String eventType;
    JSONObject data = null;
    try {
      JSONObject object = new JSONObject(payload);
      eventType = object.getString("eventType");
      String eventData = object.optString("eventData", null);
      if (!StringUtils.isEmpty(eventData)) {
        try {
          data = new JSONObject(eventData);
        } catch (Throwable ignored) { }
      }
    } catch (Throwable t) {
      return;
    }
    if (eventType.isEmpty() || eventType.length() > 128) {
      return;
    }
    JSONObject finalData = data;
    UI.post(() -> {
      if (sourceWebView == webView && isRequestContextCurrent(request)) {
        onWebAppEvent(request, eventType, finalData);
      }
    });
  }

  private static final class RequestContext {
    private final long documentGeneration;
    private final boolean restrictToOrigin;
    private final @Nullable String origin;

    private RequestContext (long documentGeneration, boolean restrictToOrigin, @Nullable String origin) {
      this.documentGeneration = documentGeneration;
      this.restrictToOrigin = restrictToOrigin;
      this.origin = origin;
    }
  }

  private RequestContext createRequestContext () {
    return new RequestContext(documentGeneration, restrictBridgeToOrigin, trustedOrigin);
  }

  private boolean isRequestContextCurrent (RequestContext request) {
    return request != null
      && !isDestroyed()
      && webView != null
      && request.documentGeneration == documentGeneration
      && request.restrictToOrigin == restrictBridgeToOrigin
      && (!request.restrictToOrigin
        || !StringUtils.isEmpty(request.origin)
        && TextUtils.equals(request.origin, trustedOrigin)
        && TextUtils.equals(request.origin, getOriginHost()));
  }

  private boolean isTrustedDocumentCurrent () {
    return !restrictBridgeToOrigin
      || !StringUtils.isEmpty(trustedOrigin) && TextUtils.equals(trustedOrigin, getOriginHost());
  }

  private @Nullable String getOriginHost () {
    return webView != null ? getOriginHost(webView.getUrl()) : null;
  }

  private static @Nullable String getOriginHost (@Nullable String url) {
    if (StringUtils.isEmpty(url)) {
      return null;
    }
    Uri uri = Uri.parse(url);
    String scheme = uri.getScheme();
    String host = uri.getHost();
    int port = uri.getPort();
    if (scheme == null || host == null) {
      return null;
    }
    StringBuilder origin = new StringBuilder(scheme).append("://").append(host);
    if (port != -1 && !(
      scheme.equalsIgnoreCase("http") && port == 80 ||
      scheme.equalsIgnoreCase("https") && port == 443
    )) {
      origin.append(':').append(port);
    }
    return origin.toString();
  }

  public void onWebAppEvent (RequestContext request, String eventType, @Nullable JSONObject data) {
    switch (eventType) {
      case "web_app_ready":
        hideProgress();
        sendThemeChanged();
        sendViewportChanged();
        sendSafeAreaChanged();
        break;
      case "web_app_close":
        closeWebApp();
        break;
      case "web_app_data_send":
        if (data != null) {
          onWebAppDataSend(data.optString("data", ""));
        }
        break;
      case "web_app_expand":
        onExpandRequested();
        sendViewportChanged();
        break;
      case "web_app_request_viewport":
        sendViewportChanged();
        break;
      case "web_app_request_theme":
        sendThemeChanged();
        break;
      case "web_app_request_safe_area":
      case "web_app_request_content_safe_area":
        sendSafeAreaChanged();
        break;
      case "web_app_open_link":
        if (data != null && consumeUserGesture()) {
          onOpenLink(data.optString("url", null), data.optBoolean("try_instant_view", false));
        }
        break;
      case "web_app_open_tg_link":
        if (data != null && consumeUserGesture()) {
          onOpenTgLink(data.optString("path_full", null));
        }
        break;
      case "web_app_open_invoice":
        if (data != null && !invoiceOpen && consumeUserGesture()) {
          onOpenInvoice(request, data.optString("slug", ""));
        }
        break;
      case "web_app_setup_main_button":
        if (data != null) {
          mainButton.apply(data, Theme.getColor(ColorId.textLink), Color.WHITE);
          updateBottomBar();
        }
        break;
      case "web_app_setup_secondary_button":
        if (data != null) {
          secondaryButtonPosition = data.optString("position", secondaryButtonPosition);
          secondaryButton.apply(data, Theme.fillingColor(), Theme.getColor(ColorId.textLink));
          updateBottomBar();
        }
        break;
      case "web_app_setup_back_button":
        backButtonVisible = data != null && data.optBoolean("is_visible", false);
        closeButton.setImageResource(backButtonVisible ? R.drawable.baseline_arrow_back_24 : R.drawable.baseline_close_24);
        fullscreenCloseButton.setImageResource(backButtonVisible ? R.drawable.baseline_arrow_back_24 : R.drawable.baseline_close_24);
        break;
      case "web_app_setup_settings_button":
        settingsButtonVisible = data != null && data.optBoolean("is_visible", false);
        break;
      case "web_app_setup_closing_behavior":
        needCloseConfirmation = data != null && data.optBoolean("need_confirmation", false);
        break;
      case "web_app_setup_swipe_behavior":
      case "web_app_allow_scroll":
        break;
      case "web_app_set_header_color":
        onSetHeaderColor(data);
        break;
      case "web_app_set_background_color":
        onSetBackgroundColor(data);
        break;
      case "web_app_set_bottom_bar_color":
        onSetBottomBarColor(data);
        break;
      case "web_app_request_fullscreen":
        setFullscreen(true);
        break;
      case "web_app_exit_fullscreen":
        setFullscreen(false);
        break;
      case "web_app_toggle_orientation_lock":
        setOrientationLocked(data != null && data.optBoolean("locked", false));
        break;
      case "web_app_open_popup":
        onOpenPopup(request, data);
        break;
      case "web_app_open_scan_qr_popup":
        onOpenScanQrPopup(request, data != null ? data.optString("text", null) : null);
        break;
      case "web_app_close_scan_qr_popup":
        context().forceCloseCamera();
        break;
      case "web_app_read_text_from_clipboard":
        onReadClipboard(request, data != null ? data.optString("req_id", "") : "");
        break;
      case "web_app_request_write_access":
        onRequestWriteAccess(request);
        break;
      case "web_app_request_phone":
        onRequestPhone(request);
        break;
      case "web_app_invoke_custom_method":
        onInvokeCustomMethod(request, data);
        break;
      case "web_app_trigger_haptic_feedback":
        WebAppHaptics.perform(webView, data);
        break;
      case "web_app_switch_inline_query":
        onSwitchInlineQuery(data);
        break;
      case "web_app_biometry_get_info":
        sendBiometryInfo(request);
        break;
      case "web_app_biometry_request_access":
        onBiometryRequestAccess(request, data != null ? data.optString("reason", null) : null);
        break;
      case "web_app_biometry_request_auth":
        onBiometryRequestAuth(request, data != null ? data.optString("reason", null) : null);
        break;
      case "web_app_biometry_update_token":
        onBiometryUpdateToken(request, data);
        break;
      case "web_app_biometry_open_settings":
        showPermissionsMenu();
        break;
      case "web_app_check_location":
        sendLocationChecked(request);
        break;
      case "web_app_request_location":
        onRequestLocation(request);
        break;
      case "web_app_open_location_settings":
        showPermissionsMenu();
        break;
      case "web_app_add_to_home_screen":
        if (consumeUserGesture()) {
          addToHomeScreen(request);
        }
        break;
      case "web_app_check_home_screen":
        checkHomeScreen(request);
        break;
      case "web_app_start_accelerometer":
        sensors.startAccelerometer(data);
        break;
      case "web_app_stop_accelerometer":
        sensors.stopAccelerometer(true);
        break;
      case "web_app_start_gyroscope":
        sensors.startGyroscope(data);
        break;
      case "web_app_stop_gyroscope":
        sensors.stopGyroscope(true);
        break;
      case "web_app_start_device_orientation":
        sensors.startDeviceOrientation(data);
        break;
      case "web_app_stop_device_orientation":
        sensors.stopDeviceOrientation(true);
        break;
      case "web_app_device_storage_save_key":
      case "web_app_device_storage_get_key":
      case "web_app_device_storage_clear":
        onDeviceStorage(request, eventType, data);
        break;
      case "web_app_secure_storage_save_key":
      case "web_app_secure_storage_get_key":
      case "web_app_secure_storage_restore_key":
      case "web_app_secure_storage_clear":
        onSecureStorage(request, eventType, data);
        break;
      case "web_app_request_emoji_status_access":
        onRequestEmojiStatusAccess(request);
        break;
      case "web_app_set_emoji_status":
        onSetEmojiStatus(request, data);
        break;
      case "web_app_send_prepared_message":
        onSendPreparedMessage(request, data != null ? data.optString("id", "") : "");
        break;
      case "web_app_request_file_download":
        onRequestFileDownload(request, data);
        break;
      case "web_app_hide_keyboard":
        Keyboard.hide(webView);
        break;
      case "web_app_verify_age":
        onVerifyAge(data);
        break;
      case "web_app_request_chat":
        onRequestChat(request, data);
        break;
      case "oauth_request":
        onOauthRequest(request, data);
        break;
      default:
        break;
    }
  }

  private void onWebAppDataSend (String data) {
    Args args = getArgumentsStrict();
    if (args.keyboardButtonText != null) {
      tdlib.client().send(new TdApi.SendWebAppData(args.botUserId, args.keyboardButtonText, data), tdlib.okHandler());
      closeWebApp();
    }
  }

  private void onOpenLink (@Nullable String url, boolean tryInstantView) {
    if (StringUtils.isEmpty(url)) {
      return;
    }
    Uri uri = Uri.parse(url.trim());
    String scheme = uri.getScheme();
    if (scheme != null ? !OPEN_LINK_SCHEMES.contains(scheme.toLowerCase()) : false) {
      return;
    }
    TdlibUi.UrlOpenParameters parameters = new TdlibUi.UrlOpenParameters();
    if (!tryInstantView) {
      parameters.disableInstantView();
    }
    tdlib.ui().openUrl(this, url, parameters);
  }

  private void openExternalUrl (String url) {
    tdlib.ui().openUrl(this, url, new TdlibUi.UrlOpenParameters().disableInstantView());
  }

  private void onOpenTgLink (@Nullable String path) {
    if (StringUtils.isEmpty(path)) {
      return;
    }
    String normalizedPath = path.startsWith("/") ? path : "/" + path;
    Uri uri = new Uri.Builder().scheme("https").authority(TELEGRAM_LINK_HOST).encodedPath(normalizedPath).build();
    if (!TELEGRAM_LINK_HOST.equals(uri.getHost())) {
      return;
    }
    minimize();
    tdlib.ui().openUrl(this, uri.toString(), null);
  }


  private boolean isBottomBarVisible () {
    return mainButton.isShown || secondaryButton.isShown;
  }

  private boolean bottomBarShown;

  private void updateBottomBar () {
    boolean vertical = "top".equals(secondaryButtonPosition) || "bottom".equals(secondaryButtonPosition);
    boolean secondaryFirst = "left".equals(secondaryButtonPosition) || "top".equals(secondaryButtonPosition);
    BottomButton first = secondaryFirst ? secondaryButton : mainButton;
    BottomButton second = secondaryFirst ? mainButton : secondaryButton;
    boolean both = mainButton.isShown && secondaryButton.isShown;
    bottomBar.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
    if (bottomBar.getChildAt(0) != first || bottomBar.getChildCount() != 2) {
      bottomBar.removeAllViews();
      bottomBar.addView(first);
      bottomBar.addView(second);
    }
    for (BottomButton button : new BottomButton[] {first, second}) {
      LinearLayout.LayoutParams params = vertical ?
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(48f)) :
        new LinearLayout.LayoutParams(0, Screen.dp(48f), 1f);
      if (both && button == second) {
        if (vertical) {
          params.topMargin = Screen.dp(8f);
        } else {
          params.leftMargin = Screen.dp(8f);
        }
      }
      button.setLayoutParams(params);
      button.setVisibility(button.isShown ? View.VISIBLE : View.GONE);
    }
    boolean visible = isBottomBarVisible();
    int barHeight = visible ? Screen.dp(vertical && both ? 48f * 2 + 8f * 3 : 48f + 8f * 2) + bottomInset : 0;
    bottomBar.setPadding(Screen.dp(12f), Screen.dp(8f), Screen.dp(12f), Screen.dp(8f) + (visible ? bottomInset : 0));
    FrameLayoutFix.LayoutParams params = (FrameLayoutFix.LayoutParams) webView.getLayoutParams();
    if (visible != bottomBarShown) {
      bottomBarShown = visible;
      bottomBar.animate().cancel();
      if (visible) {
        bottomBar.setVisibility(View.VISIBLE);
        bottomBar.setTranslationY(barHeight);
        bottomBar.animate().translationY(0f).setDuration(ANIMATION_DURATION).setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR).start();
        setWebViewBottomMargin(params, barHeight);
      } else {
        bottomBar.animate().translationY(bottomBar.getHeight()).setDuration(ANIMATION_DURATION).setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR).withEndAction(() -> {
          if (!bottomBarShown) {
            bottomBar.setVisibility(View.GONE);
            setWebViewBottomMargin((FrameLayoutFix.LayoutParams) webView.getLayoutParams(), 0);
          }
        }).start();
      }
    } else if (visible) {
      setWebViewBottomMargin(params, barHeight);
    }
    sendSafeAreaChanged();
  }

  private void setWebViewBottomMargin (FrameLayoutFix.LayoutParams params, int margin) {
    if (webView != null && params.bottomMargin != margin) {
      params.bottomMargin = margin;
      webView.setLayoutParams(params);
    }
  }


  private void setFullscreen (boolean fullscreen) {
    if (isFullscreen == fullscreen) {
      notifyEvent("fullscreen_failed", json("error", fullscreen ? "ALREADY_FULLSCREEN" : "UNSUPPORTED"));
      return;
    }
    isFullscreen = fullscreen;
    fadeView(topBar, !fullscreen);
    fadeView(fullscreenControls, fullscreen);
    updateStatusBar();
    FrameLayoutFix.LayoutParams params = (FrameLayoutFix.LayoutParams) webView.getLayoutParams();
    params.topMargin = fullscreen ? 0 : getTopBarHeight();
    webView.setLayoutParams(params);
    notifyEvent("fullscreen_changed", json("is_fullscreen", fullscreen));
    sendSafeAreaChanged();
  }

  private static void fadeView (View view, boolean visible) {
    view.animate().cancel();
    if (visible) {
      view.setVisibility(View.VISIBLE);
      view.animate().alpha(1f).setDuration(ANIMATION_DURATION).start();
    } else {
      view.animate().alpha(0f).setDuration(ANIMATION_DURATION).withEndAction(() -> view.setVisibility(View.GONE)).start();
    }
  }

  private void setOrientationLocked (boolean locked) {
    if (isOrientationLocked != locked) {
      isOrientationLocked = locked;
      context().setOrientationLockFlagEnabled(BaseActivity.ORIENTATION_FLAG_WEB_APP, locked);
    }
  }


  private void showDialog (CharSequence title, CharSequence message, String positive, @Nullable String negative, boolean isDestructive, RunnableBool callback) {
    boolean[] resolved = {false};
    AlertDialog.Builder b = new AlertDialog.Builder(context(), Theme.dialogTheme());
    b.setTitle(title);
    b.setMessage(message);
    b.setPositiveButton(positive, (dialog, which) -> {
      resolved[0] = true;
      callback.runWithBool(true);
    });
    if (negative != null) {
      b.setNegativeButton(negative, (dialog, which) -> dialog.dismiss());
    }
    b.setOnDismissListener(dialog -> {
      if (!resolved[0]) {
        resolved[0] = true;
        callback.runWithBool(false);
      }
    });
    AlertDialog dialog = showAlert(b);
    if (isDestructive && dialog != null) {
      dialog.getButton(DialogInterface.BUTTON_POSITIVE).setTextColor(Theme.getColor(ColorId.textNegative));
    }
  }

  private void onOpenPopup (RequestContext request, @Nullable JSONObject data) {
    if (data == null || popupOpen || !consumeUserGesture()) {
      return;
    }
    JSONArray buttons = data.optJSONArray("buttons");
    if (buttons == null || buttons.length() == 0 || buttons.length() > 3) {
      notifyEvent(request, "popup_closed", "{}");
      return;
    }
    String title = data.optString("title", "");
    String[] resolvedId = {null};
    boolean[] closed = {false};
    AlertDialog.Builder b = new AlertDialog.Builder(context(), Theme.dialogTheme());
    b.setTitle(StringUtils.isEmpty(title) ? getArgumentsStrict().botName : title);
    b.setMessage(data.optString("message", ""));
    int[] whichSlots;
    switch (buttons.length()) {
      case 1: whichSlots = new int[] {DialogInterface.BUTTON_POSITIVE}; break;
      case 2: whichSlots = new int[] {DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_POSITIVE}; break;
      default: whichSlots = new int[] {DialogInterface.BUTTON_NEUTRAL, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_POSITIVE}; break;
    }
    List<Integer> destructiveSlots = new ArrayList<>();
    for (int i = 0; i < buttons.length(); i++) {
      JSONObject button = buttons.optJSONObject(i);
      if (button == null) {
        continue;
      }
      String id = button.optString("id", "");
      String type = button.optString("type", "default");
      String text;
      switch (type) {
        case "ok": text = Lang.getString(R.string.OK); break;
        case "close": text = Lang.getString(R.string.WebAppClose); break;
        case "cancel": text = Lang.getString(R.string.Cancel); break;
        default: text = button.optString("text", ""); break;
      }
      if ("destructive".equals(type)) {
        destructiveSlots.add(whichSlots[i]);
      }
      DialogInterface.OnClickListener listener = (dialog, which) -> resolvedId[0] = id;
      switch (whichSlots[i]) {
        case DialogInterface.BUTTON_POSITIVE: b.setPositiveButton(text, listener); break;
        case DialogInterface.BUTTON_NEGATIVE: b.setNegativeButton(text, listener); break;
        default: b.setNeutralButton(text, listener); break;
      }
    }
    b.setOnDismissListener(dialog -> {
      popupOpen = false;
      if (!closed[0]) {
        closed[0] = true;
        notifyEvent(request, "popup_closed", resolvedId[0] != null ? json("button_id", resolvedId[0]) : "{}");
      }
    });
    popupOpen = true;
    AlertDialog dialog = showAlert(b);
    if (dialog == null) {
      popupOpen = false;
    } else {
      for (int slot : destructiveSlots) {
        TextView button = dialog.getButton(slot);
        if (button != null) {
          button.setTextColor(Theme.getColor(ColorId.textNegative));
        }
      }
    }
  }


  private void onOpenScanQrPopup (RequestContext request, @Nullable String text) {
    Keyboard.hide(webView);
    openInAppCamera(new CameraOpenOptions()
      .mode(CameraController.MODE_QR)
      .allowSystem(false)
      .ignoreAnchor(true)
      .qrModeSubtitleText(text)
      .qrAcceptAnyData(true)
      .qrCodeListener(qrCode -> notifyEvent(request, "qr_text_received", json("data", qrCode)))
      .closeListener(() -> notifyEvent(request, "scan_qr_popup_closed", (String) null))
    );
  }

  private void onReadClipboard (RequestContext request, String reqId) {
    if (!consumeUserGesture()) {
      notifyEvent(request, "clipboard_text_received", json("req_id", reqId));
      return;
    }
    String text = "";
    try {
      ClipboardManager clipboard = (ClipboardManager) context().getSystemService(Context.CLIPBOARD_SERVICE);
      if (clipboard != null && clipboard.hasPrimaryClip()) {
        ClipData clip = clipboard.getPrimaryClip();
        if (clip != null && clip.getItemCount() > 0) {
          CharSequence value = clip.getItemAt(0).coerceToText(context());
          text = value != null ? value.toString() : null;
        }
      }
    } catch (Throwable ignored) { }
    notifyEvent(request, "clipboard_text_received", json("req_id", reqId, "data", text));
  }


  private void onRequestWriteAccess (RequestContext request) {
    long botUserId = getArgumentsStrict().botUserId;
    tdlib.send(new TdApi.CanBotSendMessages(botUserId), (ok, error) -> runOnUiThreadOptional(() -> {
      if (error == null) {
        notifyEvent(request, "write_access_requested", json("status", "allowed"));
        return;
      }
      showDialog(getArgumentsStrict().botName, Lang.getString(R.string.WebAppWriteAccess, getArgumentsStrict().botName), Lang.getString(R.string.Allow), Lang.getString(R.string.WebAppDontAllow), false, allowed -> {
        if (!allowed) {
          notifyEvent(request, "write_access_requested", json("status", "cancelled"));
          return;
        }
        tdlib.send(new TdApi.AllowBotToSendMessages(botUserId), (result, allowError) -> runOnUiThreadOptional(() -> {
          if (allowError != null) {
            UI.showError(allowError);
          }
          notifyEvent(request, "write_access_requested", json("status", allowError == null ? "allowed" : "cancelled"));
        }));
      });
    }));
  }

  private void onRequestPhone (RequestContext request) {
    Args args = getArgumentsStrict();
    showDialog(args.botName, Lang.getString(R.string.WebAppSharePhone, args.botName), Lang.getString(R.string.WebAppSharePhoneButton), Lang.getString(R.string.Cancel), false, confirmed -> {
      TdApi.User me = tdlib.myUser();
      if (!confirmed || me == null) {
        notifyEvent(request, "phone_requested", json("status", "cancelled"));
        return;
      }
      TdApi.InputMessageContact contact = new TdApi.InputMessageContact(new TdApi.Contact(me.phoneNumber, me.firstName, me.lastName, "", me.id));
      tdlib.send(new TdApi.SendMessage(ChatId.fromUserId(args.botUserId), null, null, null, null, contact), (message, error) -> runOnUiThreadOptional(() -> {
        if (error != null) {
          UI.showError(error);
        }
        notifyEvent(request, "phone_requested", json("status", error == null ? "sent" : "cancelled"));
      }));
    });
  }

  private void onInvokeCustomMethod (RequestContext request, @Nullable JSONObject data) {
    if (data == null) {
      return;
    }
    String reqId = data.optString("req_id", "");
    String method = data.optString("method", "");
    Object params = data.opt("params");
    String parameters = params != null && params != JSONObject.NULL ? params.toString() : "{}";
    tdlib.send(new TdApi.SendWebAppCustomRequest(getArgumentsStrict().botUserId, method, parameters), (result, error) -> runOnUiThreadOptional(() -> {
      if (error != null) {
        notifyEvent(request, "custom_method_invoked", json("req_id", reqId, "error", error.message));
        return;
      }
      Object value;
      try {
        value = new JSONTokener(result.result).nextValue();
      } catch (Throwable t) {
        value = result.result;
      }
      notifyEvent(request, "custom_method_invoked", json("req_id", reqId, "result", value));
    }));
  }

  private void onSwitchInlineQuery (@Nullable JSONObject data) {
    if (data == null) {
      return;
    }
    Args args = getArgumentsStrict();
    TdApi.User bot = tdlib.cache().user(args.botUserId);
    if (bot == null || !Td.hasUsername(bot)) {
      return;
    }
    String query = data.optString("query", "");
    JSONArray chatTypes = data.optJSONArray("chat_types");
    boolean currentChat = chatTypes == null || chatTypes.length() == 0;
    closeWebApp();
    ViewController<?> current = context().navigation().getCurrentStackItem();
    if (current == null) {
      return;
    }
    if (currentChat && current instanceof MessagesController && ((MessagesController) current).getChatId() == args.chatId) {
      ((MessagesController) current).switchInline(args.botUserId, new TdApi.InlineKeyboardButtonTypeSwitchInline(query, new TdApi.TargetChatCurrent()));
    } else {
      tdlib.ui().switchInline(current, Td.primaryUsername(bot), query, true);
    }
  }

  private void onVerifyAge (@Nullable JSONObject data) {
    RunnableBool callback = getArgumentsStrict().ageVerificationCallback;
    if (callback == null) {
      return;
    }
    if (data == null || !data.has("passed") || !data.has("age")) {
      Log.e("web_app_verify_age: malformed payload %s", data);
      return;
    }
    double age = data.optDouble("age", Double.NaN);
    TdApi.AgeVerificationParameters parameters = tdlib.ageVerificationParameters();
    boolean passed = !Double.isNaN(age) && parameters != null ? age >= parameters.minAge : data.optBoolean("passed");
    closeWebApp();
    callback.runWithBool(passed);
  }

  private void onRequestChat (RequestContext request, @Nullable JSONObject data) {
    String reqId = data != null ? data.optString("req_id", "") : "";
    if (reqId.isEmpty()) {
      Log.e("web_app_request_chat: missing req_id");
      return;
    }
    WebAppCreateBot.show(this, getArgumentsStrict().botUserId, new WebAppCreateBot.Callback() {
      @Override
      public void onCreated (TdApi.User bot) {
        notifyEvent(request, "requested_chat_sent", json("req_id", reqId));
        closeWebApp();
        ViewController<?> current = context().navigation().getCurrentStackItem();
        if (current != null) {
          tdlib.ui().openPrivateChat(current, bot.id, null);
        }
        UI.showToast(Lang.getStringBold(R.string.WebAppCreateBotCreated, TD.getUserName(bot)), android.widget.Toast.LENGTH_SHORT);
      }

      @Override
      public void onFailed () {
        notifyEvent(request, "requested_chat_failed", json("req_id", reqId));
      }
    });
  }

  private void onOauthRequest (RequestContext request, @Nullable JSONObject data) {
    String origin = getOriginHost();
    if (StringUtils.isEmpty(origin)) {
      return;
    }
    notifyEvent(request, "oauth_supported", json("version", OAUTH_VERSION));
    String url = data != null ? data.optString("url", "") : "";
    if (url.isEmpty()) {
      return;
    }
    WebAppOauth.start(this, url, origin, new WebAppOauth.Callback() {
      @Override
      public void onConfirmed (@Nullable String resultUrl) {
        notifyEvent(request, "oauth_result_confirmed", json("result_url", resultUrl));
      }

      @Override
      public void onFailed () {
        notifyEvent(request, "oauth_result_failed", "{}");
      }
    });
  }

  private void onOpenInvoice (RequestContext request, String slug) {
    invoiceOpen = true;
    TdApi.InputInvoice invoice = new TdApi.InputInvoiceName(slug);
    tdlib.send(new TdApi.GetPaymentForm(invoice, TdlibUi.newWebAppThemeParameters()), (form, error) -> runOnUiThreadOptional(() -> {
      if (error != null) {
        UI.showError(error);
        finishInvoice(request, slug, "failed");
        return;
      }
      if (form.type.getConstructor() != TdApi.PaymentFormTypeStars.CONSTRUCTOR) {
        UI.showToast(R.string.WebAppPaymentUnsupported, android.widget.Toast.LENGTH_SHORT);
        finishInvoice(request, slug, "failed");
        return;
      }
      long starCount = ((TdApi.PaymentFormTypeStars) form.type).starCount;
      String title = form.productInfo != null ? form.productInfo.title : "";
      showDialog(title, Lang.getString(R.string.WebAppPayStars, starCount, title), Lang.getString(R.string.WebAppPay), Lang.getString(R.string.Cancel), false, confirmed -> {
        if (!confirmed) {
          finishInvoice(request, slug, "cancelled");
          return;
        }
        tdlib.send(new TdApi.SendPaymentForm(invoice, form.id, "", "", null, 0), (result, payError) -> runOnUiThreadOptional(() -> {
          if (payError != null) {
            UI.showError(payError);
          }
          finishInvoice(request, slug, payError == null ? "paid" : "failed");
        }));
      });
    }));
  }

  private void finishInvoice (RequestContext request, String slug, String status) {
    invoiceOpen = false;
    notifyEvent(request, "invoice_closed", json("slug", slug, "status", status));
  }


  private void onRequestEmojiStatusAccess (RequestContext request) {
    Args args = getArgumentsStrict();
    tdlib.cache().userFull(args.botUserId, userFull -> runOnUiThreadOptional(() -> {
      if (userFull != null && userFull.botInfo != null && userFull.botInfo.canManageEmojiStatus) {
        notifyEvent(request, "emoji_status_access_requested", json("status", "allowed"));
        return;
      }
      showDialog(args.botName, Lang.getString(R.string.WebAppEmojiStatusAccess, args.botName), Lang.getString(R.string.Allow), Lang.getString(R.string.WebAppDontAllow), false, allowed -> {
        if (!allowed) {
          notifyEvent(request, "emoji_status_access_requested", json("status", "cancelled"));
          return;
        }
        tdlib.send(new TdApi.ToggleBotCanManageEmojiStatus(args.botUserId, true), (ok, error) -> runOnUiThreadOptional(() -> {
          if (error != null) {
            UI.showError(error);
          }
          notifyEvent(request, "emoji_status_access_requested", json("status", error == null ? "allowed" : "cancelled"));
        }));
      });
    }));
  }

  private void onSetEmojiStatus (RequestContext request, @Nullable JSONObject data) {
    if (data == null) {
      return;
    }
    long customEmojiId = StringUtils.parseLong(data.optString("custom_emoji_id", ""));
    long duration = data.optLong("duration", 0);
    if (customEmojiId == 0) {
      notifyEvent(request, "emoji_status_failed", json("error", "SUGGESTED_EMOJI_INVALID"));
      return;
    }
    if (duration < 0) {
      notifyEvent(request, "emoji_status_failed", json("error", "DURATION_INVALID"));
      return;
    }
    Args args = getArgumentsStrict();
    showDialog(args.botName, Lang.getString(R.string.WebAppSetEmojiStatus, args.botName), Lang.getString(R.string.WebAppSetEmojiStatusButton), Lang.getString(R.string.Cancel), false, confirmed -> {
      if (!confirmed) {
        notifyEvent(request, "emoji_status_failed", json("error", "USER_DECLINED"));
        return;
      }
      int expirationDate = duration > 0 ? (int) (tdlib.currentTime(java.util.concurrent.TimeUnit.SECONDS) + duration) : 0;
      tdlib.send(new TdApi.SetEmojiStatus(new TdApi.EmojiStatus(new TdApi.EmojiStatusTypeCustomEmoji(customEmojiId), expirationDate)), (ok, error) -> runOnUiThreadOptional(() -> {
        if (error != null) {
          UI.showError(error);
          notifyEvent(request, "emoji_status_failed", json("error", "SERVER_ERROR"));
        } else {
          notifyEvent(request, "emoji_status_set", (String) null);
        }
      }));
    });
  }


  private static @Nullable String inlineResultId (TdApi.InlineQueryResult result) {
    try {
      return (String) result.getClass().getField("id").get(result);
    } catch (Throwable t) {
      return null;
    }
  }

  private static boolean isChatTypeAllowed (Tdlib tdlib, long chatId, TdApi.TargetChatTypes types) {
    if (tdlib.isBotChat(chatId)) {
      return types.allowBotChats;
    }
    if (tdlib.isUserChat(chatId)) {
      return types.allowUserChats;
    }
    if (tdlib.isChannel(chatId)) {
      return types.allowChannelChats;
    }
    return types.allowGroupChats;
  }

  private void onSendPreparedMessage (RequestContext request, String preparedMessageId) {
    tdlib.send(new TdApi.GetPreparedInlineMessage(getArgumentsStrict().botUserId, preparedMessageId), (prepared, error) -> runOnUiThreadOptional(() -> {
      String resultId = prepared != null ? inlineResultId(prepared.result) : null;
      if (error != null || resultId == null) {
        if (error != null) {
          UI.showError(error);
        }
        notifyEvent(request, "prepared_message_failed", json("error", "MESSAGE_EXPIRED"));
        return;
      }
      boolean[] sent = {false};
      ShareController c = new ShareController(context(), tdlib);
      c.setArguments(new ShareController.Args(new ShareController.ShareProviderDelegate() {
        @Override
        public void generateFunctionsForChat (long chatId, TdApi.Chat chat, TdApi.MessageSendOptions sendOptions, ArrayList<TdApi.Function<?>> functions) {
          functions.add(new TdApi.SendInlineQueryResultMessage(chatId, null, null, sendOptions, prepared.inlineQueryId, resultId, false));
        }

        @Override
        public CharSequence generateErrorMessageForChat (long chatId) {
          return isChatTypeAllowed(tdlib, chatId, prepared.chatTypes) ? null : Lang.getString(R.string.WebAppChatTypeNotAllowed);
        }
      }).setAfter(() -> {
        if (!sent[0]) {
          sent[0] = true;
          notifyEvent(request, "prepared_message_sent", (String) null);
        }
      }));
      c.addDestroyListener(() -> UI.post(() -> {
        if (!sent[0]) {
          sent[0] = true;
          notifyEvent(request, "prepared_message_failed", json("error", "USER_DECLINED"));
        }
      }));
      c.show();
    }));
  }


  private void onRequestFileDownload (RequestContext request, @Nullable JSONObject data) {
    if (data == null) {
      return;
    }
    String url = data.optString("url", "");
    String fileName = data.optString("file_name", "").replace('/', '_').replace('\\', '_');
    Args args = getArgumentsStrict();
    tdlib.send(new TdApi.CheckWebAppFileDownload(args.botUserId, fileName, url), (ok, error) -> runOnUiThreadOptional(() -> {
      if (error != null || StringUtils.isEmpty(fileName)) {
        if (error != null) {
          UI.showError(error);
        }
        notifyEvent(request, "file_download_requested", json("status", "cancelled"));
        return;
      }
      showDialog(args.botName, Lang.getString(R.string.WebAppDownloadFile, args.botName, fileName), Lang.getString(R.string.WebAppDownload), Lang.getString(R.string.Cancel), false, confirmed -> {
        if (!confirmed) {
          notifyEvent(request, "file_download_requested", json("status", "cancelled"));
          return;
        }
        try {
          DownloadManager manager = (DownloadManager) context().getSystemService(Context.DOWNLOAD_SERVICE);
          DownloadManager.Request downloadRequest = new DownloadManager.Request(Uri.parse(url))
            .setTitle(fileName)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
          manager.enqueue(downloadRequest);
          notifyEvent(request, "file_download_requested", json("status", "downloading"));
        } catch (Throwable t) {
          notifyEvent(request, "file_download_requested", json("status", "cancelled"));
        }
      });
    }));
  }


  private String shortcutId () {
    return "web_app_" + tdlib.myUserId() + "_" + getArgumentsStrict().botUserId;
  }

  private @Nullable String botUsername () {
    TdApi.User bot = tdlib.cache().user(getArgumentsStrict().botUserId);
    return bot != null && Td.hasUsername(bot) ? Td.primaryUsername(bot) : null;
  }

  private void addToHomeScreen (RequestContext request) {
    Context context = context();
    String username = botUsername();
    if (username == null || !ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
      notifyEvent(request, "home_screen_failed", json("error", "UNSUPPORTED"));
      return;
    }
    if (isShortcutAdded()) {
      notifyEvent(request, "home_screen_added", (String) null);
      return;
    }
    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + username + "?startapp"));
    intent.setPackage(context.getPackageName());
    ShortcutInfoCompat shortcut = new ShortcutInfoCompat.Builder(context, shortcutId())
      .setShortLabel(getArgumentsStrict().botName)
      .setIcon(botIcon())
      .setIntent(intent)
      .build();
    String action = context.getPackageName() + ".WEB_APP_SHORTCUT_ADDED." + shortcutId();
    unregisterShortcutReceiver();
    shortcutReceiver = new BroadcastReceiver() {
      @Override
      public void onReceive (Context receiverContext, Intent receivedIntent) {
        unregisterShortcutReceiver();
        onHomeScreenAdded(request);
      }
    };
    ContextCompat.registerReceiver(context, shortcutReceiver, new IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED);
    PendingIntent callback = PendingIntent.getBroadcast(context, 0, new Intent(action).setPackage(context.getPackageName()), Intents.mutabilityFlags(false));
    if (!ShortcutManagerCompat.requestPinShortcut(context, shortcut, callback.getIntentSender())) {
      unregisterShortcutReceiver();
      notifyEvent(request, "home_screen_failed", json("error", "UNSUPPORTED"));
    }
  }

  private void onHomeScreenAdded (RequestContext request) {
    UI.showToast(Lang.getString(R.string.WebAppAddedToHomeScreen, getArgumentsStrict().botName), android.widget.Toast.LENGTH_SHORT);
    notifyEvent(request, "home_screen_added", (String) null);
  }

  private void unregisterShortcutReceiver () {
    if (shortcutReceiver != null) {
      try {
        context().unregisterReceiver(shortcutReceiver);
      } catch (IllegalArgumentException e) {
        Log.e(e);
      }
      shortcutReceiver = null;
    }
  }

  private boolean isShortcutAdded () {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      return false;
    }
    ShortcutManager manager = context().getSystemService(ShortcutManager.class);
    if (manager == null) {
      return false;
    }
    String id = shortcutId();
    for (ShortcutInfo info : manager.getPinnedShortcuts()) {
      if (id.equals(info.getId())) {
        return true;
      }
    }
    return false;
  }

  private IconCompat botIcon () {
    TdApi.User bot = tdlib.cache().user(getArgumentsStrict().botUserId);
    if (bot != null && bot.profilePhoto != null && TD.isFileLoaded(bot.profilePhoto.small)) {
      Bitmap source = BitmapFactory.decodeFile(bot.profilePhoto.small.local.path);
      if (source != null) {
        int size = Math.min(source.getWidth(), source.getHeight());
        Bitmap circle = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setShader(new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(circle).drawCircle(size / 2f, size / 2f, size / 2f, paint);
        return IconCompat.createWithBitmap(circle);
      }
    }
    return IconCompat.createWithResource(context(), R.mipmap.app_launcher);
  }

  private void checkHomeScreen (RequestContext request) {
    if (botUsername() == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      notifyEvent(request, "home_screen_checked", json("status", "unsupported"));
      return;
    }
    notifyEvent(request, "home_screen_checked", json("status", isShortcutAdded() ? "added" : "missed"));
  }


  private void requestAccess (String key, CharSequence message, String[] androidPermissions, RunnableBool callback) {
    switch (storage.getAccess(key)) {
      case WebAppStorage.Access.DENIED:
        callback.runWithBool(false);
        break;
      case WebAppStorage.Access.GRANTED:
        requestAndroidPermissions(androidPermissions, callback);
        break;
      default:
        showDialog(getArgumentsStrict().botName, message, Lang.getString(R.string.Allow), Lang.getString(R.string.WebAppDontAllow), false, allowed -> {
          storage.setAccess(key, allowed ? WebAppStorage.Access.GRANTED : WebAppStorage.Access.DENIED);
          if (allowed) {
            requestAndroidPermissions(androidPermissions, callback);
          } else {
            callback.runWithBool(false);
          }
        });
        break;
    }
  }

  private void requestAndroidPermissions (String[] permissions, RunnableBool callback) {
    if (permissions.length == 0 || !context().permissions().requestPermissions(callback, permissions)) {
      callback.runWithBool(true);
    }
  }

  private boolean hasAndroidPermissions (String... permissions) {
    for (String permission : permissions) {
      if (!context().permissions().checkPermission(permission)) {
        return false;
      }
    }
    return true;
  }

  private void onWebPermissionRequest (PermissionRequest request) {
    if (!TextUtils.equals(trustedOrigin, getOriginHost(request.getOrigin().toString()))) {
      request.deny();
      return;
    }
    List<String> granted = new ArrayList<>();
    boolean needCamera = false, needMicrophone = false;
    for (String resource : request.getResources()) {
      switch (resource) {
        case PermissionRequest.RESOURCE_VIDEO_CAPTURE:
          needCamera = true;
          break;
        case PermissionRequest.RESOURCE_AUDIO_CAPTURE:
          needMicrophone = true;
          break;
        case PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID:
          granted.add(resource);
          break;
      }
    }
    String botName = getArgumentsStrict().botName;
    boolean finalNeedMicrophone = needMicrophone;
    RunnableBool afterCamera = cameraGranted -> {
      if (cameraGranted) {
        granted.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE);
      }
      if (!finalNeedMicrophone) {
        resolvePermissionRequest(request, granted);
        return;
      }
      requestAccess(WebAppStorage.PERMISSION_MICROPHONE, Lang.getString(R.string.WebAppPermissionMicrophone, botName), new String[] {Manifest.permission.RECORD_AUDIO}, micGranted -> {
        if (micGranted) {
          granted.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
        }
        resolvePermissionRequest(request, granted);
      });
    };
    if (needCamera) {
      requestAccess(WebAppStorage.PERMISSION_CAMERA, Lang.getString(R.string.WebAppPermissionCamera, botName), new String[] {Manifest.permission.CAMERA}, afterCamera);
    } else {
      afterCamera.runWithBool(false);
    }
  }

  private static void resolvePermissionRequest (PermissionRequest request, List<String> granted) {
    try {
      if (granted.isEmpty()) {
        request.deny();
      } else {
        request.grant(granted.toArray(new String[0]));
      }
    } catch (Throwable ignored) { }
  }


  private static final String[] LOCATION_PERMISSIONS = {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};

  private boolean isLocationAvailable () {
    LocationManager manager = (LocationManager) context().getSystemService(Context.LOCATION_SERVICE);
    return manager != null && !manager.getProviders(true).isEmpty();
  }

  private void sendLocationChecked (RequestContext request) {
    int access = storage.getAccess(WebAppStorage.PERMISSION_LOCATION);
    notifyEvent(request, "location_checked", json(
      "available", isLocationAvailable(),
      "access_requested", access != WebAppStorage.Access.UNKNOWN,
      "access_granted", access == WebAppStorage.Access.GRANTED && hasAndroidPermissions(LOCATION_PERMISSIONS)
    ));
  }

  private void onRequestLocation (RequestContext request) {
    requestAccess(WebAppStorage.PERMISSION_LOCATION, Lang.getString(R.string.WebAppPermissionLocation, getArgumentsStrict().botName), LOCATION_PERMISSIONS, granted -> {
      if (!granted) {
        notifyEvent(request, "location_requested", json("available", false));
        return;
      }
      LocationHelper.requestLocation(context(), 15000, true, false, (errorCode, location) -> runOnUiThreadOptional(() -> {
        if (location == null) {
          notifyEvent(request, "location_requested", json("available", false));
        } else {
          notifyEvent(request, "location_requested", locationJson(location));
        }
      }));
    });
  }

  private static String locationJson (Location location) {
    boolean isO = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O;
    return json(
      "available", true,
      "latitude", location.getLatitude(),
      "longitude", location.getLongitude(),
      "altitude", location.hasAltitude() ? location.getAltitude() : null,
      "course", location.hasBearing() ? location.getBearing() : null,
      "speed", location.hasSpeed() ? location.getSpeed() : null,
      "horizontal_accuracy", location.hasAccuracy() ? location.getAccuracy() : null,
      "vertical_accuracy", isO && location.hasVerticalAccuracy() ? location.getVerticalAccuracyMeters() : null,
      "course_accuracy", isO && location.hasBearingAccuracy() ? location.getBearingAccuracyDegrees() : null,
      "speed_accuracy", isO && location.hasSpeedAccuracy() ? location.getSpeedAccuracyMetersPerSecond() : null
    );
  }


  private String biometryDeviceId () {
    try {
      String androidId = Secure.getString(context().getContentResolver(), Secure.ANDROID_ID);
      byte[] hash = MessageDigest.getInstance("SHA-256").digest((androidId + ":" + tdlib.myUserId() + ":" + getArgumentsStrict().botUserId).getBytes(StandardCharsets.UTF_8));
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < 16; i++) {
        b.append(String.format("%02x", hash[i]));
      }
      return b.toString();
    } catch (Throwable t) {
      return "";
    }
  }

  private void sendBiometryInfo (RequestContext request) {
    boolean available = WebAppBiometry.isAvailable();
    int access = storage.getAccess(WebAppStorage.PERMISSION_BIOMETRY);
    notifyEvent(request, "biometry_info_received", json(
      "available", available,
      "type", available ? WebAppBiometry.type(context()) : "unknown",
      "access_requested", access != WebAppStorage.Access.UNKNOWN,
      "access_granted", access == WebAppStorage.Access.GRANTED,
      "token_saved", biometry.hasToken(),
      "device_id", biometryDeviceId()
    ));
  }

  private void onBiometryRequestAccess (RequestContext request, @Nullable String reason) {
    if (!WebAppBiometry.isAvailable() || storage.getAccess(WebAppStorage.PERMISSION_BIOMETRY) != WebAppStorage.Access.UNKNOWN) {
      sendBiometryInfo(request);
      return;
    }
    String botName = getArgumentsStrict().botName;
    String message = Lang.getString(R.string.WebAppPermissionBiometry, botName);
    if (!StringUtils.isEmpty(reason)) {
      message += "\n\n" + reason;
    }
    showDialog(botName, message, Lang.getString(R.string.Allow), Lang.getString(R.string.WebAppDontAllow), false, allowed -> {
      storage.setAccess(WebAppStorage.PERMISSION_BIOMETRY, allowed ? WebAppStorage.Access.GRANTED : WebAppStorage.Access.DENIED);
      sendBiometryInfo(request);
    });
  }

  private boolean canAuthenticate () {
    return WebAppBiometry.isAvailable() && storage.getAccess(WebAppStorage.PERMISSION_BIOMETRY) == WebAppStorage.Access.GRANTED;
  }

  private void onBiometryRequestAuth (RequestContext request, @Nullable String reason) {
    if (!canAuthenticate()) {
      notifyEvent(request, "biometry_auth_requested", json("status", "failed"));
      return;
    }
    Keyboard.hide(webView);
    biometry.readToken(context(), getArgumentsStrict().botName, reason, Lang.getString(R.string.Cancel), (success, token) -> {
      if (isDestroyed()) {
        return;
      }
      if (success) {
        WebAppHaptics.perform(webView, hapticNotification("success"));
      }
      notifyEvent(request, "biometry_auth_requested", success ? json("status", "authorized", "token", token != null ? token : "") : json("status", "failed"));
      if (!success && !biometry.hasToken()) {
        sendBiometryInfo(request);
      }
    });
  }

  private void onBiometryUpdateToken (RequestContext request, @Nullable JSONObject data) {
    if (!canAuthenticate()) {
      notifyEvent(request, "biometry_token_updated", json("status", "failed"));
      return;
    }
    String token = data != null ? data.optString("token", "") : "";
    String reason = data != null ? data.optString("reason", null) : null;
    Keyboard.hide(webView);
    biometry.updateToken(context(), getArgumentsStrict().botName, reason, Lang.getString(R.string.Cancel), token, (success, newToken) -> {
      if (isDestroyed()) {
        return;
      }
      notifyEvent(request, "biometry_token_updated", json("status", !success ? "failed" : StringUtils.isEmpty(token) ? "removed" : "updated"));
      sendBiometryInfo(request);
    });
  }

  private static JSONObject hapticNotification (String type) {
    try {
      return new JSONObject().put("type", "notification").put("notification_type", type);
    } catch (Throwable t) {
      return null;
    }
  }


  private void onDeviceStorage (RequestContext request, String eventType, @Nullable JSONObject data) {
    String reqId = data != null ? data.optString("req_id", "") : "";
    switch (eventType) {
      case "web_app_device_storage_save_key": {
        String key = data != null ? data.optString("key", "") : "";
        String value = data != null && !data.isNull("value") ? data.optString("value", null) : null;
        if (key.isEmpty()) {
          notifyEvent(request, "device_storage_failed", json("req_id", reqId, "error", "KEY_INVALID"));
          break;
        }
        if (storage.setDeviceValue(key, value)) {
          notifyEvent(request, "device_storage_key_saved", json("req_id", reqId));
        } else {
          notifyEvent(request, "device_storage_failed", json("req_id", reqId, "error", "QUOTA_EXCEEDED"));
        }
        break;
      }
      case "web_app_device_storage_get_key": {
        String key = data != null ? data.optString("key", "") : "";
        notifyEvent(request, "device_storage_key_received", json("req_id", reqId, "value", storage.getDeviceValue(key)));
        break;
      }
      case "web_app_device_storage_clear":
        storage.clearDeviceStorage();
        notifyEvent(request, "device_storage_cleared", json("req_id", reqId));
        break;
    }
  }

  private void onSecureStorage (RequestContext request, String eventType, @Nullable JSONObject data) {
    String reqId = data != null ? data.optString("req_id", "") : "";
    if (!WebAppStorage.isSecureStorageSupported()) {
      notifyEvent(request, "secure_storage_failed", json("req_id", reqId, "error", "UNSUPPORTED"));
      return;
    }
    String key = data != null ? data.optString("key", "") : "";
    boolean keyed = eventType.equals("web_app_secure_storage_save_key") || eventType.equals("web_app_secure_storage_get_key");
    if (keyed && !WebAppStorage.isValidSecureKey(key)) {
      notifyEvent(request, "secure_storage_failed", json("req_id", reqId, "error", "KEY_INVALID"));
      return;
    }
    try {
      switch (eventType) {
        case "web_app_secure_storage_save_key": {
          String value = data != null && !data.isNull("value") ? data.optString("value", null) : null;
          if (storage.setSecureValue(key, value)) {
            notifyEvent(request, "secure_storage_key_saved", json("req_id", reqId));
          } else {
            notifyEvent(request, "secure_storage_failed", json("req_id", reqId, "error", "QUOTA_EXCEEDED"));
          }
          break;
        }
        case "web_app_secure_storage_get_key":
          notifyEvent(request, "secure_storage_key_received", json("req_id", reqId, "value", storage.getSecureValue(key), "can_restore", false));
          break;
        case "web_app_secure_storage_restore_key":
          notifyEvent(request, "secure_storage_failed", json("req_id", reqId, "error", "RESTORE_UNAVAILABLE"));
          break;
        case "web_app_secure_storage_clear":
          storage.clearSecureStorage();
          notifyEvent(request, "secure_storage_cleared", json("req_id", reqId));
          break;
      }
    } catch (Throwable t) {
      notifyEvent(request, "secure_storage_failed", json("req_id", reqId, "error", "UNKNOWN_ERROR"));
    }
  }


  private void hideCustomView () {
    if (customView != null) {
      rootView.removeView(customView);
      customView = null;
      updateStatusBar();
    }
    if (customViewCallback != null) {
      WebChromeClient.CustomViewCallback callback = customViewCallback;
      customViewCallback = null;
      callback.onCustomViewHidden();
    }
  }

  private class ChromeClient extends WebChromeClient {
    @Override
    public void onProgressChanged (WebView view, int newProgress) {
      if (newProgress >= 100) {
        hideProgress();
      }
    }

    @Override
    public boolean onShowFileChooser (WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
      Keyboard.hide(webView);
      filePicker.open(fileChooserParams, filePathCallback);
      return true;
    }

    @Override
    public Bitmap getDefaultVideoPoster () {
      Bitmap poster = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
      poster.eraseColor(Color.BLACK);
      return poster;
    }

    @Override
    public void onPermissionRequest (PermissionRequest request) {
      runOnUiThreadOptional(() -> onWebPermissionRequest(request));
    }

    @Override
    public void onGeolocationPermissionsShowPrompt (String origin, GeolocationPermissions.Callback callback) {
      if (!TextUtils.equals(trustedOrigin, getOriginHost(origin))) {
        callback.invoke(origin, false, false);
        return;
      }
      requestAccess(WebAppStorage.PERMISSION_LOCATION, Lang.getString(R.string.WebAppPermissionLocation, getArgumentsStrict().botName), LOCATION_PERMISSIONS, granted ->
        callback.invoke(origin, granted, false)
      );
    }

    @Override
    public boolean onJsAlert (WebView view, String url, String message, JsResult result) {
      showDialog(getArgumentsStrict().botName, message, Lang.getString(R.string.OK), null, false, confirmed -> result.confirm());
      return true;
    }

    @Override
    public boolean onJsConfirm (WebView view, String url, String message, JsResult result) {
      showDialog(getArgumentsStrict().botName, message, Lang.getString(R.string.OK), Lang.getString(R.string.Cancel), false, confirmed -> {
        if (confirmed) {
          result.confirm();
        } else {
          result.cancel();
        }
      });
      return true;
    }

    @Override
    public boolean onJsPrompt (WebView view, String url, String message, String defaultValue, JsPromptResult result) {
      EditText input = new EditText(context());
      input.setInputType(InputType.TYPE_CLASS_TEXT);
      input.setText(defaultValue);
      input.setTextColor(Theme.textAccentColor());
      boolean[] resolved = {false};
      AlertDialog.Builder b = new AlertDialog.Builder(context(), Theme.dialogTheme());
      b.setTitle(getArgumentsStrict().botName);
      b.setMessage(message);
      b.setView(input);
      b.setPositiveButton(Lang.getString(R.string.OK), (dialog, which) -> {
        resolved[0] = true;
        result.confirm(input.getText().toString());
      });
      b.setNegativeButton(Lang.getString(R.string.Cancel), (dialog, which) -> dialog.dismiss());
      b.setOnDismissListener(dialog -> {
        if (!resolved[0]) {
          resolved[0] = true;
          result.cancel();
        }
      });
      showAlert(b);
      return true;
    }

    @Override
    public void onShowCustomView (View view, CustomViewCallback callback) {
      hideCustomView();
      customView = view;
      customViewCallback = callback;
      view.setBackgroundColor(Color.BLACK);
      rootView.addView(view, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
      updateStatusBar();
    }

    @Override
    public void onHideCustomView () {
      customViewCallback = null;
      hideCustomView();
    }
  }


  @Override
  public void onPopupDismiss (PopupLayout popup) {
    if (popup != popupLayout) {
      return;
    }
    popupLayout = null;
    resetStatusBar();
    context().getRootView().removeInsetsChangeListener(this);
    if (isOrientationLocked) {
      context().setOrientationLockFlagEnabled(BaseActivity.ORIENTATION_FLAG_WEB_APP, false);
    }
    if (isMinimized) {
      View view = getValue();
      if (view.getParent() instanceof ViewGroup) {
        ((ViewGroup) view.getParent()).removeView(view);
      }
      view.setTranslationY(0);
      return;
    }
    onWebAppClosed();
  }

  private void onWebAppClosed () {
    if (launchId != 0) {
      tdlib.client().send(new TdApi.CloseWebApp(launchId), tdlib.okHandler());
      launchId = 0;
    }
    destroy();
  }

  @Override
  public void destroy () {
    super.destroy();
    ThemeManager.instance().removeThemeListener(this);
    unregisterShortcutReceiver();
    context().getRootView().removeInsetsChangeListener(this);
    context().setOrientationLockFlagEnabled(BaseActivity.ORIENTATION_FLAG_WEB_APP, false);
    if (sensors != null) {
      sensors.release();
    }
    hideCustomView();
    if (webView != null) {
      webView.clearCache(true);
      webView.clearHistory();
      webView.destroy();
      webView = null;
    }
  }
}
