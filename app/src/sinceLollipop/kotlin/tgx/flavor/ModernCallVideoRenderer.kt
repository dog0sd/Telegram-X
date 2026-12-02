@file:JvmName("CallVideoRenderers")

package tgx.flavor

import android.content.Context
import android.view.View
import org.telegram.messenger.voip.CallEglBase
import org.thunderdog.challegram.Log
import org.thunderdog.challegram.voip.CallVideoRenderer
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

private class SurfaceCallVideoRenderer(
  private val view: SurfaceViewRenderer
) : CallVideoRenderer {
  override fun getView(): View = view

  override fun getSink(): Any = view

  override fun setMirror(isMirror: Boolean) = view.setMirror(isMirror)

  override fun clearImage() = view.clearImage()

  override fun performDestroy() = view.release()
}

fun isCallVideoRendererSupported(): Boolean = true

fun createCallVideoRenderer(
  context: Context,
  isOverlay: Boolean
): CallVideoRenderer? {
  val view = SurfaceViewRenderer(context)
  return try {
    view.init(CallEglBase.getContext(), null)
    view.setScalingType(
      RendererCommon.ScalingType.SCALE_ASPECT_FILL,
      if (isOverlay) RendererCommon.ScalingType.SCALE_ASPECT_FILL else RendererCommon.ScalingType.SCALE_ASPECT_FIT
    )
    view.setEnableHardwareScaler(true)
    if (isOverlay) {
      view.setZOrderMediaOverlay(true)
    }
    SurfaceCallVideoRenderer(view)
  } catch (t: RuntimeException) {
    Log.e(Log.TAG_VOIP, "Unable to initialize video renderer", t)
    view.release()
    null
  }
}
