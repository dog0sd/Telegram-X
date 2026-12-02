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

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.player.TGPlayerController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibProfileAudioManager;
import org.thunderdog.challegram.widget.ProfileAudioBarView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class ProfileAudioSection implements ProfileAudioBarView.Delegate, TdlibProfileAudioManager.Listener {
  private final ViewController<?> controller;
  private final Tdlib tdlib;
  private final SettingsAdapter adapter;
  private final long userId;
  private final List<TdApi.Audio> audios = new ArrayList<>();
  private @Nullable TdApi.Audio firstAudio;
  private int totalCount;
  private int requestId;
  private boolean isLoadingMore;

  ProfileAudioSection (@NonNull ViewController<?> controller, @NonNull SettingsAdapter adapter, long userId) {
    this.controller = controller;
    this.tdlib = controller.tdlib();
    this.adapter = adapter;
    this.userId = userId;
  }

  static ListItem newItem () {
    return new ListItem(ListItem.TYPE_PROFILE_AUDIO, R.id.btn_profileAudio);
  }

  void subscribe () {
    tdlib.profileAudio().addListener(this);
  }

  void unsubscribe () {
    tdlib.profileAudio().removeListener(this);
  }

  boolean hasItem () {
    return adapter.indexOfViewById(R.id.btn_profileAudio) != -1;
  }

  boolean isDropPlayerAllowed (float dockFactor) {
    return !hasItem() || dockFactor == 1f;
  }

  void setFirstAudio (@Nullable TdApi.Audio firstAudio) {
    boolean changed = getFileId(this.firstAudio) != getFileId(firstAudio);
    this.firstAudio = firstAudio;
    adapter.updateValuedSettingById(R.id.btn_profileAudio);
    if (changed) {
      load();
    }
  }

  void bind (@NonNull ProfileAudioBarView view, float dockFactor) {
    view.setDockFactor(dockFactor);
    List<TdApi.Audio> displayedAudios = getDisplayedAudios();
    view.setProfileAudios(tdlib, userId, displayedAudios, isLoaded() ? totalCount : displayedAudios.size(), this);
  }

  void setDockFactor (@NonNull RecyclerView recyclerView, float dockFactor) {
    int index = adapter.indexOfViewById(R.id.btn_profileAudio);
    RecyclerView.LayoutManager manager = recyclerView.getLayoutManager();
    View view = index != -1 && manager != null ? manager.findViewByPosition(index) : null;
    if (view instanceof ProfileAudioBarView) {
      ((ProfileAudioBarView) view).setDockFactor(dockFactor);
    }
  }

  private static int getFileId (@Nullable TdApi.Audio audio) {
    return audio != null ? audio.audio.id : 0;
  }

  private void load () {
    final int requestId = ++this.requestId;
    isLoadingMore = false;
    if (firstAudio == null) {
      audios.clear();
      totalCount = 0;
      return;
    }
    tdlib.profileAudio().load(userId, 0, TGPlayerController.ProfileAudioSource.LOAD_LIMIT, result -> {
      if (result != null && !controller.isDestroyed() && requestId == this.requestId) {
        audios.clear();
        Collections.addAll(audios, result.audios);
        totalCount = result.totalCount;
        adapter.updateValuedSettingById(R.id.btn_profileAudio);
      }
    });
  }

  private boolean isLoaded () {
    return firstAudio != null && !audios.isEmpty() && audios.get(0).audio.id == firstAudio.audio.id;
  }

  private List<TdApi.Audio> getDisplayedAudios () {
    if (isLoaded()) {
      return new ArrayList<>(audios);
    }
    return firstAudio != null ? Collections.singletonList(firstAudio) : Collections.emptyList();
  }

  private int indexOf (int fileId) {
    for (int i = 0; i < audios.size(); i++) {
      if (audios.get(i).audio.id == fileId) {
        return i;
      }
    }
    return -1;
  }

  @Override
  public void onProfileAudiosChanged (long userId) {
    if (!controller.isDestroyed() && this.userId == userId) {
      load();
    }
  }

  @Override
  public void onProfileAudioClick (int index) {
    List<TdApi.Audio> displayedAudios = getDisplayedAudios();
    if (index >= 0 && index < displayedAudios.size()) {
      tdlib.ui().openProfileAudios(controller, userId, displayedAudios, isLoaded() ? totalCount : -1, index);
    } else if (tdlib.isSelfUserId(userId)) {
      tdlib.ui().pickProfileAudios(controller);
    }
  }

  @Override
  public void onProfileAudioLoadMore () {
    if (isLoadingMore || audios.isEmpty() || audios.size() >= totalCount) {
      return;
    }
    isLoadingMore = true;
    final int requestId = this.requestId;
    tdlib.profileAudio().load(userId, audios.size(), TGPlayerController.ProfileAudioSource.LOAD_LIMIT, result -> {
      if (controller.isDestroyed() || requestId != this.requestId) {
        return;
      }
      isLoadingMore = false;
      if (result == null) {
        return;
      }
      for (TdApi.Audio audio : result.audios) {
        if (indexOf(audio.audio.id) == -1) {
          audios.add(audio);
        }
      }
      totalCount = result.audios.length == 0 ? audios.size() : result.totalCount;
      adapter.updateValuedSettingById(R.id.btn_profileAudio);
    });
  }
}
