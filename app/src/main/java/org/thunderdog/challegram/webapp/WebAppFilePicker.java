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

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.View;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.component.attach.MediaBottomBar;
import org.thunderdog.challegram.component.attach.MediaBottomBaseController;
import org.thunderdog.challegram.component.attach.MediaBottomFilesController;
import org.thunderdog.challegram.component.attach.MediaBottomGalleryController;
import org.thunderdog.challegram.component.attach.MediaLayout;
import org.thunderdog.challegram.component.attach.MediaLayoutManager;
import org.thunderdog.challegram.core.Background;
import org.thunderdog.challegram.data.InlineResult;
import org.thunderdog.challegram.filegen.PhotoGenerationInfo;
import org.thunderdog.challegram.loader.ImageFile;
import org.thunderdog.challegram.loader.ImageGalleryFile;
import org.thunderdog.challegram.loader.ImageReader;
import org.thunderdog.challegram.mediaview.MediaSpoilerSendDelegate;
import org.thunderdog.challegram.mediaview.MediaViewController;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.unsorted.AppContext;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import me.vkryl.core.StringUtils;

public class WebAppFilePicker extends MediaLayoutManager {
  private static final int MAX_PHOTO_SIZE = 2560;

  public WebAppFilePicker (ViewController<?> context) {
    super(context);
  }

  private static final class Request {
    private final ValueCallback<Uri[]> callback;
    private boolean isResolved, isCollecting;

    Request (ValueCallback<Uri[]> callback) {
      this.callback = callback;
    }

    boolean markResolved () {
      if (isResolved) {
        return false;
      }
      isResolved = true;
      return true;
    }

    void cancel () {
      if (!isCollecting && markResolved()) {
        callback.onReceiveValue(null);
      }
    }
  }

  public void open (WebChromeClient.FileChooserParams params, ValueCallback<Uri[]> callback) {
    Request request = new Request(callback);
    if (openingMediaLayout || (currentMediaLayout != null && currentMediaLayout.isVisible())) {
      request.cancel();
      return;
    }
    boolean allowMultiple = params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;
    boolean mediaOnly = isMediaOnly(params.getAcceptTypes());
    if (params.isCaptureEnabled()) {
      openCamera(request);
    } else {
      openMediaLayout(request, allowMultiple, mediaOnly);
    }
  }

  private static boolean isMediaOnly (@Nullable String[] acceptTypes) {
    if (acceptTypes == null) {
      return false;
    }
    boolean hasAny = false;
    for (String rawType : acceptTypes) {
      for (String type : rawType.split(",")) {
        type = type.trim().toLowerCase();
        if (type.isEmpty()) {
          continue;
        }
        hasAny = true;
        boolean isMedia = type.startsWith("image/") || type.startsWith("video/") ||
          type.equals(".jpg") || type.equals(".jpeg") || type.equals(".png") || type.equals(".webp") ||
          type.equals(".gif") || type.equals(".heic") || type.equals(".mp4") || type.equals(".mov") || type.equals(".webm");
        if (!isMedia) {
          return false;
        }
      }
    }
    return hasAny;
  }

  private void openCamera (Request request) {
    context.openInAppCamera(new ViewController.CameraOpenOptions()
      .allowSystem(false)
      .ignoreAnchor(true)
      .closeListener(request::cancel)
      .setMediaEditorDelegates(null, null, new MediaSpoilerSendDelegate() {
        @Override
        public boolean sendSelectedItems (View view, ArrayList<ImageFile> images, TdApi.MessageSendOptions options, boolean disableMarkdown, boolean asFiles, boolean showCaptionAboveMedia, boolean hasSpoiler) {
          List<ImageGalleryFile> files = new ArrayList<>();
          for (ImageFile image : images) {
            if (image instanceof ImageGalleryFile) {
              files.add((ImageGalleryFile) image);
            }
          }
          resolve(request, files, null);
          context.context().forceCloseCamera();
          return true;
        }
      })
    );
  }

  private void openMediaLayout (Request request, boolean allowMultiple, boolean mediaOnly) {
    waitPermissionsForOpen(hasMedia -> {
      final MediaLayout mediaLayout = new MediaLayout(context) {
        @Override
        public int getCameraButtonOffset () {
          return 0;
        }
      };
      mediaLayout.setStandalonePicker(request::cancel);
      mediaLayout.setSingleMediaMode(!allowMultiple);
      mediaLayout.setDisallowGallerySystemPicker(true);
      mediaLayout.setFilesControllerDelegate(new MediaBottomFilesController.Delegate() {
        @Override
        public boolean showRestriction (View view, int rightId) {
          return false;
        }

        @Override
        public void onFilesSelected (ArrayList<InlineResult<?>> results, boolean needShowKeyboard) {
          resolve(request, null, results);
          mediaLayout.hide(false);
        }
      });
      mediaLayout.setMediaViewControllerArgumentsEditor(args -> {
        args
          .setSendButtonIcon(R.drawable.baseline_check_circle_24)
          .setFlag(MediaViewController.Args.FLAG_DISALLOW_SET_DESTRUCTION_TIMER)
          .setFlag(MediaViewController.Args.FLAG_DISALLOW_SEND_BUTTON_HAPTIC_MENU);
        if (!allowMultiple) {
          args.setFlag(MediaViewController.Args.FLAG_DISALLOW_MULTI_SELECTION_MEDIA);
        }
        return args;
      });
      mediaLayout.setItemsAdapter(new MediaLayout.ItemsAdapter() {
        @Override
        public MediaBottomBar.BarItem[] getBottomBarItems () {
          if (mediaOnly) {
            return new MediaBottomBar.BarItem[] {
              new MediaBottomBar.BarItem(R.drawable.baseline_image_24, R.string.Gallery, ColorId.attachPhoto)
            };
          }
          return new MediaBottomBar.BarItem[] {
            new MediaBottomBar.BarItem(R.drawable.baseline_image_24, R.string.Gallery, ColorId.attachPhoto),
            new MediaBottomBar.BarItem(R.drawable.baseline_insert_drive_file_24, R.string.File, ColorId.attachFile)
          };
        }

        @Override
        public int getDefaultItemIndex () {
          return 0;
        }

        @Override
        public MediaBottomBaseController<?> createControllerForIndex (int index) {
          return index == 0 ? new MediaBottomGalleryController(mediaLayout) : new MediaBottomFilesController(mediaLayout);
        }

        @Override
        public boolean needBottomBar () {
          return !mediaOnly;
        }
      });
      mediaLayout.init(MediaLayout.MODE_CUSTOM_ADAPTER, null);

      final List<ImageGalleryFile> collected = new ArrayList<>();
      mediaLayout.setCallback(new MediaLayout.MediaGalleryCallback() {
        @Override
        public void onSendVideo (ImageGalleryFile file, boolean isFirst) {
          collect(file, isFirst);
        }

        @Override
        public void onSendPhoto (ImageGalleryFile file, boolean isFirst) {
          collect(file, isFirst);
        }

        private void collect (ImageGalleryFile file, boolean isFirst) {
          if (isFirst) {
            request.isCollecting = true;
            collected.clear();
            UI.post(() -> resolve(request, new ArrayList<>(collected), null));
          }
          collected.add(file);
        }
      });
      if (!hasMedia) {
        mediaLayout.setNoMediaAccess();
      }

      openingMediaLayout = true;
      mediaLayout.preload(() -> {
        if (!context.isDestroyed()) {
          mediaLayout.show(true);
        } else {
          request.cancel();
        }
        openingMediaLayout = false;
      }, 300L);

      currentMediaLayout = mediaLayout;
    });
  }

  private void resolve (Request request, @Nullable List<ImageGalleryFile> galleryFiles, @Nullable List<InlineResult<?>> results) {
    if (!request.markResolved()) {
      return;
    }
    Background.instance().post(() -> {
      List<Uri> uris = new ArrayList<>();
      if (galleryFiles != null) {
        for (ImageGalleryFile file : galleryFiles) {
          Uri uri = toUri(file);
          if (uri != null) {
            uris.add(uri);
          }
        }
      }
      if (results != null) {
        for (InlineResult<?> result : results) {
          Uri uri = toUri(result.getId());
          if (uri != null) {
            uris.add(uri);
          }
        }
      }
      Uri[] value = uris.isEmpty() ? null : uris.toArray(new Uri[0]);
      UI.post(() -> request.callback.onReceiveValue(value));
    });
  }

  private static @Nullable Uri toUri (@Nullable String path) {
    if (StringUtils.isEmpty(path)) {
      return null;
    }
    if (path.startsWith("content://") || path.startsWith("file://")) {
      return Uri.parse(path);
    }
    File file = new File(path);
    if (!file.exists()) {
      return null;
    }
    Uri uri = U.contentUriFromFile(file);
    return uri != null ? uri : Uri.fromFile(file);
  }

  private static @Nullable Uri toUri (ImageGalleryFile file) {
    if (file.isVideo() || PhotoGenerationInfo.isEmpty(file)) {
      return toUri(file.getFilePath());
    }
    try {
      File rendered = renderEditedPhoto(file);
      return rendered != null ? U.contentUriFromFile(rendered) : toUri(file.getFilePath());
    } catch (Throwable t) {
      return toUri(file.getFilePath());
    }
  }

  private static @Nullable File renderEditedPhoto (ImageGalleryFile file) throws Throwable {
    TdApi.InputFileGenerated generated = PhotoGenerationInfo.newFile(file);
    File dir = new File(AppContext.get().getFilesDir(), "media/webapp");
    if (!dir.exists() && !dir.mkdirs()) {
      return null;
    }
    File output = new File(dir, "IMG_" + System.currentTimeMillis() + "_" + file.getId() + ".jpg");
    PhotoGenerationInfo info = new PhotoGenerationInfo(-1, generated.originalPath, output.getPath(), generated.conversion);

    BitmapFactory.Options opts = new BitmapFactory.Options();
    if (!info.isFiltered()) {
      opts.inJustDecodeBounds = true;
      try (InputStream is = U.openInputStream(generated.originalPath)) {
        BitmapFactory.decodeStream(is, null, opts);
      }
      opts.inSampleSize = ImageReader.ceilInSampleSize(opts.outWidth, opts.outHeight, MAX_PHOTO_SIZE, MAX_PHOTO_SIZE);
      opts.inJustDecodeBounds = false;
    }
    opts.inPreferredConfig = Bitmap.Config.ARGB_8888;

    Bitmap bitmap;
    try (InputStream is = U.openInputStream(generated.originalPath)) {
      bitmap = info.readImage(is, opts, generated.originalPath);
    }
    if (bitmap == null) {
      return null;
    }
    if (info.needSpecialProcessing(true)) {
      Bitmap processed = info.process(bitmap, true);
      if (processed == null) {
        bitmap.recycle();
        return null;
      }
      if (processed != bitmap) {
        bitmap.recycle();
        bitmap = processed;
      }
    }
    if (Math.max(bitmap.getWidth(), bitmap.getHeight()) > MAX_PHOTO_SIZE) {
      bitmap = ImageReader.resizeBitmap(bitmap, MAX_PHOTO_SIZE, MAX_PHOTO_SIZE, false, true, true);
    }
    try (FileOutputStream out = new FileOutputStream(output)) {
      bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
    } finally {
      bitmap.recycle();
    }
    return output;
  }

  public static void cleanup () {
    Background.instance().post(() -> {
      File dir = new File(AppContext.get().getFilesDir(), "media/webapp");
      File[] files = dir.listFiles();
      if (files != null) {
        long threshold = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
        for (File f : files) {
          if (f.lastModified() < threshold) {
            f.delete();
          }
        }
      }
    });
  }
}
