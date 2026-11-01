package io.github.fgomapper.capture

import io.github.fate_grand_automata.imaging.DroidCvPattern
import io.github.fate_grand_automata.imaging.use
import io.github.lib_automata.Pattern
import io.github.lib_automata.ScreenshotService
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * FGA's [ScreenshotService] over the GlFanout detection target, so ScreenshotManager and
 * ImageMatcher work unchanged. Same frame handling as FGA's deleted MediaProjectionScreenshotService:
 * `acquireLatestImage() == null` means "screen unchanged", and the previous frame is reused.
 * Unlike it, pulling is [refresh]'s job, not [takeScreenshot]'s.
 * Grayscale only; nothing in the mapper matches in colour.
 */
class CaptureFrames(private val fanout: GlFanout) : ScreenshotService {
    private val lock = Any()
    private val bufferMat = Mat()
    private val grayMat = Mat()
    private val gray = DroidCvPattern(grayMat, ownsMat = false)
    private var grayOf = 0L
    private var closed = false

    /** Bumps on every new frame; 0 = no frame yet. Lets the classifier skip an unchanged screen. */
    @Volatile
    var frameId = 0L
        private set

    /** Capture time of the current frame, `System.nanoTime` base. */
    @Volatile
    var frameNanos = Long.MIN_VALUE
        private set

    /** Pulls the newest drawn frame, if there is one. */
    fun refresh() = synchronized(lock) {
        check(!closed) { "capture stopped" }
        // All under the reader lock: closing the reader (stop, resize) frees its acquired Images,
        // and the buffer wrapped below is native memory.
        fanout.withReader { reader ->
            reader.acquireLatestImage()?.use { image ->
                val plane = image.planes[0]
                // Wraps the buffer without copying; copyTo detaches it before the Image closes.
                Mat(image.height, image.width, CvType.CV_8UC4, plane.buffer, plane.rowStride.toLong()).use { it.copyTo(bufferMat) }
                frameNanos = image.timestamp
                frameId++
            }
        }
    }

    /** The frame from the last [refresh]: the worker pulls once, so [frameId] names what is matched. */
    override fun takeScreenshot(): Pattern = synchronized(lock) {
        check(!closed) { "capture stopped" }
        check(frameId > 0) { "no frame captured yet" }
        if (grayOf != frameId) {
            Imgproc.cvtColor(bufferMat, grayMat, Imgproc.COLOR_RGBA2GRAY)
            grayOf = frameId
        }
        gray
    }

    // Recording is GlFanout's encoder target (S6), never a second display.
    override fun startRecording(): AutoCloseable? = null

    override fun close() = synchronized(lock) {
        closed = true
        bufferMat.release()
        grayMat.release()
    }
}
