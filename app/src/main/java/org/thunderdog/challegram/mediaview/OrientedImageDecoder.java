package org.thunderdog.challegram.mediaview;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.exifinterface.media.ExifInterface;

import com.davemorrissey.labs.subscaleview.decoder.ImageDecoder;
import com.davemorrissey.labs.subscaleview.decoder.SkiaImageDecoder;

public class OrientedImageDecoder implements ImageDecoder {
  @Override
  public Bitmap decode (Context context, Uri uri) throws Exception {
    int orientation = OrientedImageRegionDecoder.getFlippedOrientation(uri);
    if (orientation == ExifInterface.ORIENTATION_NORMAL) {
      return new SkiaImageDecoder().decode(context, uri);
    }
    return OrientedImageRegionDecoder.applyOrientation(new SkiaImageDecoder(Bitmap.Config.ARGB_8888).decode(context, uri), orientation);
  }
}
