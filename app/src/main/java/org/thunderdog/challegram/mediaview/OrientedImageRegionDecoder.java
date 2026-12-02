package org.thunderdog.challegram.mediaview;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Picture;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;

import androidx.exifinterface.media.ExifInterface;

import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView;
import com.davemorrissey.labs.subscaleview.decoder.ImageRegionDecoder;
import com.davemorrissey.labs.subscaleview.decoder.SkiaImageRegionDecoder;

import org.thunderdog.challegram.U;

public class OrientedImageRegionDecoder implements ImageRegionDecoder {
  private ImageRegionDecoder decoder;
  private int orientation = ExifInterface.ORIENTATION_NORMAL;
  private int sourceWidth, sourceHeight;

  private static final String FILE_PREFIX = ContentResolver.SCHEME_FILE + "://";

  static int getFlippedOrientation (Uri uri) {
    String uriString = uri.toString();
    int orientation = U.getExifOrientation(uriString.startsWith(FILE_PREFIX) ? uriString.substring(FILE_PREFIX.length()) : uriString);
    return U.isExifFlipped(orientation) ? orientation : ExifInterface.ORIENTATION_NORMAL;
  }

  static Bitmap applyOrientation (Bitmap source, int orientation) {
    Matrix matrix = U.exifMatrix(source.getWidth(), source.getHeight(), orientation);
    RectF bounds = new RectF(0, 0, source.getWidth(), source.getHeight());
    matrix.mapRect(bounds);
    matrix.postTranslate(-bounds.left, -bounds.top);
    int width = Math.round(bounds.width());
    int height = Math.round(bounds.height());
    Bitmap bitmap;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && SubsamplingScaleImageView.getPreferredBitmapConfig() == Bitmap.Config.HARDWARE) {
      Picture picture = new Picture();
      picture.beginRecording(width, height).drawBitmap(source, matrix, null);
      picture.endRecording();
      bitmap = Bitmap.createBitmap(picture, width, height, Bitmap.Config.HARDWARE);
    } else {
      bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
      new Canvas(bitmap).drawBitmap(source, matrix, null);
    }
    source.recycle();
    return bitmap;
  }

  @Override
  public Point init (Context context, Uri uri) throws Exception {
    orientation = getFlippedOrientation(uri);
    if (orientation == ExifInterface.ORIENTATION_NORMAL) {
      decoder = new SkiaImageRegionDecoder();
      return decoder.init(context, uri);
    }
    decoder = new SkiaImageRegionDecoder(Bitmap.Config.ARGB_8888);
    Point size = decoder.init(context, uri);
    sourceWidth = size.x;
    sourceHeight = size.y;
    return U.isExifRotated(orientation) ? new Point(size.y, size.x) : size;
  }

  @Override
  public Bitmap decodeRegion (Rect rect, int sampleSize) {
    if (orientation == ExifInterface.ORIENTATION_NORMAL) {
      return decoder.decodeRegion(rect, sampleSize);
    }
    return applyOrientation(decoder.decodeRegion(toSourceRect(rect), sampleSize), orientation);
  }

  private Rect toSourceRect (Rect rect) {
    return switch (orientation) {
      case ExifInterface.ORIENTATION_FLIP_HORIZONTAL ->
        new Rect(sourceWidth - rect.right, rect.top, sourceWidth - rect.left, rect.bottom);
      case ExifInterface.ORIENTATION_FLIP_VERTICAL ->
        new Rect(rect.left, sourceHeight - rect.bottom, rect.right, sourceHeight - rect.top);
      case ExifInterface.ORIENTATION_TRANSPOSE ->
        new Rect(rect.top, rect.left, rect.bottom, rect.right);
      case ExifInterface.ORIENTATION_TRANSVERSE ->
        new Rect(sourceWidth - rect.bottom, sourceHeight - rect.right, sourceWidth - rect.top, sourceHeight - rect.left);
      default ->
        rect;
    };
  }

  @Override
  public boolean isReady () {
    return decoder != null && decoder.isReady();
  }

  @Override
  public void recycle () {
    if (decoder != null) {
      decoder.recycle();
    }
  }
}
