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
import android.os.SystemClock;

import androidx.annotation.Nullable;
import androidx.annotation.UiThread;

import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.voip.annotation.VideoState;

import me.vkryl.core.reference.ReferenceList;

@UiThread
public final class CallVideo implements CallVideoCapture.Listener, UI.StateListener {
  private static final long CAMERA_REOPEN_DELAY_MS = 300L;

  public interface Listener {
    default void onLocalVideoChanged (CallVideo video) { }
    default void onLocalVideoFailed (CallVideo video, boolean isScreenCapture) { }
    default void onRemoteVideoChanged (CallVideo video) { }
  }

  private final ReferenceList<Listener> listeners = new ReferenceList<>();

  private @Nullable CallVideoCapture capture;
  private boolean isCameraRequested, isScreenSharing;
  private boolean isFrontCamera = true, isFrontCameraActive = true, canSwitchCamera;
  private boolean isListeningUiState;
  private @Nullable VoIPInstance instance;
  private @Nullable Object localOutput, remoteOutput;
  private @VideoState int remoteVideoState = VideoState.INACTIVE;
  private boolean hadVideo, isCameraDenied;
  private long cameraReleasedAtMs;
  private boolean isCameraReopenScheduled;

  public void addListener (Listener listener) {
    listeners.add(listener);
  }

  public void removeListener (Listener listener) {
    listeners.remove(listener);
  }

  public boolean isCameraEnabled () {
    return isCameraRequested && !isScreenSharing;
  }

  public boolean isCameraCapturing () {
    return capture != null && !capture.isScreenCapture();
  }

  public boolean isScreenSharing () {
    return isScreenSharing;
  }

  public boolean isFrontCamera () {
    return isFrontCamera;
  }

  public boolean isFrontCameraActive () {
    return isFrontCameraActive;
  }

  public boolean canSwitchCamera () {
    return canSwitchCamera;
  }

  public boolean isRemoteVideoActive () {
    return remoteVideoState != VideoState.INACTIVE;
  }

  public boolean isRemoteVideoVisible () {
    return remoteVideoState == VideoState.ACTIVE;
  }

  public boolean isRemoteVideoPaused () {
    return remoteVideoState == VideoState.PAUSED;
  }

  public boolean hasLocalVideo () {
    return capture != null;
  }

  public boolean hasAnyVideo () {
    return hasLocalVideo() || isRemoteVideoActive();
  }

  public void markCameraDenied () {
    isCameraDenied = true;
    notifyLocalVideoChanged();
  }

  public boolean consumeCameraDenied () {
    final boolean isDenied = isCameraDenied;
    isCameraDenied = false;
    return isDenied;
  }

  public boolean hadVideo () {
    return hadVideo;
  }

  public @Nullable CallVideoCapture getCapture () {
    return capture;
  }

  public boolean setCameraEnabled (boolean isEnabled) {
    if (isEnabled && isScreenSharing) {
      setCapture(null);
    }
    isCameraRequested = isEnabled;
    final boolean isSuccess = syncCamera();
    if (!isSuccess) {
      isCameraRequested = false;
    }
    setListeningUiState(capture != null || isCameraRequested);
    notifyLocalVideoChanged();
    return isSuccess;
  }

  private boolean syncCamera () {
    if (isScreenSharing) {
      return true;
    }
    final boolean needCamera = isCameraRequested && UI.isResumed();
    if (needCamera == (capture != null)) {
      updateCaptureState();
      return true;
    }
    if (!needCamera) {
      if (!isCameraRequested) {
        setCapture(null);
      } else {
        updateCaptureState();
      }
      return true;
    }
    final long reopenDelay = CAMERA_REOPEN_DELAY_MS - (SystemClock.uptimeMillis() - cameraReleasedAtMs);
    if (reopenDelay > 0) {
      scheduleCameraReopen(reopenDelay);
      return true;
    }
    final CallVideoCapture capture;
    try {
      capture = new CallVideoCapture(isFrontCamera, this);
    } catch (Throwable t) {
      Log.e(Log.TAG_VOIP, "Unable to start video capture", t);
      return false;
    }
    setCapture(capture);
    return true;
  }

  private void scheduleCameraReopen (long delayMs) {
    if (isCameraReopenScheduled) {
      return;
    }
    isCameraReopenScheduled = true;
    UI.post(() -> {
      isCameraReopenScheduled = false;
      if (isCameraRequested) {
        resyncCamera();
      }
    }, delayMs);
  }

  public boolean startScreenSharing (Intent screenCaptureData) {
    isScreenSharing = true;
    notifyLocalVideoChanged();
    final CallVideoCapture capture;
    try {
      capture = new CallVideoCapture(screenCaptureData, this);
    } catch (Throwable t) {
      Log.e(Log.TAG_VOIP, "Unable to start screen sharing", t);
      isScreenSharing = this.capture != null && this.capture.isScreenCapture();
      notifyLocalVideoChanged();
      return false;
    }
    setCapture(capture);
    return true;
  }

  public void stopScreenSharing () {
    if (isScreenSharing) {
      setCapture(null);
      syncCamera();
      notifyLocalVideoChanged();
    }
  }

  private void setCapture (@Nullable CallVideoCapture newCapture) {
    final CallVideoCapture oldCapture = this.capture;
    if (oldCapture == newCapture) {
      return;
    }
    if (newCapture != null) {
      newCapture.setOutput(localOutput);
      hadVideo = true;
    }
    this.capture = newCapture;
    this.isScreenSharing = newCapture != null && newCapture.isScreenCapture();
    updateCaptureState();
    setListeningUiState(newCapture != null || isCameraRequested);
    if (instance != null) {
      instance.setVideoCapture(newCapture);
    }
    if (oldCapture != null) {
      if (!oldCapture.isScreenCapture()) {
        cameraReleasedAtMs = SystemClock.uptimeMillis();
      }
      oldCapture.performDestroy();
    }
    notifyLocalVideoChanged();
  }

  private void updateCaptureState () {
    if (capture != null) {
      capture.setState(capture.isScreenCapture() || UI.isResumed() ? VideoState.ACTIVE : VideoState.PAUSED);
    }
  }

  private void setListeningUiState (boolean isListening) {
    if (this.isListeningUiState != isListening) {
      this.isListeningUiState = isListening;
      if (isListening) {
        UI.addStateListener(this);
      } else {
        UI.removeStateListener(this);
      }
    }
  }

  @Override
  public void onUiStateChanged (int newState) {
    resyncCamera();
  }

  private void resyncCamera () {
    final boolean isSuccess = syncCamera();
    if (!isSuccess) {
      isCameraRequested = false;
      setListeningUiState(capture != null);
    }
    notifyLocalVideoChanged();
    if (!isSuccess) {
      notifyLocalVideoFailed(false);
    }
  }

  @Override
  public void onCameraOpened (CallVideoCapture capture, boolean isFrontFacing, boolean canSwitchCamera) {
    if (this.capture == capture) {
      this.isFrontCamera = isFrontFacing;
      this.isFrontCameraActive = isFrontFacing;
      this.canSwitchCamera = canSwitchCamera;
      notifyLocalVideoChanged();
    }
  }

  @Override
  public void onCaptureStopped (CallVideoCapture capture, boolean isError) {
    if (this.capture != capture) {
      return;
    }
    final boolean isScreenCapture = capture.isScreenCapture();
    if (isError && !isScreenCapture) {
      isCameraRequested = false;
    }
    setCapture(null);
    if (isScreenCapture) {
      syncCamera();
      notifyLocalVideoChanged();
    }
    if (isError) {
      notifyLocalVideoFailed(isScreenCapture);
    }
  }

  public void switchCamera () {
    if (!isCameraEnabled() || !canSwitchCamera) {
      return;
    }
    isFrontCamera = !isFrontCamera;
    if (capture != null) {
      capture.setFrontCamera(isFrontCamera);
      if (instance != null) {
        instance.onVideoDeviceUpdated();
      }
    }
    notifyLocalVideoChanged();
  }

  public void setOutputs (@Nullable Object localOutput, @Nullable Object remoteOutput) {
    if (this.localOutput != localOutput) {
      this.localOutput = localOutput;
      if (capture != null) {
        capture.setOutput(localOutput);
      }
    }
    if (this.remoteOutput != remoteOutput) {
      this.remoteOutput = remoteOutput;
      if (instance != null) {
        instance.setIncomingVideoOutput(remoteOutput);
      }
    }
  }

  public void removeOutput (Object output) {
    setOutputs(localOutput == output ? null : localOutput, remoteOutput == output ? null : remoteOutput);
  }

  public void attachInstance (VoIPInstance instance) {
    this.instance = instance;
    instance.setIncomingVideoOutput(remoteOutput);
  }

  public void detachInstance (VoIPInstance instance) {
    if (this.instance == instance) {
      instance.setIncomingVideoOutput(null);
      instance.setVideoCapture(null);
      this.instance = null;
      setRemoteVideoState(VideoState.INACTIVE);
    }
  }

  public void setRemoteVideoState (@VideoState int videoState) {
    if (this.remoteVideoState != videoState) {
      this.remoteVideoState = videoState;
      if (videoState != VideoState.INACTIVE) {
        hadVideo = true;
      }
      for (Listener listener : listeners) {
        listener.onRemoteVideoChanged(this);
      }
    }
  }

  public void reset () {
    if (instance != null) {
      detachInstance(instance);
    }
    isCameraRequested = false;
    setCapture(null);
    setListeningUiState(false);
    isFrontCamera = isFrontCameraActive = true;
    hadVideo = false;
    isCameraDenied = false;
    setRemoteVideoState(VideoState.INACTIVE);
  }

  private void notifyLocalVideoChanged () {
    for (Listener listener : listeners) {
      listener.onLocalVideoChanged(this);
    }
  }

  private void notifyLocalVideoFailed (boolean isScreenCapture) {
    for (Listener listener : listeners) {
      listener.onLocalVideoFailed(this, isScreenCapture);
    }
  }
}
