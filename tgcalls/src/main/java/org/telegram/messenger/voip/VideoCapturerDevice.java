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
package org.telegram.messenger.voip;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Display;
import android.view.OrientationEventListener;
import android.view.Surface;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;

import org.webrtc.Camera1Enumerator;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraEnumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.CapturerObserver;
import org.webrtc.ContextUtils;
import org.webrtc.Logging;
import org.webrtc.ScreenCapturerAndroid;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.VideoCapturer;
import org.webrtc.VideoFrame;

@Keep
public final class VideoCapturerDevice implements CameraVideoCapturer.CameraEventsHandler {
  @Keep
  public interface Callback {
    void onCameraOpened (boolean isFrontFacing, boolean canSwitchCamera);
    void onCaptureStopped (boolean isError);
  }

  private static final String TAG = "VideoCapturerDevice";
  private static final String DEVICE_ID_BACK = "back";

  private static final int CAPTURE_WIDTH = 1280;
  private static final int CAPTURE_HEIGHT = 720;
  private static final int CAPTURE_FPS = 30;
  private static final int LOW_END_CAPTURE_WIDTH = 640;
  private static final int LOW_END_CAPTURE_HEIGHT = 480;
  private static final int LOW_END_CAPTURE_FPS = 24;
  private static final int LOW_END_MAX_CPU_COUNT = 4;
  private static final int SCREEN_CAPTURE_MAX_SIZE = 1000;
  private static final int SCREEN_CAPTURE_FPS = 15;
  private static final int SCREEN_CAPTURE_ALIGNMENT = 16;

  private static final int VIDEO_STATE_ACTIVE = 2;

  private static final int FULL_TURN = 360;
  private static final int QUARTER_TURN = 90;
  private static final int ORIENTATION_HYSTERESIS = 15;

  private final HandlerThread thread;
  private final Handler handler;

  private final Object releaseLock = new Object();
  private boolean isReleased;
  private volatile @Nullable Callback callback;

  private @Nullable VideoCapturer capturer;
  private @Nullable CapturerObserver capturerObserver;
  private @Nullable SurfaceTextureHelper textureHelper;
  private @Nullable String deviceName;
  private boolean isFrontFacing, canSwitchCamera;
  private final boolean isScreencast;
  private @Nullable Intent screenCaptureData;
  private int captureWidth = CAPTURE_WIDTH, captureHeight = CAPTURE_HEIGHT, captureFps = CAPTURE_FPS;
  private boolean isActive, isCapturing, isStopDispatched, freezeRecoveryAttempted, isScreenCaptureConsumed;
  private volatile boolean isFrameDeliveryPaused;

  private final Handler mainHandler = new Handler(Looper.getMainLooper());
  private @Nullable DeviceOrientationTracker orientationTracker;
  private @Nullable DisplayManager screenDisplayManager;
  private @Nullable DisplayManager.DisplayListener screenDisplayListener;
  private volatile int deviceRotation, displayRotation;
  private volatile boolean isFrameFrontFacing;

  private final class DeviceOrientationTracker implements DisplayManager.DisplayListener {
    private final DisplayManager displayManager;
    private final OrientationEventListener orientationListener;
    private int snappedOrientation = OrientationEventListener.ORIENTATION_UNKNOWN;

    DeviceOrientationTracker (Context context) {
      this.displayManager = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
      this.orientationListener = new OrientationEventListener(context) {
        @Override
        public void onOrientationChanged (int orientation) {
          onDeviceOrientationChanged(orientation);
        }
      };
    }

    void start () {
      final int rotation = getDisplayRotation();
      displayRotation = rotation;
      deviceRotation = rotation;
      displayManager.registerDisplayListener(this, mainHandler);
      if (orientationListener.canDetectOrientation()) {
        orientationListener.enable();
      }
    }

    void stop () {
      orientationListener.disable();
      displayManager.unregisterDisplayListener(this);
      deviceRotation = displayRotation;
    }

    private int getDisplayRotation () {
      final Display display = displayManager.getDisplay(Display.DEFAULT_DISPLAY);
      if (display == null) {
        return 0;
      }
      switch (display.getRotation()) {
        case Surface.ROTATION_90:
          return QUARTER_TURN;
        case Surface.ROTATION_180:
          return QUARTER_TURN * 2;
        case Surface.ROTATION_270:
          return QUARTER_TURN * 3;
        case Surface.ROTATION_0:
        default:
          return 0;
      }
    }

    private void onDeviceOrientationChanged (int orientation) {
      if (orientation == OrientationEventListener.ORIENTATION_UNKNOWN) {
        return;
      }
      if (snappedOrientation != OrientationEventListener.ORIENTATION_UNKNOWN) {
        int distance = Math.abs(orientation - snappedOrientation) % FULL_TURN;
        distance = Math.min(distance, FULL_TURN - distance);
        if (distance < QUARTER_TURN / 2 + ORIENTATION_HYSTERESIS) {
          return;
        }
      }
      snappedOrientation = ((orientation + QUARTER_TURN / 2) / QUARTER_TURN * QUARTER_TURN) % FULL_TURN;
      deviceRotation = (FULL_TURN - snappedOrientation) % FULL_TURN;
    }

    @Override
    public void onDisplayAdded (int displayId) { }

    @Override
    public void onDisplayRemoved (int displayId) { }

    @Override
    public void onDisplayChanged (int displayId) {
      if (displayId == Display.DEFAULT_DISPLAY) {
        displayRotation = getDisplayRotation();
        if (snappedOrientation == OrientationEventListener.ORIENTATION_UNKNOWN) {
          deviceRotation = displayRotation;
        }
      }
    }
  }

  private final class GuardedObserver implements CapturerObserver {
    private final CapturerObserver target;
    private final boolean correctRotation;

    GuardedObserver (CapturerObserver target, boolean correctRotation) {
      this.target = target;
      this.correctRotation = correctRotation;
    }

    private VideoFrame withDeviceRotation (VideoFrame frame) {
      final int delta = (deviceRotation - displayRotation + FULL_TURN) % FULL_TURN;
      if (!correctRotation || delta == 0) {
        return frame;
      }
      final int correction = isFrameFrontFacing ? delta : FULL_TURN - delta;
      return new VideoFrame(frame.getBuffer(), (frame.getRotation() + correction) % FULL_TURN, frame.getTimestampNs());
    }

    @Override
    public void onCapturerStarted (boolean success) {
      if (!success) {
        handler.post(() -> onCaptureFailed("Capturer failed to start"));
      }
    }

    @Override
    public void onCapturerStopped () { }

    @Override
    public void onFrameCaptured (VideoFrame frame) {
      if (isFrameDeliveryPaused) {
        return;
      }
      synchronized (releaseLock) {
        if (!isReleased) {
          target.onFrameCaptured(withDeviceRotation(frame));
        }
      }
    }
  }

  @Keep
  public VideoCapturerDevice (boolean isScreencast) {
    this.isScreencast = isScreencast;
    thread = new HandlerThread(TAG);
    thread.start();
    handler = new Handler(thread.getLooper());
  }

  private static native CapturerObserver nativeGetJavaVideoCapturerObserver (long ptr);

  @Keep
  public void setCallback (@Nullable Intent screenCaptureData, @Nullable Callback callback) {
    this.screenCaptureData = screenCaptureData;
    this.callback = callback;
  }

  @Keep
  public void init (long nativePtr, String deviceId) {
    final boolean useFrontCamera = !DEVICE_ID_BACK.equals(deviceId);
    final CapturerObserver observer = new GuardedObserver(nativeGetJavaVideoCapturerObserver(nativePtr), !isScreencast);
    handler.post(() -> open(observer, useFrontCamera));
  }

  @Keep
  public void onStateChanged (long nativePtr, int state) {
    final boolean isActive = state == VIDEO_STATE_ACTIVE;
    handler.post(() -> {
      if (this.isActive != isActive) {
        this.isActive = isActive;
        freezeRecoveryAttempted = false;
        updateCapturing();
      }
    });
  }

  @Keep
  public void onAspectRatioRequested (float aspectRatio) { }

  @Keep
  public void onDestroy () {
    synchronized (releaseLock) {
      isReleased = true;
    }
    callback = null;
    handler.post(() -> {
      isActive = false;
      releaseCapturer();
      thread.quitSafely();
    });
  }

  private boolean isReleased () {
    synchronized (releaseLock) {
      return isReleased;
    }
  }

  private void releaseCapturer () {
    if (isCapturing) {
      isCapturing = false;
      stopCapture();
    }
    if (capturer != null) {
      capturer.dispose();
      capturer = null;
    }
    if (textureHelper != null) {
      textureHelper.dispose();
      textureHelper = null;
    }
    deviceName = null;
    stopOrientationTracking();
    stopScreenSizeTracking();
  }

  private void startOrientationTracking (Context context) {
    if (orientationTracker != null) {
      return;
    }
    final DeviceOrientationTracker tracker = new DeviceOrientationTracker(context);
    orientationTracker = tracker;
    mainHandler.post(tracker::start);
  }

  private void stopOrientationTracking () {
    final DeviceOrientationTracker tracker = orientationTracker;
    if (tracker != null) {
      orientationTracker = null;
      mainHandler.post(tracker::stop);
    }
  }

  private void stopScreenSizeTracking () {
    if (screenDisplayManager != null && screenDisplayListener != null) {
      screenDisplayManager.unregisterDisplayListener(screenDisplayListener);
    }
    screenDisplayManager = null;
    screenDisplayListener = null;
  }

  private void dispatchCameraOpened () {
    final Callback callback = this.callback;
    if (callback != null && !isReleased()) {
      callback.onCameraOpened(isFrontFacing, canSwitchCamera);
    }
  }

  private void dispatchStopped (boolean isError) {
    if (isStopDispatched) {
      return;
    }
    isStopDispatched = true;
    final Callback callback = this.callback;
    if (callback != null && !isReleased()) {
      callback.onCaptureStopped(isError);
    }
  }

  private void onCaptureFailed (String reason) {
    if (isCapturing) {
      Logging.e(TAG, reason);
      dispatchStopped(true);
    }
  }

  private static boolean isLowEndDevice (Context context) {
    final ActivityManager activityManager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
    return (activityManager != null && activityManager.isLowRamDevice()) || Runtime.getRuntime().availableProcessors() <= LOW_END_MAX_CPU_COUNT;
  }

  private static CameraEnumerator newCameraEnumerator (Context context) {
    if (Camera2Enumerator.isSupported(context)) {
      return new Camera2Enumerator(context);
    }
    return new Camera1Enumerator(true);
  }

  private static @Nullable String findDeviceName (CameraEnumerator enumerator, String[] deviceNames, boolean useFrontCamera) {
    String fallbackDeviceName = null;
    for (String deviceName : deviceNames) {
      if (enumerator.isFrontFacing(deviceName) == useFrontCamera) {
        return deviceName;
      }
      if (fallbackDeviceName == null) {
        fallbackDeviceName = deviceName;
      }
    }
    return fallbackDeviceName;
  }

  private static boolean hasBothFacings (CameraEnumerator enumerator, String[] deviceNames) {
    boolean hasFront = false, hasBack = false;
    for (String deviceName : deviceNames) {
      if (enumerator.isFrontFacing(deviceName)) {
        hasFront = true;
      } else if (enumerator.isBackFacing(deviceName)) {
        hasBack = true;
      }
    }
    return hasFront && hasBack;
  }

  private void open (CapturerObserver observer, boolean useFrontCamera) {
    if (isReleased()) {
      return;
    }
    final Context context = ContextUtils.getApplicationContext();
    if (context == null) {
      Logging.e(TAG, "Application context is not initialized");
      dispatchStopped(true);
      return;
    }
    try {
      if (screenCaptureData != null) {
        openScreen(context, observer, screenCaptureData);
      } else {
        openCamera(context, observer, useFrontCamera);
      }
    } catch (RuntimeException e) {
      Logging.e(TAG, "Unable to open video source", e);
      releaseCapturer();
      dispatchStopped(true);
    }
  }

  private void openCamera (Context context, CapturerObserver observer, boolean useFrontCamera) {
    if (isLowEndDevice(context)) {
      captureWidth = LOW_END_CAPTURE_WIDTH;
      captureHeight = LOW_END_CAPTURE_HEIGHT;
      captureFps = LOW_END_CAPTURE_FPS;
    }
    final CameraEnumerator enumerator = newCameraEnumerator(context);
    final String[] deviceNames = enumerator.getDeviceNames();
    final String deviceName = findDeviceName(enumerator, deviceNames, useFrontCamera);
    if (deviceName == null) {
      Logging.e(TAG, "No camera available");
      dispatchStopped(true);
      return;
    }
    canSwitchCamera = hasBothFacings(enumerator, deviceNames);
    final boolean isFrontFacing = enumerator.isFrontFacing(deviceName);
    if (deviceName.equals(this.deviceName)) {
      dispatchCameraOpened();
      return;
    }
    final CapturerObserver activeObserver = this.capturerObserver != null ? this.capturerObserver : observer;
    if (capturer instanceof CameraVideoCapturer && isCapturing) {
      ((CameraVideoCapturer) capturer).switchCamera(new CameraVideoCapturer.CameraSwitchHandler() {
        @Override
        public void onCameraSwitchDone (boolean isFrontCamera) {
          isFrameFrontFacing = isFrontCamera;
          handler.post(() -> {
            VideoCapturerDevice.this.deviceName = deviceName;
            VideoCapturerDevice.this.isFrontFacing = isFrontFacing;
            dispatchCameraOpened();
          });
        }

        @Override
        public void onCameraSwitchError (String errorDescription) {
          Logging.e(TAG, "Camera switch failed: " + errorDescription);
          handler.post(VideoCapturerDevice.this::dispatchCameraOpened);
        }
      }, deviceName);
      return;
    }
    releaseCapturer();
    this.deviceName = deviceName;
    this.isFrontFacing = isFrontFacing;
    this.isFrameFrontFacing = isFrontFacing;
    initializeCapturer(context, activeObserver, enumerator.createCapturer(deviceName, this));
    startOrientationTracking(context);
    dispatchCameraOpened();
  }

  private void openScreen (Context context, CapturerObserver observer, Intent screenCaptureData) {
    if (capturer != null) {
      return;
    }
    final DisplayManager displayManager = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
    final Point captureSize = getScreenSize(displayManager);
    captureWidth = captureSize.x;
    captureHeight = captureSize.y;
    captureFps = SCREEN_CAPTURE_FPS;
    initializeCapturer(context, observer, new ScreenCapturerAndroid(screenCaptureData, new MediaProjection.Callback() {
      @Override
      public void onStop () {
        handler.post(() -> dispatchStopped(false));
      }
    }));
    final DisplayManager.DisplayListener listener = new DisplayManager.DisplayListener() {
      @Override
      public void onDisplayAdded (int displayId) { }

      @Override
      public void onDisplayRemoved (int displayId) { }

      @Override
      public void onDisplayChanged (int displayId) {
        if (displayId == Display.DEFAULT_DISPLAY) {
          handler.post(() -> updateScreenCaptureSize(displayManager));
        }
      }
    };
    screenDisplayManager = displayManager;
    screenDisplayListener = listener;
    displayManager.registerDisplayListener(listener, mainHandler);
  }

  private void updateScreenCaptureSize (DisplayManager displayManager) {
    if (isReleased() || capturer == null || screenDisplayListener == null) {
      return;
    }
    try {
      final Point size = getScreenSize(displayManager);
      if (size.x != captureWidth || size.y != captureHeight) {
        captureWidth = size.x;
        captureHeight = size.y;
        if (isCapturing) {
          capturer.changeCaptureFormat(captureWidth, captureHeight, captureFps);
        }
      }
    } catch (RuntimeException e) {
      Logging.e(TAG, "Unable to update screen capture size", e);
    }
  }

  @SuppressWarnings("deprecation")
  private static Point getScreenSize (DisplayManager displayManager) {
    final Display display = displayManager.getDisplay(Display.DEFAULT_DISPLAY);
    if (display == null) {
      throw new IllegalStateException("Default display is unavailable");
    }
    final Point screenSize = new Point();
    display.getRealSize(screenSize);
    return getScreenCaptureSize(screenSize.x, screenSize.y);
  }

  private static Point getScreenCaptureSize (int width, int height) {
    int divisor = gcd(width, height);
    int stepX = width / divisor;
    int stepY = height / divisor;
    for (int multiplier = Math.min(SCREEN_CAPTURE_MAX_SIZE / stepX, SCREEN_CAPTURE_MAX_SIZE / stepY); multiplier > 0; multiplier--) {
      int x = stepX * multiplier;
      int y = stepY * multiplier;
      if (x % SCREEN_CAPTURE_ALIGNMENT == 0 && y % SCREEN_CAPTURE_ALIGNMENT == 0) {
        return new Point(x, y);
      }
    }
    float scale = Math.min(1f, (float) SCREEN_CAPTURE_MAX_SIZE / Math.max(width, height));
    return new Point(alignSize(width * scale), alignSize(height * scale));
  }

  private static int gcd (int a, int b) {
    return b == 0 ? a : gcd(b, a % b);
  }

  private static int alignSize (float size) {
    return Math.max(SCREEN_CAPTURE_ALIGNMENT, (int) (size / SCREEN_CAPTURE_ALIGNMENT) * SCREEN_CAPTURE_ALIGNMENT);
  }

  private void initializeCapturer (Context context, CapturerObserver observer, VideoCapturer capturer) {
    final SurfaceTextureHelper textureHelper = SurfaceTextureHelper.create(TAG, CallEglBase.getContext());
    if (textureHelper == null) {
      capturer.dispose();
      throw new IllegalStateException("Unable to create SurfaceTextureHelper");
    }
    this.capturer = capturer;
    this.capturerObserver = observer;
    this.textureHelper = textureHelper;
    capturer.initialize(textureHelper, context, observer);
    updateCapturing();
  }

  private void updateCapturing () {
    if (capturer == null) {
      return;
    }
    if (screenCaptureData != null) {
      updateScreenCapturing();
      return;
    }
    if (isCapturing == isActive) {
      return;
    }
    isCapturing = isActive;
    if (isActive) {
      startCapture();
    } else {
      stopCapture();
    }
  }

  private void updateScreenCapturing () {
    isFrameDeliveryPaused = !isActive;
    if (isActive && !isScreenCaptureConsumed) {
      isScreenCaptureConsumed = true;
      isCapturing = true;
      startCapture();
    }
  }

  private void startCapture () {
    try {
      capturer.startCapture(captureWidth, captureHeight, captureFps);
    } catch (RuntimeException e) {
      Logging.e(TAG, "Failed to start capture", e);
      isCapturing = false;
      dispatchStopped(true);
    }
  }

  private void stopCapture () {
    try {
      capturer.stopCapture();
    } catch (InterruptedException e) {
      Logging.e(TAG, "Interrupted while stopping capture", e);
      Thread.currentThread().interrupt();
    } catch (RuntimeException e) {
      Logging.e(TAG, "Failed to stop capture", e);
    }
  }

  @Override
  public void onCameraError (String errorDescription) {
    handler.post(() -> onCaptureFailed("Camera error: " + errorDescription));
  }

  @Override
  public void onCameraDisconnected () {
    handler.post(() -> onCaptureFailed("Camera disconnected"));
  }

  @Override
  public void onCameraFreezed (String errorDescription) {
    handler.post(() -> {
      if (!isCapturing) {
        return;
      }
      if (freezeRecoveryAttempted) {
        onCaptureFailed("Camera freezed: " + errorDescription);
        return;
      }
      Logging.w(TAG, "Camera freezed, restarting capture: " + errorDescription);
      freezeRecoveryAttempted = true;
      stopCapture();
      startCapture();
    });
  }

  @Override
  public void onCameraOpening (String cameraName) { }

  @Override
  public void onFirstFrameAvailable () { }

  @Override
  public void onCameraClosed () { }
}
