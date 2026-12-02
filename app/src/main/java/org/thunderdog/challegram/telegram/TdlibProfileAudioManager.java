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
package org.thunderdog.challegram.telegram;

import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.core.Background;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.tool.UI;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import me.vkryl.core.StringUtils;
import me.vkryl.core.lambda.RunnableData;
import me.vkryl.core.reference.ReferenceList;

public class TdlibProfileAudioManager {
  public interface Listener {
    void onProfileAudiosChanged (long userId);
  }

  private static final int ERROR_CODE_NOT_FOUND = 404;

  private final Tdlib tdlib;
  private final Map<Integer, Boolean> states = new HashMap<>();
  private final Set<Integer> pendingChecks = new HashSet<>();
  private final ReferenceList<Listener> listeners = new ReferenceList<>(true);
  private int myFirstAudioFileId;

  /*package*/ TdlibProfileAudioManager (Tdlib tdlib) {
    this.tdlib = tdlib;
  }

  public void addListener (Listener listener) {
    listeners.add(listener);
  }

  public void removeListener (Listener listener) {
    listeners.remove(listener);
  }

  @UiThread
  private void notifyProfileAudiosChanged (long userId) {
    for (Listener listener : listeners) {
      listener.onProfileAudiosChanged(userId);
    }
  }

  @AnyThread
  public static boolean canBeProfileAudio (@Nullable TdApi.Audio audio) {
    return audio != null && audio.audio != null && audio.audio.remote != null && !StringUtils.isEmpty(audio.audio.remote.id) && audio.audio.remote.isUploadingCompleted;
  }

  @AnyThread
  public @Nullable Boolean isProfileAudio (int fileId) {
    synchronized (states) {
      return states.get(fileId);
    }
  }

  private void setProfileAudio (int fileId, boolean isProfileAudio) {
    synchronized (states) {
      states.put(fileId, isProfileAudio);
    }
  }

  @AnyThread
  public void prefetch (@Nullable TdApi.Audio audio) {
    if (!canBeProfileAudio(audio)) {
      return;
    }
    final int fileId = audio.audio.id;
    synchronized (states) {
      if (states.containsKey(fileId)) {
        return;
      }
    }
    check(fileId);
  }

  @AnyThread
  private void check (int fileId) {
    synchronized (states) {
      if (!pendingChecks.add(fileId)) {
        return;
      }
    }
    tdlib.send(new TdApi.IsProfileAudio(fileId), (ok, error) -> {
      synchronized (states) {
        pendingChecks.remove(fileId);
      }
      if (error != null && error.code != ERROR_CODE_NOT_FOUND) {
        Log.e("Cannot check profile audio %d: %s", fileId, TD.toErrorString(error));
        return;
      }
      setProfileAudio(fileId, error == null);
    });
  }

  @UiThread
  public void add (@NonNull TdApi.Audio audio, @Nullable Runnable onDone) {
    add(new TdApi.InputAudio(new TdApi.InputFileId(audio.audio.id), null, audio.duration, audio.title, audio.performer), onDone);
  }

  @UiThread
  private void add (@NonNull TdApi.InputAudio inputAudio, @Nullable Runnable onDone) {
    tdlib.send(new TdApi.AddProfileAudio(inputAudio), (ok, error) -> {
      if (error != null) {
        UI.showError(error);
        return;
      }
      onAudioAdded(onDone);
    });
  }

  private void onAudioAdded (@Nullable Runnable onDone) {
    final long myUserId = tdlib.myUserId();
    tdlib.send(new TdApi.GetUserProfileAudios(myUserId, 0, 1), (audios, error) -> {
      final TdApi.Audio addedAudio;
      if (error != null) {
        Log.e("Cannot fetch added profile audio: %s", TD.toErrorString(error));
        addedAudio = null;
      } else {
        addedAudio = audios.audios.length > 0 ? audios.audios[0] : null;
      }
      if (addedAudio != null) {
        setProfileAudio(addedAudio.audio.id, true);
      }
      tdlib.ui().post(() -> {
        if (addedAudio != null) {
          tdlib.context().player().onProfileAudioAdded(tdlib, myUserId, addedAudio);
        }
        notifyProfileAudiosChanged(myUserId);
        if (onDone != null) {
          onDone.run();
        }
      });
    });
  }

  @UiThread
  public void addFiles (@NonNull Collection<Uri> uris) {
    if (uris.isEmpty()) {
      return;
    }
    UI.showProgress(Lang.getString(R.string.ProfileMusicUploading), null, 300L);
    Background.instance().post(() -> {
      final List<TdApi.InputAudio> inputAudios = new ArrayList<>(uris.size());
      for (Uri uri : uris) {
        TdApi.InputAudio inputAudio = toInputAudio(uri);
        if (inputAudio != null) {
          inputAudios.add(0, inputAudio);
        }
      }
      final boolean hasUnsupportedFiles = inputAudios.size() < uris.size();
      tdlib.ui().post(() -> addSequentially(inputAudios, 0, 0, hasUnsupportedFiles));
    });
  }

  @UiThread
  private void addSequentially (List<TdApi.InputAudio> inputAudios, int index, int addedCount, boolean hasUnsupportedFiles) {
    if (index == inputAudios.size()) {
      UI.hideProgress();
      if (hasUnsupportedFiles) {
        UI.showToast(R.string.ProfileMusicUnsupportedFile, Toast.LENGTH_LONG);
      } else if (addedCount > 0) {
        UI.showToast(Lang.plural(R.string.ProfileMusicAdded, addedCount), Toast.LENGTH_SHORT);
      }
      return;
    }
    tdlib.send(new TdApi.AddProfileAudio(inputAudios.get(index)), (ok, error) -> {
      if (error != null) {
        UI.showError(error);
        tdlib.ui().post(() -> addSequentially(inputAudios, index + 1, addedCount, hasUnsupportedFiles));
      } else {
        onAudioAdded(() -> addSequentially(inputAudios, index + 1, addedCount + 1, hasUnsupportedFiles));
      }
    });
  }

  @Nullable
  private static TdApi.InputAudio toInputAudio (Uri uri) {
    String path = U.tryResolveFilePath(uri);
    if (StringUtils.isEmpty(path) || !U.canReadFile(path)) {
      path = uri.toString();
    }
    TD.FileInfo info = new TD.FileInfo();
    TdApi.InputFile inputFile = TD.createInputFile(path, null, info);
    TdApi.InputMessageContent content = TD.toInputMessageContent(path, inputFile, info, null, true, false, false, false, false, false);
    if (content instanceof TdApi.InputMessageAudio) {
      return ((TdApi.InputMessageAudio) content).audio;
    }
    return null;
  }

  @UiThread
  public void remove (@NonNull TdApi.Audio audio, @Nullable Runnable onDone) {
    final int fileId = audio.audio.id;
    tdlib.send(new TdApi.RemoveProfileAudio(fileId), (ok, error) -> {
      if (error != null) {
        UI.showError(error);
        return;
      }
      setProfileAudio(fileId, false);
      final long myUserId = tdlib.myUserId();
      tdlib.ui().post(() -> {
        tdlib.context().player().onProfileAudioRemoved(tdlib, myUserId, fileId);
        notifyProfileAudiosChanged(myUserId);
        if (onDone != null) {
          onDone.run();
        }
      });
    });
  }

  @UiThread
  public void move (int fileId, int afterFileId) {
    tdlib.send(new TdApi.SetProfileAudioPosition(fileId, afterFileId), (ok, error) -> {
      if (error != null) {
        UI.showError(error);
      }
      final long myUserId = tdlib.myUserId();
      tdlib.ui().post(() -> notifyProfileAudiosChanged(myUserId));
    });
  }

  @AnyThread
  public void load (long userId, int offset, int limit, @NonNull RunnableData<TdApi.Audios> callback) {
    tdlib.send(new TdApi.GetUserProfileAudios(userId, offset, limit), (audios, error) -> {
      if (error != null) {
        UI.showError(error);
        tdlib.ui().post(() -> callback.runWithData(null));
        return;
      }
      if (tdlib.isSelfUserId(userId)) {
        for (TdApi.Audio audio : audios.audios) {
          setProfileAudio(audio.audio.id, true);
        }
      }
      tdlib.ui().post(() -> callback.runWithData(audios));
    });
  }

  @TdlibThread
  /*package*/ void onUpdateUserFull (TdApi.UpdateUserFullInfo update) {
    if (!tdlib.isSelfUserId(update.userId)) {
      return;
    }
    TdApi.Audio firstAudio = update.userFullInfo.firstProfileAudio;
    int firstAudioFileId = firstAudio != null ? firstAudio.audio.id : 0;
    final List<Integer> staleFileIds;
    synchronized (states) {
      if (myFirstAudioFileId == firstAudioFileId) {
        return;
      }
      myFirstAudioFileId = firstAudioFileId;
      if (firstAudioFileId != 0) {
        states.put(firstAudioFileId, true);
      }
      staleFileIds = new ArrayList<>(states.keySet());
    }
    for (int fileId : staleFileIds) {
      if (fileId != firstAudioFileId) {
        check(fileId);
      }
    }
  }

  @TdlibThread
  /*package*/ void reset () {
    synchronized (states) {
      states.clear();
      pendingChecks.clear();
      myFirstAudioFileId = 0;
    }
  }
}
