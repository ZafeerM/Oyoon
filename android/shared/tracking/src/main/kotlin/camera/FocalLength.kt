package oyoon.tracking.camera

import android.hardware.camera2.CameraCharacteristics
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import kotlin.math.max
import kotlin.math.min

/**
 * Focal length of [cameraInfo]'s camera in pixels of a [streamWidth] x [streamHeight] stream
 * (sensor orientation), or null if the camera does not report it.
 *
 * focal mm / sensor width mm gives pixels of the full sensor. The stream is the active sensor
 * area scaled down, cropped top and bottom (or at the sides) when its shape differs, so the
 * side it keeps whole sets the scale. Rotating the image does not change the focal length.
 */
@OptIn(ExperimentalCamera2Interop::class)
fun focalLengthPx(cameraInfo: CameraInfo, streamWidth: Int, streamHeight: Int): Double? {
    val camera2 = Camera2CameraInfo.from(cameraInfo)
    val focalMm = camera2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
        ?.firstOrNull() ?: return null
    val physical = camera2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
    val pixelArray = camera2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: return null
    val active = camera2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return null
    if (focalMm <= 0f || physical.width <= 0f || active.width() <= 0 || active.height() <= 0) return null

    val focalSensorPx = focalMm.toDouble() / physical.width * pixelArray.width
    val streamLong = max(streamWidth, streamHeight).toDouble()
    val streamShort = min(streamWidth, streamHeight).toDouble()
    val activeLong = max(active.width(), active.height()).toDouble()
    val activeShort = min(active.width(), active.height()).toDouble()
    val scale =
        if (streamLong / streamShort >= activeLong / activeShort) streamLong / activeLong // wider: top/bottom cropped
        else streamShort / activeShort // narrower: sides cropped
    return focalSensorPx * scale
}
