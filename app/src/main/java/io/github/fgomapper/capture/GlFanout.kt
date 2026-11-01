package io.github.fgomapper.capture

import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.media.ImageReader
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import io.github.fgomapper.mapper.VideoGeometry
import io.github.lib_automata.Size
import java.util.concurrent.CountDownLatch

/**
 * The single VirtualDisplay renders into [inputSurface] (a SurfaceTexture); the GL thread copies
 * frames to each target (docs/capture-and-recording.md §2): the detection ImageReader always, and
 * while recording the encoder's input surface, on the same context.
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

    /** GL thread only. Letterboxing into the encoder frame follows it. */
    private var sourceSize = source
    private var encoder: EncoderTarget? = null
    private val tickRunnable = Runnable { guarded { tick() } }

    /** Encoder frames: [frames] drawn, [redrawn] of them repeat the last screen, [dropped] slots missed (GL thread late). */
    data class EncoderStats(val frames: Int, val redrawn: Int, val dropped: Int)

    private class EncoderTarget(val surface: EGLSurface, val size: Size, val fps: Int) {
        val startMs = SystemClock.uptimeMillis()
        val startNanos = System.nanoTime()
        var slot = 0L
        var fresh = false
        var frames = 0
        var redrawn = 0
        var dropped = 0
    }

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
        sourceSize = source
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
        encoder?.fresh = true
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

    /**
     * Starts drawing to the encoder's input [surface] ([size] px) at [fps]. Every slot gets a frame,
     * the last screen again if nothing changed, so a still screen records as still video.
     */
    fun startEncoding(surface: Surface, size: Size, fps: Int) = onGl {
        check(encoder == null) { "already encoding" }
        encoder = EncoderTarget(egl.createWindowSurface(surface), size, fps)
        handler.post(tickRunnable)
    }

    /** Stops drawing to the encoder and frees its EGL surface, so the codec can be drained and released. Null if not encoding. */
    fun stopEncoding(): EncoderStats? {
        var stats: EncoderStats? = null
        onGl { stats = detachEncoder() }
        return stats
    }

    private fun detachEncoder(): EncoderStats? {
        val target = encoder ?: return null
        encoder = null
        handler.removeCallbacks(tickRunnable)
        egl.makeCurrent(readerEgl)
        egl.releaseSurface(target.surface)
        return EncoderStats(target.frames, target.redrawn, target.dropped)
    }

    /**
     * One encoder slot. Slots sit on a fixed 1/fps grid from the start, and each frame's time is
     * its slot's, so the file is constant frame rate whatever the VirtualDisplay does (capture doc §2).
     */
    private fun tick() {
        val target = encoder ?: return
        // Late (GL thread busy, or the encoder pushing back on swap): skip the missed slots
        // instead of bunching frames.
        val due = (SystemClock.uptimeMillis() - target.startMs) * target.fps / 1000
        if (due > target.slot) {
            target.dropped += (due - target.slot).toInt()
            target.slot = due
        }
        if (!target.fresh) target.redrawn++
        target.fresh = false
        target.frames++
        surfaceTexture.getTransformMatrix(texMatrix)
        egl.makeCurrent(target.surface)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val box = VideoGeometry.letterbox(sourceSize, target.size)
        rect.draw(texture, texMatrix, box.width, box.height, box.x, box.y)
        // Same System.nanoTime base as the audio timestamps.
        egl.swap(target.surface, target.startNanos + target.slot * 1_000_000_000L / target.fps)
        target.slot++
        handler.postAtTime(tickRunnable, target.startMs + target.slot * 1000 / target.fps)
    }

    override fun close() {
        onGl {
            closed = true
            // The recorder stops encoding first; this only covers a GL failure mid-recording.
            detachEncoder()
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
