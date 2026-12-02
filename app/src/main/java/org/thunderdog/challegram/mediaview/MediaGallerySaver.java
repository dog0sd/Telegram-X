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
package org.thunderdog.challegram.mediaview;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.mediaview.data.MediaItem;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibFilesManager;
import org.thunderdog.challegram.tool.UI;

public final class MediaGallerySaver {
  private MediaGallerySaver () { }

  public static void save (BaseActivity context, Tdlib tdlib, MediaItem item) {
    final TdApi.File file = item.getTargetFile();
    if (file == null) {
      return;
    }
    final int galleryType = item.isAnimatedAvatar() || item.isGifType() ? U.TYPE_GIF : item.isVideo() ? U.TYPE_VIDEO : U.TYPE_PHOTO;
    tdlib.files().isFileLoadedAndExists(file, isLoadedAndExists -> {
      if (isLoadedAndExists) {
        UI.post(() -> U.copyToGallery(context, file.local.path, galleryType));
      } else if (item.canBeSavedAfterDownload()) {
        tdlib.files().downloadFileSync(file, TdlibFilesManager.PRIORITY_USER_REQUEST_DOWNLOAD, -1, downloaded ->
          UI.post(() -> U.copyToGallery(context, downloaded.local.path, galleryType)), null, null);
      }
    });
  }
}
