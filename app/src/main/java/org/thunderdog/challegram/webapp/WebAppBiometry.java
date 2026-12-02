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

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;

import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.core.BiometricAuthentication;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import me.vkryl.core.StringUtils;

public final class WebAppBiometry {
  public interface Callback {
    void onResult (boolean success, @Nullable String token);
  }

  private static final String STRONG_PREFIX = "s:";

  private final WebAppStorage storage;
  private final String keyAlias;

  public WebAppBiometry (WebAppStorage storage, long userId, long botUserId) {
    this.storage = storage;
    this.keyAlias = "tgx_web_app_biometry_" + userId + "_" + botUserId;
  }

  public static boolean isAvailable () {
    return BiometricAuthentication.isAvailable();
  }

  public static String type (Context context) {
    PackageManager pm = context.getPackageManager();
    if (pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) {
      return "finger";
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && (pm.hasSystemFeature(PackageManager.FEATURE_FACE) || pm.hasSystemFeature(PackageManager.FEATURE_IRIS))) {
      return "face";
    }
    return "unknown";
  }

  public boolean hasToken () {
    return storage.getBiometryBlob() != null;
  }

  private static boolean canUseStrongKey () {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && BiometricAuthentication.isStrongAvailable(true);
  }

  public void readToken (BaseActivity context, CharSequence title, @Nullable CharSequence reason, CharSequence cancel, Callback callback) {
    String blob = storage.getBiometryBlob();
    if (blob == null) {
      prompt(context, title, reason, cancel, null, result -> callback.onResult(result != null, result != null ? "" : null));
      return;
    }
    if (!blob.startsWith(STRONG_PREFIX)) {
      prompt(context, title, reason, cancel, null, result -> {
        if (result == null) {
          callback.onResult(false, null);
          return;
        }
        try {
          callback.onResult(true, WebAppStorage.decrypt(blob));
        } catch (Throwable t) {
          callback.onResult(false, null);
        }
      });
      return;
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
      callback.onResult(false, null);
      return;
    }
    byte[] data = Base64.decode(blob.substring(STRONG_PREFIX.length()), Base64.NO_WRAP);
    int ivLength = data[0];
    Cipher cipher;
    try {
      cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, data, 1, ivLength));
    } catch (KeyPermanentlyInvalidatedException e) {
      invalidate();
      callback.onResult(false, null);
      return;
    } catch (Throwable t) {
      callback.onResult(false, null);
      return;
    }
    prompt(context, title, reason, cancel, new BiometricPrompt.CryptoObject(cipher), result -> {
      try {
        Cipher unlocked = result != null && result.getCryptoObject() != null ? result.getCryptoObject().getCipher() : null;
        if (unlocked == null) {
          callback.onResult(false, null);
          return;
        }
        byte[] token = unlocked.doFinal(data, 1 + ivLength, data.length - 1 - ivLength);
        callback.onResult(true, new String(token, StandardCharsets.UTF_8));
      } catch (Throwable t) {
        callback.onResult(false, null);
      }
    });
  }

  public void updateToken (BaseActivity context, CharSequence title, @Nullable CharSequence reason, CharSequence cancel, @Nullable String token, Callback callback) {
    if (StringUtils.isEmpty(token)) {
      prompt(context, title, reason, cancel, null, result -> {
        if (result != null) {
          invalidate();
        }
        callback.onResult(result != null, null);
      });
      return;
    }
    if (!canUseStrongKey()) {
      prompt(context, title, reason, cancel, null, result -> {
        if (result == null) {
          callback.onResult(false, null);
          return;
        }
        try {
          storage.setBiometryBlob(WebAppStorage.encrypt(token));
          callback.onResult(true, token);
        } catch (Throwable t) {
          callback.onResult(false, null);
        }
      });
      return;
    }
    Cipher cipher;
    try {
      cipher = Cipher.getInstance("AES/GCM/NoPadding");
      try {
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
      } catch (KeyPermanentlyInvalidatedException e) {
        invalidate();
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
      }
    } catch (Throwable t) {
      callback.onResult(false, null);
      return;
    }
    prompt(context, title, reason, cancel, new BiometricPrompt.CryptoObject(cipher), result -> {
      try {
        Cipher unlocked = result != null && result.getCryptoObject() != null ? result.getCryptoObject().getCipher() : null;
        if (unlocked == null) {
          callback.onResult(false, null);
          return;
        }
        byte[] iv = unlocked.getIV();
        byte[] encrypted = unlocked.doFinal(token.getBytes(StandardCharsets.UTF_8));
        byte[] out = new byte[1 + iv.length + encrypted.length];
        out[0] = (byte) iv.length;
        System.arraycopy(iv, 0, out, 1, iv.length);
        System.arraycopy(encrypted, 0, out, 1 + iv.length, encrypted.length);
        storage.setBiometryBlob(STRONG_PREFIX + Base64.encodeToString(out, Base64.NO_WRAP));
        callback.onResult(true, token);
      } catch (Throwable t) {
        callback.onResult(false, null);
      }
    });
  }

  public void invalidate () {
    storage.setBiometryBlob(null);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      try {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        keyStore.deleteEntry(keyAlias);
      } catch (Throwable ignored) { }
    }
  }

  @RequiresApi(Build.VERSION_CODES.M)
  private SecretKey getOrCreateKey () throws Exception {
    KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
    keyStore.load(null);
    KeyStore.Entry entry = keyStore.getEntry(keyAlias, null);
    if (entry instanceof KeyStore.SecretKeyEntry) {
      return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
    }
    KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .setUserAuthenticationRequired(true);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG);
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      spec.setInvalidatedByBiometricEnrollment(true);
    }
    KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    generator.init(spec.build());
    return generator.generateKey();
  }

  private interface PromptResult {
    void onResult (@Nullable BiometricPrompt.AuthenticationResult result);
  }

  private static void prompt (BaseActivity context, CharSequence title, @Nullable CharSequence reason, CharSequence cancel, @Nullable BiometricPrompt.CryptoObject crypto, PromptResult callback) {
    boolean strong = crypto != null || BiometricAuthentication.isStrongAvailable(true);
    BiometricPrompt.PromptInfo.Builder info = new BiometricPrompt.PromptInfo.Builder()
      .setConfirmationRequired(false)
      .setAllowedAuthenticators(strong ? BiometricManager.Authenticators.BIOMETRIC_STRONG : BiometricManager.Authenticators.BIOMETRIC_WEAK)
      .setTitle(title)
      .setNegativeButtonText(cancel);
    if (!StringUtils.isEmpty(reason)) {
      info.setDescription(reason);
    }
    BiometricPrompt prompt = new BiometricPrompt(context, new BiometricPrompt.AuthenticationCallback() {
      @Override
      public void onAuthenticationSucceeded (@NonNull BiometricPrompt.AuthenticationResult result) {
        callback.onResult(result);
      }

      @Override
      public void onAuthenticationError (int errorCode, @NonNull CharSequence errString) {
        callback.onResult(null);
      }
    });
    try {
      if (crypto != null) {
        prompt.authenticate(info.build(), crypto);
      } else {
        prompt.authenticate(info.build());
      }
    } catch (Throwable t) {
      callback.onResult(null);
    }
  }
}
