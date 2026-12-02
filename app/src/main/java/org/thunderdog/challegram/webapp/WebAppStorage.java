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
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.thunderdog.challegram.unsorted.AppContext;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class WebAppStorage {
  public static final int DEVICE_STORAGE_LIMIT = 5 * 1024 * 1024;
  public static final int SECURE_STORAGE_MAX_KEYS = 10;
  public static final int SECURE_STORAGE_MAX_KEY_LENGTH = 128;

  @Retention(RetentionPolicy.SOURCE)
  @IntDef({Access.UNKNOWN, Access.GRANTED, Access.DENIED})
  public @interface Access {
    int UNKNOWN = 0, GRANTED = 1, DENIED = 2;
  }

  public static final String PERMISSION_CAMERA = "camera";
  public static final String PERMISSION_MICROPHONE = "mic";
  public static final String PERMISSION_LOCATION = "location";
  public static final String PERMISSION_BIOMETRY = "biometry";

  private static final String KEY_ALIAS = "tgx_web_app_secure_storage";
  private static final String BIOMETRY_TOKEN_KEY = "\u0000biometry_token";

  private final SharedPreferences deviceStorage, secureStorage, permissions;

  public WebAppStorage (long userId, long botUserId) {
    Context context = AppContext.get();
    String suffix = userId + "_" + botUserId;
    this.deviceStorage = context.getSharedPreferences("web_app_device_" + suffix, Context.MODE_PRIVATE);
    this.secureStorage = context.getSharedPreferences("web_app_secure_" + suffix, Context.MODE_PRIVATE);
    this.permissions = context.getSharedPreferences("web_app_permissions_" + suffix, Context.MODE_PRIVATE);
  }


  public @Access int getAccess (String permission) {
    return permissions.getInt(permission, Access.UNKNOWN);
  }

  public void setAccess (String permission, @Access int access) {
    permissions.edit().putInt(permission, access).apply();
  }


  private static SharedPreferences terms (long userId) {
    return AppContext.get().getSharedPreferences("web_app_terms_" + userId, Context.MODE_PRIVATE);
  }

  public static boolean isTermsAccepted (long userId, long botUserId) {
    return terms(userId).getBoolean(Long.toString(botUserId), false);
  }

  public static void acceptTerms (long userId, long botUserId) {
    terms(userId).edit().putBoolean(Long.toString(botUserId), true).apply();
  }


  public @Nullable String getDeviceValue (String key) {
    return deviceStorage.getString(key, null);
  }

  public boolean setDeviceValue (String key, @Nullable String value) {
    if (value == null) {
      deviceStorage.edit().remove(key).apply();
      return true;
    }
    long total = (long) key.length() + value.length();
    for (Map.Entry<String, ?> entry : deviceStorage.getAll().entrySet()) {
      if (!entry.getKey().equals(key) && entry.getValue() instanceof String) {
        total += entry.getKey().length() + ((String) entry.getValue()).length();
      }
    }
    if (total * 2 > DEVICE_STORAGE_LIMIT) {
      return false;
    }
    deviceStorage.edit().putString(key, value).apply();
    return true;
  }

  public void clearDeviceStorage () {
    deviceStorage.edit().clear().apply();
  }


  public static boolean isValidSecureKey (String key) {
    return !key.isEmpty() && key.length() <= SECURE_STORAGE_MAX_KEY_LENGTH && !key.equals(BIOMETRY_TOKEN_KEY);
  }

  public static boolean isSecureStorageSupported () {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
  }

  public @Nullable String getSecureValue (String key) throws Exception {
    String encrypted = secureStorage.getString(key, null);
    return encrypted != null ? decrypt(encrypted) : null;
  }

  public boolean setSecureValue (String key, @Nullable String value) throws Exception {
    if (value == null) {
      secureStorage.edit().remove(key).apply();
      return true;
    }
    int count = 0;
    for (String existingKey : secureStorage.getAll().keySet()) {
      if (!existingKey.equals(key) && !existingKey.equals(BIOMETRY_TOKEN_KEY)) {
        count++;
      }
    }
    if (count >= SECURE_STORAGE_MAX_KEYS) {
      return false;
    }
    secureStorage.edit().putString(key, encrypt(value)).apply();
    return true;
  }

  public void clearSecureStorage () {
    String token = secureStorage.getString(BIOMETRY_TOKEN_KEY, null);
    SharedPreferences.Editor editor = secureStorage.edit().clear();
    if (token != null) {
      editor.putString(BIOMETRY_TOKEN_KEY, token);
    }
    editor.apply();
  }


  public @Nullable String getBiometryBlob () {
    return secureStorage.getString(BIOMETRY_TOKEN_KEY, null);
  }

  public void setBiometryBlob (@Nullable String blob) {
    if (blob == null) {
      secureStorage.edit().remove(BIOMETRY_TOKEN_KEY).apply();
    } else {
      secureStorage.edit().putString(BIOMETRY_TOKEN_KEY, blob).apply();
    }
  }


  @RequiresApi(Build.VERSION_CODES.M)
  private static SecretKey getOrCreateKey () throws Exception {
    KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
    keyStore.load(null);
    KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
    if (entry instanceof KeyStore.SecretKeyEntry) {
      return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
    }
    KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build());
    return generator.generateKey();
  }

  static String encrypt (String value) throws Exception {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
      throw new UnsupportedOperationException();
    }
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
    byte[] iv = cipher.getIV();
    byte[] data = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
    byte[] out = new byte[1 + iv.length + data.length];
    out[0] = (byte) iv.length;
    System.arraycopy(iv, 0, out, 1, iv.length);
    System.arraycopy(data, 0, out, 1 + iv.length, data.length);
    return Base64.encodeToString(out, Base64.NO_WRAP);
  }

  static String decrypt (String value) throws Exception {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
      throw new UnsupportedOperationException();
    }
    byte[] in = Base64.decode(value, Base64.NO_WRAP);
    int ivLength = in[0];
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, in, 1, ivLength));
    byte[] data = cipher.doFinal(in, 1 + ivLength, in.length - 1 - ivLength);
    return new String(data, StandardCharsets.UTF_8);
  }
}
