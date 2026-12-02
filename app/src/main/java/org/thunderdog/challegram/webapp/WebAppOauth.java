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

import android.app.AlertDialog;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Strings;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.util.OptionDelegate;
import org.thunderdog.challegram.widget.PopupLayout;

import me.vkryl.core.StringUtils;
import me.vkryl.core.lambda.RunnableBool;

public final class WebAppOauth {
  public interface Callback {
    void onConfirmed (@Nullable String resultUrl);
    void onFailed ();
  }

  private static final String ERROR_URL_EXPIRED = "URL_EXPIRED";

  private final ViewController<?> parent;
  private final Tdlib tdlib;
  private final String url;
  private final Callback callback;

  private TdApi.OauthLinkInfo info;
  private String matchCode = "";
  private boolean finished;

  private WebAppOauth (ViewController<?> parent, String url, Callback callback) {
    this.parent = parent;
    this.tdlib = parent.tdlib();
    this.url = url;
    this.callback = callback;
  }

  public static void start (ViewController<?> parent, String url, String origin, Callback callback) {
    new WebAppOauth(parent, url, callback).load(origin);
  }

  private void load (String origin) {
    tdlib.send(new TdApi.GetOauthLinkInfo(url, origin), (info, error) -> parent.runOnUiThreadOptional(() -> {
      if (error != null) {
        fail(error, null);
        return;
      }
      this.info = info;
      if (info.matchCodeFirst && info.matchCodes.length > 0) {
        showMatchCodes(this::checkMatchCode);
      } else {
        showConfirmation();
      }
    }));
  }

  private String displayName () {
    if (info.fromApp) {
      return StringUtils.isEmpty(info.verifiedAppName) ? Lang.getString(R.string.WebAppOauthUnverifiedApp) : info.verifiedAppName;
    }
    return info.domain;
  }

  private void showMatchCodes (OptionDelegate onCodeSelected) {
    int[] ids = new int[info.matchCodes.length];
    for (int i = 0; i < ids.length; i++) {
      ids[i] = i;
    }
    PopupLayout popup = parent.showOptions(Lang.getMarkdownString(parent, R.string.WebAppOauthMatchCode, displayName()), ids, info.matchCodes, null, null, (itemView, id) -> {
      matchCode = info.matchCodes[id];
      return onCodeSelected.onOptionItemPressed(itemView, id);
    });
    if (popup != null) {
      popup.setDismissListener(dismissed -> {
        if (matchCode.isEmpty()) {
          decline();
        }
      });
    }
  }

  private boolean checkMatchCode (View itemView, int id) {
    tdlib.send(new TdApi.CheckOauthRequestMatchCode(url, matchCode), (ok, error) -> parent.runOnUiThreadOptional(() -> {
      if (error != null) {
        fail(error, null);
      } else {
        showConfirmation();
      }
    }));
    return true;
  }

  private CharSequence confirmationText () {
    int infoRes = info.fromApp ? R.string.WebAppOauthAppInfo : R.string.WebAppOauthSiteInfo;
    StringBuilder device = new StringBuilder();
    for (String part : new String[] {info.browser, info.platform}) {
      if (!StringUtils.isEmpty(part)) {
        device.append(device.length() > 0 ? ", " : "").append(part);
      }
    }
    StringBuilder place = new StringBuilder();
    for (String part : new String[] {info.ipAddress, info.location}) {
      if (!StringUtils.isEmpty(part)) {
        place.append(place.length() > 0 ? " · " : "").append(part);
      }
    }
    StringBuilder text = new StringBuilder();
    text.append(Lang.getString(R.string.WebAppOauthTitle, displayName())).append("\n\n").append(Lang.getString(infoRes));
    if (device.length() > 0 || place.length() > 0) {
      text.append("\n\n");
      if (device.length() > 0) {
        text.append(device).append('\n');
      }
      if (place.length() > 0) {
        text.append(place).append('\n');
      }
      text.append(Lang.getString(R.string.WebAppOauthDeviceInfo));
    }
    return Strings.buildMarkdown(parent, text.toString(), null);
  }

  private void showConfirmation () {
    PopupLayout popup = parent.showOptions(
      confirmationText(),
      new int[] {R.id.btn_signIn, R.id.btn_cancel},
      new String[] {Lang.getString(R.string.WebAppOauthLogIn), Lang.getString(R.string.Cancel)},
      null,
      new int[] {R.drawable.baseline_check_circle_24, R.drawable.baseline_cancel_24},
      (itemView, id) -> {
        if (id == R.id.btn_signIn) {
          finished = true;
          askWriteAccess();
        }
        return true;
      }
    );
    if (popup != null) {
      popup.setDismissListener(dismissed -> {
        if (!finished) {
          decline();
        }
      });
    }
  }

  private void askWriteAccess () {
    if (!info.requestWriteAccess) {
      askPhoneNumber(false);
      return;
    }
    String botName = info.botUserId != 0 ? tdlib.cache().userName(info.botUserId) : displayName();
    showQuestion(Lang.getString(R.string.WebAppOauthAllowMessages), Lang.getString(R.string.WebAppOauthAllowMessagesInfo, botName), R.string.Allow, R.string.WebAppDontAllow, this::askPhoneNumber);
  }

  private void askPhoneNumber (boolean allowWriteAccess) {
    if (!info.requestPhoneNumberAccess) {
      accept(allowWriteAccess, false);
      return;
    }
    TdApi.User me = tdlib.myUser();
    String phone = me != null ? Strings.formatPhone(me.phoneNumber) : "";
    String botName = info.botUserId != 0 ? tdlib.cache().userName(info.botUserId) : displayName();
    showQuestion(Lang.getString(R.string.WebAppOauthPhoneTitle), Strings.buildMarkdown(parent, Lang.getString(R.string.WebAppOauthPhoneText, botName, phone), null), R.string.Allow, R.string.WebAppDontAllow, allowPhone -> accept(allowWriteAccess, allowPhone));
  }

  private void showQuestion (CharSequence title, CharSequence message, int positiveRes, int negativeRes, RunnableBool callback) {
    AlertDialog.Builder b = new AlertDialog.Builder(parent.context(), Theme.dialogTheme());
    b.setTitle(title);
    b.setMessage(message);
    boolean[] answered = {false};
    b.setPositiveButton(Lang.getString(positiveRes), (dialog, which) -> {
      answered[0] = true;
      callback.runWithBool(true);
    });
    b.setNegativeButton(Lang.getString(negativeRes), (dialog, which) -> {
      answered[0] = true;
      callback.runWithBool(false);
    });
    b.setOnCancelListener(dialog -> {
      if (!answered[0]) {
        answered[0] = true;
        callback.runWithBool(false);
      }
    });
    parent.showAlert(b);
  }

  private void accept (boolean allowWriteAccess, boolean allowPhoneNumber) {
    tdlib.send(new TdApi.AcceptOauthRequest(url, matchCode, allowWriteAccess, allowPhoneNumber, null), (httpUrl, error) -> parent.runOnUiThreadOptional(() -> {
      if (error != null) {
        fail(error, displayName());
        return;
      }
      String name = displayName();
      UI.showToast(Lang.getStringBold(info.requestPhoneNumberAccess && !allowPhoneNumber ? R.string.WebAppOauthSuccessNoPhone : R.string.WebAppOauthSuccess, name), Toast.LENGTH_SHORT);
      callback.onConfirmed(httpUrl != null && !StringUtils.isEmpty(httpUrl.url) ? httpUrl.url : null);
    }));
  }

  private void decline () {
    if (finished) {
      return;
    }
    finished = true;
    tdlib.client().send(new TdApi.DeclineOauthRequest(url), tdlib.okHandler());
    callback.onFailed();
  }

  private void fail (TdApi.Error error, @Nullable String name) {
    finished = true;
    if (ERROR_URL_EXPIRED.equals(error.message)) {
      UI.showToast(name != null ? Lang.getStringBold(R.string.WebAppOauthFailed, name) : Lang.getString(R.string.WebAppOauthFailedUnknown), Toast.LENGTH_SHORT);
    } else {
      UI.showError(error);
    }
    callback.onFailed();
  }
}
