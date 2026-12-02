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
 *
 * File created on 03/11/2026
 */
package org.thunderdog.challegram.voip;

import android.content.Intent;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.unsorted.AppContext;
import org.thunderdog.challegram.voip.annotation.VideoState;

import me.vkryl.core.lambda.Destroyable;
import tgx.flavor.CallVideoCaptures;
import tgx.flavor.Flavor;

@SuppressWarnings("JavaJniMissingFunction")
public final class CallVideoCapture implements Destroyable {
  public interface Listener {
    void onCameraOpened (CallVideoCapture capture, boolean isFrontFacing, boolean canSwitchCamera);
    void onCaptureStopped (CallVideoCapture capture, boolean isError);
  }

  public interface NativeCallback {
    void onCameraOpened (boolean isFrontFacing, boolean canSwitchCamera);
    void onCaptureStopped (boolean isError);
  }

  private long nativePtr;
  private boolean isFrontCamera;
  private final boolean isScreenCapture;
  private @VideoState int state = VideoState.ACTIVE;

  public CallVideoCapture (boolean isFrontCamera, Listener listener) {
    this(isFrontCamera, null, listener);
  }

  public CallVideoCapture (Intent screenCaptureData, Listener listener) {
    this(false, screenCaptureData, listener);
  }

  private CallVideoCapture (boolean isFrontCamera, @Nullable Intent screenCaptureData, Listener listener) {
    this.isFrontCamera = isFrontCamera;
    this.isScreenCapture = screenCaptureData != null;
    Flavor.initializeWebRTC(AppContext.get());
    Object callback = CallVideoCaptures.createCallVideoCaptureCallback(new NativeCallback() {
      @Override
      public void onCameraOpened (boolean isFrontFacing, boolean canSwitchCamera) {
        UI.post(() -> {
          if (nativePtr != 0) {
            CallVideoCapture.this.isFrontCamera = isFrontFacing;
            listener.onCameraOpened(CallVideoCapture.this, isFrontFacing, canSwitchCamera);
          }
        });
      }

      @Override
      public void onCaptureStopped (boolean isError) {
        UI.post(() -> {
          if (nativePtr != 0) {
            listener.onCaptureStopped(CallVideoCapture.this, isError);
          }
        });
      }
    });
    if (callback == null) {
      throw new UnsupportedOperationException();
    }
    this.nativePtr = newCapture(isFrontCamera, screenCaptureData, callback);
    if (nativePtr == 0) {
      throw new IllegalStateException();
    }
  }

  private native long newCapture (boolean isFrontCamera, @Nullable Intent screenCaptureData, Object callback);
  private native void switchCamera (long ptr, boolean isFrontCamera);
  private native void updateCaptureState (long ptr, @VideoState int videoState);
  private native void updateCaptureOutput (long ptr, @Nullable Object sink);
  private native void destroyCapture (long ptr);

  long nativePtr () {
    long ptr = nativePtr;
    if (ptr == 0)
      throw new IllegalStateException();
    return ptr;
  }

  public boolean isFrontCamera () {
    return isFrontCamera;
  }

  public boolean isScreenCapture () {
    return isScreenCapture;
  }

  public void setFrontCamera (boolean isFrontCamera) {
    if (!isScreenCapture && this.isFrontCamera != isFrontCamera) {
      this.isFrontCamera = isFrontCamera;
      switchCamera(nativePtr(), isFrontCamera);
    }
  }

  public void setState (@VideoState int videoState) {
    if (this.state != videoState) {
      this.state = videoState;
      updateCaptureState(nativePtr(), videoState);
    }
  }

  public void setOutput (@Nullable Object sink) {
    updateCaptureOutput(nativePtr(), sink);
  }

  @Override
  public void performDestroy () {
    if (nativePtr != 0) {
      destroyCapture(nativePtr);
      nativePtr = 0;
    }
  }
}
