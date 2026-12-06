package app.rccar

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.view.TextureView
import app.rccar.proto.SnapshotName
import java.io.ByteArrayOutputStream

/**
 * Saves clean camera frames (no on-screen controls or status) to Photos → Pictures/LHCar.
 * MJPEG cars: the camera's own JPEG bytes, untouched (re-encoded only when the picture is flipped).
 * H.264 cars: the decoded frame read back from the video view. The whole frame is saved, turned the
 * same way as on screen. No storage permission is needed on Android 10+ (MediaStore).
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
     * the H.264 frame size (0 if unknown); [flip] turns the picture 180°. [done] gets the saved Uri, or null
     * with a reason, on the main thread.
     */
    fun take(view: TextureView, videoWidth: Int, videoHeight: Int, flip: Boolean, done: (Uri?, String?) -> Unit) {
        val main = Handler(context.mainLooper)
        fun finish(uri: Uri?, err: String?) { main.post { done(uri, err) } }
        val (jpeg, jpegAt) = synchronized(lock) { lastJpeg to lastJpegAt }
        if (jpeg != null && jpegAt >= lastH264At) {
            handler.post {
                val bytes = if (flip) BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.let { encode(it, true) } else jpeg
                bytes?.let(::save)?.let { finish(it, null) } ?: finish(null, "Couldn't save the photo")
            }
            return
        }
        if (lastH264At == 0L || !view.isAvailable) return finish(null, "No video yet")
        val w = if (videoWidth > 0) videoWidth else view.width
        val h = if (videoHeight > 0) videoHeight else view.height
        // Read on the UI thread (TextureView requirement); the view's own transform is not applied here.
        val bmp = view.getBitmap(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888))
            ?: return finish(null, "Couldn't read the video frame")
        handler.post {
            save(encode(bmp, flip))?.let { finish(it, null) } ?: finish(null, "Couldn't save the photo")
        }
    }

    private fun encode(src: Bitmap, flip: Boolean): ByteArray {
        val bmp = if (flip) {
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(180f) }, false)
                .also { src.recycle() }
        } else src
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
        bmp.recycle()
        return out.toByteArray()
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
