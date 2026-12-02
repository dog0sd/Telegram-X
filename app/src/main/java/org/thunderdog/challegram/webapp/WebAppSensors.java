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
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;

import androidx.annotation.Nullable;

import org.json.JSONObject;


public final class WebAppSensors {
  public interface Emitter {
    void emit (String eventType, @Nullable JSONObject data);
  }

  private static final String ACCELEROMETER = "accelerometer";
  private static final String GYROSCOPE = "gyroscope";
  private static final String DEVICE_ORIENTATION = "device_orientation";

  private final @Nullable SensorManager manager;
  private final Emitter emitter;

  private @Nullable Listener accelerometer, gyroscope, orientation;
  private boolean isPaused;

  public WebAppSensors (Context context, Emitter emitter) {
    this.manager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
    this.emitter = emitter;
  }

  private abstract class Listener implements SensorEventListener {
    final String name;
    final Sensor sensor;
    final long intervalMs;
    long lastEmitTime;

    Listener (String name, Sensor sensor, long intervalMs) {
      this.name = name;
      this.sensor = sensor;
      this.intervalMs = intervalMs;
    }

    void register () {
      if (manager != null) {
        manager.registerListener(this, sensor, (int) Math.min(intervalMs * 1000, SensorManager.SENSOR_DELAY_NORMAL));
      }
    }

    void unregister () {
      if (manager != null) {
        manager.unregisterListener(this);
      }
    }

    @Override
    public final void onSensorChanged (SensorEvent event) {
      long now = SystemClock.uptimeMillis();
      if (now - lastEmitTime < intervalMs) {
        return;
      }
      lastEmitTime = now;
      try {
        emitter.emit(name + "_changed", toJson(event.values));
      } catch (Throwable ignored) { }
    }

    abstract JSONObject toJson (float[] values) throws Exception;

    @Override
    public void onAccuracyChanged (Sensor sensor, int accuracy) { }
  }

  private static long refreshRate (@Nullable JSONObject data) {
    return Math.max(20, Math.min(1000, data != null ? data.optLong("refresh_rate", 1000) : 1000));
  }

  private @Nullable Sensor sensor (int type) {
    return manager != null ? manager.getDefaultSensor(type) : null;
  }

  private static JSONObject xyz (float x, float y, float z) throws Exception {
    return new JSONObject()
      .put("x", x)
      .put("y", y)
      .put("z", z);
  }

  private void emitFailed (String name) {
    try {
      emitter.emit(name + "_failed", new JSONObject().put("error", "UNSUPPORTED"));
    } catch (Throwable ignored) { }
  }

  public void startAccelerometer (@Nullable JSONObject data) {
    stopAccelerometer(false);
    Sensor sensor = sensor(Sensor.TYPE_ACCELEROMETER);
    if (sensor == null) {
      emitFailed(ACCELEROMETER);
      return;
    }
    accelerometer = new Listener(ACCELEROMETER, sensor, refreshRate(data)) {
      @Override
      JSONObject toJson (float[] values) throws Exception {
        return xyz(-values[0], -values[1], -values[2]);
      }
    };
    start(accelerometer);
  }

  public void stopAccelerometer (boolean notify) {
    accelerometer = stop(accelerometer, ACCELEROMETER, notify);
  }

  public void startGyroscope (@Nullable JSONObject data) {
    stopGyroscope(false);
    Sensor sensor = sensor(Sensor.TYPE_GYROSCOPE);
    if (sensor == null) {
      emitFailed(GYROSCOPE);
      return;
    }
    gyroscope = new Listener(GYROSCOPE, sensor, refreshRate(data)) {
      @Override
      JSONObject toJson (float[] values) throws Exception {
        return xyz(values[0], values[1], values[2]);
      }
    };
    start(gyroscope);
  }

  public void stopGyroscope (boolean notify) {
    gyroscope = stop(gyroscope, GYROSCOPE, notify);
  }

  public void startDeviceOrientation (@Nullable JSONObject data) {
    stopDeviceOrientation(false);
    boolean needAbsolute = data != null && data.optBoolean("need_absolute", false);
    Sensor sensor = needAbsolute ? null : sensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
    boolean isAbsolute = sensor == null;
    if (sensor == null) {
      sensor = sensor(Sensor.TYPE_ROTATION_VECTOR);
    }
    if (sensor == null) {
      emitFailed(DEVICE_ORIENTATION);
      return;
    }
    final float[] rotationMatrix = new float[9];
    final float[] angles = new float[3];
    orientation = new Listener(DEVICE_ORIENTATION, sensor, refreshRate(data)) {
      @Override
      JSONObject toJson (float[] values) throws Exception {
        SensorManager.getRotationMatrixFromVector(rotationMatrix, values);
        SensorManager.getOrientation(rotationMatrix, angles);
        return new JSONObject()
          .put("absolute", isAbsolute)
          .put("alpha", -angles[0])
          .put("beta", -angles[1])
          .put("gamma", angles[2]);
      }
    };
    start(orientation);
  }

  public void stopDeviceOrientation (boolean notify) {
    orientation = stop(orientation, DEVICE_ORIENTATION, notify);
  }

  private void start (Listener listener) {
    if (!isPaused) {
      listener.register();
    }
    emitter.emit(listener.name + "_started", null);
  }

  private @Nullable Listener stop (@Nullable Listener listener, String name, boolean notify) {
    if (listener != null) {
      listener.unregister();
    }
    if (notify) {
      if (listener != null) {
        emitter.emit(name + "_stopped", null);
      } else {
        emitFailed(name);
      }
    }
    return null;
  }

  public void setPaused (boolean isPaused) {
    if (this.isPaused == isPaused) {
      return;
    }
    this.isPaused = isPaused;
    for (Listener listener : new Listener[] {accelerometer, gyroscope, orientation}) {
      if (listener != null) {
        if (isPaused) {
          listener.unregister();
        } else {
          listener.register();
        }
      }
    }
  }

  public void release () {
    stopAccelerometer(false);
    stopGyroscope(false);
    stopDeviceOrientation(false);
  }
}
