@file:JvmName("CallVideoRenderers")

package tgx.flavor

import android.content.Context
import org.thunderdog.challegram.voip.CallVideoRenderer

fun isCallVideoRendererSupported(): Boolean = false

@Suppress("UNUSED_PARAMETER")
fun createCallVideoRenderer(
  context: Context,
  isOverlay: Boolean
): CallVideoRenderer? = null
