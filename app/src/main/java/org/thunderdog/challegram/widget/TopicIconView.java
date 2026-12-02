package org.thunderdog.challegram.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.component.sticker.StickerSmallView;
import org.thunderdog.challegram.component.sticker.TGStickerObj;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.loader.gif.GifFile;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;

import me.vkryl.core.ColorUtils;

public class TopicIconView extends FrameLayout {
  private final Tdlib tdlib;
  private final StickerSmallView stickerView;
  private final Paint hashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

  private int color = TGTopic.defaultIconColor();
  private boolean backgroundVisible = true;
  private @Nullable String letter;
  private long emojiId;
  private boolean emojiInitialized;

  public TopicIconView (Context context, Tdlib tdlib, int emojiPaddingDp, float hashSizeDp) {
    super(context);
    this.tdlib = tdlib;
    setWillNotDraw(false);
    hashPaint.setTextSize(Screen.dp(hashSizeDp));
    hashPaint.setTextAlign(Paint.Align.CENTER);
    hashPaint.setFakeBoldText(true);
    stickerView = new StickerSmallView(context, Screen.dp(emojiPaddingDp));
    stickerView.init(tdlib);
    addView(stickerView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
  }

  public void setColor (int color) {
    if (this.color != color) {
      this.color = color;
      invalidate();
    }
  }

  public void setBackgroundVisible (boolean visible) {
    if (this.backgroundVisible != visible) {
      this.backgroundVisible = visible;
      invalidate();
    }
  }

  public void setLetter (@Nullable String name) {
    String newLetter = null;
    if (name != null) {
      String trimmed = name.trim();
      if (!trimmed.isEmpty()) {
        newLetter = new String(Character.toChars(Character.toUpperCase(trimmed.codePointAt(0))));
      }
    }
    if (!java.util.Objects.equals(letter, newLetter)) {
      letter = newLetter;
      invalidate();
    }
  }

  public void setEmoji (long emojiId, @Nullable TGStickerObj sticker) {
    if (emojiInitialized && this.emojiId == emojiId && sticker == null) {
      return;
    }
    emojiInitialized = true;
    this.emojiId = emojiId;
    if (emojiId == 0) {
      stickerView.setSticker(null);
    } else if (sticker != null) {
      stickerView.setSticker(sticker);
    } else {
      stickerView.setSticker(null);
      tdlib.send(new TdApi.GetCustomEmojiStickers(new long[] {emojiId}), (stickers, error) -> {
        if (error != null) {
          Log.e("Unable to load topic icon emoji %d: %s", emojiId, TD.toErrorString(error));
        } else if (stickers.stickers.length > 0) {
          tdlib.ui().post(() -> {
            if (this.emojiId == emojiId) {
              TdApi.Sticker loaded = stickers.stickers[0];
              TGStickerObj obj = new TGStickerObj(tdlib, loaded, null, loaded.fullType);
              obj.setPreviewOptimizationMode(GifFile.OptimizationMode.EMOJI_PREVIEW);
              stickerView.setSticker(obj);
            }
          });
        }
      });
    }
    invalidate();
  }

  @Override
  protected void onAttachedToWindow () {
    super.onAttachedToWindow();
    stickerView.attach();
  }

  @Override
  protected void onDetachedFromWindow () {
    super.onDetachedFromWindow();
    stickerView.detach();
  }

  @Override
  protected void dispatchDraw (Canvas c) {
    float cx = getMeasuredWidth() / 2f, cy = getMeasuredHeight() / 2f;
    if (backgroundVisible) {
      c.drawCircle(cx, cy, Math.min(cx, cy), Paints.fillingPaint(ColorUtils.color(255, color)));
    }
    if (emojiId == 0) {
      hashPaint.setColor(Theme.getColor(backgroundVisible ? ColorId.white : ColorId.iconLight));
      c.drawText(letter != null ? letter : "#", cx, cy - (hashPaint.descent() + hashPaint.ascent()) / 2f, hashPaint);
    }
    super.dispatchDraw(c);
  }
}
