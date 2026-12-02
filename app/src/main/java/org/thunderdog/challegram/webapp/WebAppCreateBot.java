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
import android.content.DialogInterface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Keyboard;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.widget.MaterialEditTextGroup;

import me.vkryl.core.StringUtils;

public final class WebAppCreateBot {
  public interface Callback {
    void onCreated (TdApi.User bot);
    void onFailed ();
  }

  private static final String USERNAME_SUFFIX = "bot";
  private static final int NAME_MAX_LENGTH = 64;

  private WebAppCreateBot () { }

  public static void show (ViewController<?> parent, long managerBotUserId, Callback callback) {
    MaterialEditTextGroup nameView = newInput(parent, R.string.WebAppCreateBotName, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    MaterialEditTextGroup usernameView = newInput(parent, R.string.WebAppCreateBotUsername, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);

    LinearLayout layout = new LinearLayout(parent.context());
    layout.setOrientation(LinearLayout.VERTICAL);
    int padding = Screen.dp(16f);
    layout.setPadding(padding, padding, padding, padding);
    layout.addView(nameView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    LinearLayout.LayoutParams usernameParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    usernameParams.topMargin = Screen.dp(8f);
    layout.addView(usernameView, usernameParams);

    boolean[] resolved = {false};
    AlertDialog.Builder b = new AlertDialog.Builder(parent.context(), Theme.dialogTheme());
    b.setTitle(Lang.getString(R.string.WebAppCreateBotTitle));
    b.setMessage(Lang.getString(R.string.WebAppCreateBotInfo, parent.tdlib().cache().userName(managerBotUserId)));
    b.setView(layout);
    b.setPositiveButton(Lang.getString(R.string.WebAppCreateBotCreate), null);
    b.setNegativeButton(Lang.getString(R.string.Cancel), (dialog, which) -> dialog.dismiss());
    b.setOnDismissListener(dialog -> {
      Keyboard.hide(nameView.getEditText());
      if (!resolved[0]) {
        resolved[0] = true;
        callback.onFailed();
      }
    });
    AlertDialog dialog = parent.showAlert(b);
    if (dialog == null) {
      callback.onFailed();
      return;
    }
    Button create = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
    create.setOnClickListener(v -> {
      String name = nameView.getText().toString().trim();
      String username = normalizeUsername(usernameView.getText().toString());
      boolean nameValid = !name.isEmpty() && name.length() <= NAME_MAX_LENGTH;
      boolean usernameValid = username.toLowerCase().endsWith(USERNAME_SUFFIX);
      nameView.setInErrorState(!nameValid);
      usernameView.setInErrorState(!usernameValid);
      if (!nameValid || !usernameValid) {
        return;
      }
      resolved[0] = true;
      dialog.dismiss();
      parent.tdlib().send(new TdApi.CreateBot(managerBotUserId, name, username, false), (bot, error) -> parent.runOnUiThreadOptional(() -> {
        if (error != null) {
          UI.showError(error);
          callback.onFailed();
        } else {
          callback.onCreated(bot);
        }
      }));
    });
    Keyboard.show(nameView.getEditText());
  }

  private static MaterialEditTextGroup newInput (ViewController<?> parent, int hintRes, int inputType) {
    MaterialEditTextGroup input = new MaterialEditTextGroup(parent.context(), parent.tdlib());
    input.setHint(hintRes);
    input.getEditText().setInputType(inputType);
    input.getEditText().setSingleLine(true);
    input.getEditText().addTextChangedListener(new TextWatcher() {
      @Override
      public void beforeTextChanged (CharSequence s, int start, int count, int after) { }

      @Override
      public void onTextChanged (CharSequence s, int start, int before, int count) {
        input.setInErrorState(false);
      }

      @Override
      public void afterTextChanged (Editable s) { }
    });
    return input;
  }

  private static String normalizeUsername (String input) {
    String username = input.trim();
    return StringUtils.isEmpty(username) || username.charAt(0) != '@' ? username : username.substring(1);
  }
}
