@file:JvmName("CallVideoCaptures")

package tgx.flavor

import org.telegram.messenger.voip.VideoCapturerDevice
import org.thunderdog.challegram.voip.CallVideoCapture

fun createCallVideoCaptureCallback(
  callback: CallVideoCapture.NativeCallback
): Any? = object : VideoCapturerDevice.Callback {
  override fun onCameraOpened(isFrontFacing: Boolean, canSwitchCamera: Boolean) =
    callback.onCameraOpened(isFrontFacing, canSwitchCamera)

  override fun onCaptureStopped(isError: Boolean) =
    callback.onCaptureStopped(isError)
}
