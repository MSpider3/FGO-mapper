package io.github.fgomapper.capture

import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.media.ImageReader
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import io.github.lib_automata.Size
import java.util.concurrent.CountDownLatch

/**
 * The single VirtualDisplay renders into [inputSurface] (a SurfaceTexture); the GL thread copies
 * frames to each target (docs/capture-and-recording.md §2). S2 has one target, the detection
 * ImageReader; S6 adds the encoder surface as a second target on the same context.
 */
class GlFanout(
    source: Size,
    detection: Size,
    /** A GL-thread failure; called on the GL thread, capture should stop. */
    private val onError: (Throwable) -> Unit,
) : AutoCloseable {
    private val thread = HandlerThread("GlThread").apply { start() }
    private val handler = Handler(thread.looper)

    private lateinit var egl: EglCore
    private lateinit var rect: FullFrameRect
    private lateinit var surfaceTexture: SurfaceTexture
    private var texture = 0
    private val texMatrix = FloatArray(16)

    private lateinit var readerEgl: EGLSurface
    private lateinit var reader: ImageReader
    private var detectionSize = detection
    private val readerLock = Any()

    private var lastDraw = 0L
    private var drawPending = false
    private val drawRunnable = Runnable { guarded { drawDetection() } }

    /** GL thread only. A frame message posted before [close] can still arrive after it. */
    private var closed = false

    /** Give this to `createVirtualDisplay`. */
    lateinit var inputSurface: Surface
        private set

    init {
        onGl {
            egl = EglCore()
            createReader(detection)
            rect = FullFrameRect()
            texture = rect.createTexture()
            surfaceTexture = SurfaceTexture(texture).apply {
                setDefaultBufferSize(source.width, source.height)
                setOnFrameAvailableListener({ guarded { onFrame() } }, handler)
            }
            inputSurface = Surface(surfaceTexture)
        }
    }

    /** The detection target, under [readerLock] so a resize can't close it mid-read. */
    fun <T> withReader(block: (ImageReader) -> T): T = synchronized(readerLock) { block(reader) }

    /** Rotation or single-app capture changed the source size (14+ `onCapturedContentResize`). */
    fun resize(source: Size, detection: Size) = onGl {
        surfaceTexture.setDefaultBufferSize(source.width, source.height)
        if (detection != detectionSize) {
            egl.releaseSurface(readerEgl)
            // One lock hold, so a reader thread never sees the closed reader.
            synchronized(readerLock) {
                reader.close()
                createReader(detection)
            }
        }
    }

    @SuppressLint("WrongConstant") // RGBA_8888 is a valid ImageReader format for GL output
    private fun createReader(size: Size) {
        val newReader = ImageReader.newInstance(size.width, size.height, PixelFormat.RGBA_8888, 2)
        synchronized(readerLock) { reader = newReader }
        readerEgl = egl.createWindowSurface(newReader.surface)
        detectionSize = size
        egl.makeCurrent(readerEgl)
    }

    /** Frame callbacks must never throw: an exception on the GL thread kills the app. */
    private fun guarded(block: () -> Unit) {
        if (closed) return
        try {
            block()
        } catch (e: Exception) {
            closed = true
            onError(e)
        }
    }

    private fun onFrame() {
        // Always latch, or the VirtualDisplay stalls waiting for its buffer back.
        surfaceTexture.updateTexImage()
        // Detection needs ≤ 10 fps; a delayed draw keeps the last frame of an animation.
        val next = lastDraw + DETECTION_INTERVAL_MS
        if (SystemClock.uptimeMillis() >= next) {
            drawDetection()
        } else if (!drawPending) {
            drawPending = true
            handler.postAtTime(drawRunnable, next)
        }
    }

    private fun drawDetection() {
        drawPending = false
        lastDraw = SystemClock.uptimeMillis()
        surfaceTexture.getTransformMatrix(texMatrix)
        egl.makeCurrent(readerEgl)
        rect.draw(texture, texMatrix, detectionSize.width, detectionSize.height)
        // SurfaceTexture time is System.nanoTime-based; it becomes Image.timestamp for the stale-frame rule.
        egl.swap(readerEgl, surfaceTexture.timestamp.takeIf { it != 0L } ?: System.nanoTime())
    }

    override fun close() {
        onGl {
            closed = true
            handler.removeCallbacks(drawRunnable)
            surfaceTexture.setOnFrameAvailableListener(null)
            inputSurface.release()
            surfaceTexture.release()
            rect.release()
            egl.releaseSurface(readerEgl)
            synchronized(readerLock) { reader.close() }
            egl.release()
        }
        thread.quitSafely()
    }

    /** Runs [block] on the GL thread and waits; GL state must only be touched there. No-op once the thread quit. */
    private fun onGl(block: () -> Unit) {
        var error: Throwable? = null
        val done = CountDownLatch(1)
        val posted = handler.post {
            try {
                block()
            } catch (e: Throwable) {
                error = e
            } finally {
                done.countDown()
            }
        }
        // A quit looper drops the message; waiting would hang the caller (main thread: ANR).
        if (!posted) return
        done.await()
        error?.let { throw it }
    }

    private companion object {
        const val DETECTION_INTERVAL_MS = 100L
    }
}
