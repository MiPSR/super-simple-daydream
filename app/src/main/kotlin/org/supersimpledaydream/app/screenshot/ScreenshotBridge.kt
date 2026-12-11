package org.supersimpledaydream.app.screenshot

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.util.Log
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Screenshots over MediaProjection.
 *
 * The consent is granted once from the 2D settings ("Enable
 * screenshots"); the projection is kept alive by the input service and
 * each home + volume up combo mirrors the screen for a moment into an
 * ImageReader and stores a PNG in Pictures/SuperSimpleDaydream.
 */
object ScreenshotBridge {
    private const val TAG = "SsdScreenshot"

    @Volatile
    private var consentData: Intent? = null

    @Volatile
    private var projection: MediaProjection? = null

    private val captureInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    private val executor = Executors.newSingleThreadExecutor()
    private val handlerThread = HandlerThread("ssd-shot").also { it.start() }
    private val handler = Handler(handlerThread.looper)

    /**
     * Called by the input service after it entered the mediaProjection
     * foreground state with the consent result.
     */
    fun enable(context: Context, consent: Intent) {        consentData = consent
        executor.execute {
            try {
                stopProjection()
                val manager = context.getSystemService(MediaProjectionManager::class.java)
                projection = manager.getMediaProjection(android.app.Activity.RESULT_OK, consent)
                Log.i(TAG, "screenshot projection ready")
            } catch (e: Exception) {
                Log.w(TAG, "cannot create the projection", e)
                projection = null
            }
        }
    }

    fun isReady(): Boolean = projection != null

    /** Releases the projection when the input service dies. */
    fun shutdown() {
        executor.execute { stopProjection() }
    }

    /**
     * Mirrors the screen briefly, saves a PNG and reports its display
     * name, or null when capture failed. Only one capture runs at a
     * time; concurrent requests are dropped.
     */
    fun captureAsync(context: Context, onDone: (String?) -> Unit) {
        val mediaProjection = projection
        if (mediaProjection == null) {
            onDone(null)
            return
        }
        if (!captureInFlight.compareAndSet(false, true)) {
            return
        }
        executor.execute {
            var display: VirtualDisplay? = null
            var reader: ImageReader? = null
            try {
                val metrics = DisplayMetrics()
                context.display?.getRealMetrics(metrics)
                    ?: context.getSystemService(DisplayManager::class.java)
                        .getDisplay(0).getRealMetrics(metrics)

                val latch = CountDownLatch(1)
                reader = ImageReader.newInstance(
                    metrics.widthPixels,
                    metrics.heightPixels,
                    android.graphics.PixelFormat.RGBA_8888,
                    2,
                )
                reader.setOnImageAvailableListener({ latch.countDown() }, handler)

                display = mediaProjection.createVirtualDisplay(
                    "ssd-screenshot",
                    metrics.widthPixels,
                    metrics.heightPixels,
                    metrics.densityDpi,
                    0,
                    reader.surface,
                    null,
                    handler,
                )

                // The mirror needs a moment to produce its first frame.
                if (!latch.await(1, TimeUnit.SECONDS)) {
                    throw IllegalStateException("no frame from the mirror")
                }

                val image = reader.acquireLatestImage()
                    ?: throw IllegalStateException("frame already consumed")
                val name = savePng(context, image)
                image.close()
                onDone(name)
            } catch (e: Exception) {
                Log.w(TAG, "capture failed", e)
                onDone(null)
            } finally {
                display?.release()
                reader?.close()
                captureInFlight.set(false)
            }
        }
    }

    private fun savePng(context: Context, image: Image): String {
        val bitmap = imageToBitmap(image)
        val name = "daydream_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SuperSimpleDaydream")
        }
        val uri: Uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("cannot insert into MediaStore")
        context.contentResolver.openOutputStream(uri)?.use { stream: OutputStream ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                throw IllegalStateException("PNG encode failed")
            }
        } ?: throw IllegalStateException("cannot open the output stream")
        bitmap.recycle()
        return name
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val width = image.width
        val height = image.height

        // The mirror may pad rows; copy through a padded bitmap and crop.
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + rowPadding / pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        val bitmap = Bitmap.createBitmap(padded, 0, 0, width, height)
        if (bitmap != padded) padded.recycle()
        return bitmap
    }

    private fun stopProjection() {
        projection?.stop()
        projection = null
    }
}
