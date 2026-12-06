package app.rccar

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import app.rccar.proto.SnapshotName
import java.io.ByteArrayOutputStream

/**
 * Saves clean camera frames (no on-screen controls or status) to Photos → Pictures/LHCar.
 * MJPEG cars: the camera's own JPEG bytes, untouched. H.264 cars: the decoded frame read back from
 * the video surface with PixelCopy. No storage permission is needed on Android 10+ (MediaStore).
 */
class Snapshots(private val context: Context) {
    private val thread = HandlerThread("snapshot").apply { start() }
    private val handler = Handler(thread.looper)
    private val lock = Object()
    private var lastJpeg: ByteArray? = null
    private var lastJpegAt = 0L
    @Volatile private var lastH264At = 0L

    /** Called for every MJPEG frame (network thread); keeps a copy of the latest one. */
    fun noteJpeg(data: ByteArray, off: Int, len: Int) = synchronized(lock) {
        lastJpeg = data.copyOfRange(off, off + len)
        lastJpegAt = System.currentTimeMillis()
    }

    fun noteH264() {
        lastH264At = System.currentTimeMillis()
    }

    fun clear() = synchronized(lock) {
        lastJpeg = null
        lastJpegAt = 0L
        lastH264At = 0L
    }

    fun hasVideo(): Boolean = synchronized(lock) { lastJpeg != null } || lastH264At != 0L

    /**
     * Captures the newest frame of whichever stream is active and saves it. [videoWidth]/[videoHeight] are
     * the H.264 frame size (0 if unknown). [done] gets the saved Uri, or null with a reason, on the main thread.
     */
    fun take(surface: SurfaceView, videoWidth: Int, videoHeight: Int, done: (Uri?, String?) -> Unit) {
        val main = Handler(context.mainLooper)
        fun finish(uri: Uri?, err: String?) { main.post { done(uri, err) } }
        val (jpeg, jpegAt) = synchronized(lock) { lastJpeg to lastJpegAt }
        if (jpeg != null && jpegAt >= lastH264At) {
            handler.post { save(jpeg)?.let { finish(it, null) } ?: finish(null, "Couldn't save the photo") }
            return
        }
        if (lastH264At == 0L) return finish(null, "No video yet")
        val w = if (videoWidth > 0) videoWidth else surface.width
        val h = if (videoHeight > 0) videoHeight else surface.height
        if (w <= 0 || h <= 0 || !surface.holder.surface.isValid) return finish(null, "No video yet")
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        PixelCopy.request(surface, bmp, { result ->
            if (result != PixelCopy.SUCCESS) {
                bmp.recycle()
                finish(null, "Couldn't read the video frame")
            } else {
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
                bmp.recycle()
                save(out.toByteArray())?.let { finish(it, null) } ?: finish(null, "Couldn't save the photo")
            }
        }, handler)
    }

    private fun save(jpeg: ByteArray): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, SnapshotName.forTime(System.currentTimeMillis()))
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/LHCar")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: return null
        return try {
            resolver.openOutputStream(uri)!!.use { it.write(jpeg) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    fun shutdown() {
        thread.quitSafely()
    }
}
