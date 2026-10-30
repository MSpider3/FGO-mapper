package io.github.fgomapper.spike

import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES20
import android.view.Surface
import timber.log.Timber

/**
 * Throwaway S0-4 spike: can Waydroid's GLES feed one EGL context into both an ImageReader
 * (detection) and a MediaCodec input surface (recording)? Also checks a SurfaceTexture
 * (the VirtualDisplay's target in the real pipeline) can be created and updated.
 * Run: `adb shell am broadcast -a io.github.fgomapper.SPIKE_GL`. Results go to `FgoMapper/Spike`.
 */
object GlSpike {
    private const val TAG = "FgoMapper/Spike"
    private const val EGL_RECORDABLE_ANDROID = 0x3142
    private const val W = 1280
    private const val H = 720

    fun run() = Thread({
        try {
            runOnThisThread()
        } catch (e: Throwable) {
            Timber.tag(TAG).e(e, "GL spike failed")
        }
    }, "GlSpike").start()

    private fun runOnThisThread() {
        val log = Timber.tag(TAG)
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        check(EGL14.eglInitialize(dpy, ver, 0, ver, 1)) { "eglInitialize" }
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        EGL14.eglChooseConfig(dpy, attribs, 0, configs, 0, 1, n, 0)
        log.i("GL: EGL %d.%d, recordable configs=%d", ver[0], ver[1], n[0])
        check(n[0] > 0) { "no EGL_RECORDABLE_ANDROID config" }
        val config = configs[0]!!
        val ctx = EGL14.eglCreateContext(dpy, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)

        val reader = ImageReader.newInstance(W, H, PixelFormat.RGBA_8888, 2)
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        log.i("GL: encoder %s", codec.name)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val encSurface = codec.createInputSurface()
        codec.start()

        val none = intArrayOf(EGL14.EGL_NONE)
        val readerEgl = EGL14.eglCreateWindowSurface(dpy, config, reader.surface, none, 0)
        val encEgl = EGL14.eglCreateWindowSurface(dpy, config, encSurface, none, 0)

        // SurfaceTexture on an external OES texture, fed by a Canvas: stands in for the VirtualDisplay.
        EGL14.eglMakeCurrent(dpy, readerEgl, readerEgl, ctx)
        log.i("GL: renderer=%s, OES external=%s", GLES20.glGetString(GLES20.GL_RENDERER),
            GLES20.glGetString(GLES20.GL_EXTENSIONS).contains("GL_OES_EGL_image_external"))
        val tex = IntArray(1).also { GLES20.glGenTextures(1, it, 0) }[0]
        val st = SurfaceTexture(tex).apply { setDefaultBufferSize(W, H) }
        val stSurface = Surface(st)
        stSurface.lockCanvas(null).also { it.drawColor(android.graphics.Color.RED) }.let { stSurface.unlockCanvasAndPost(it) }
        Thread.sleep(50)
        st.updateTexImage()
        log.i("GL: SurfaceTexture updateTexImage ok, ts=%d", st.timestamp)

        val info = MediaCodec.BufferInfo()
        var encBytes = 0L
        var encFrames = 0
        var readerFrames = 0
        repeat(30) { i ->
            val c = i / 30f
            EGL14.eglMakeCurrent(dpy, readerEgl, readerEgl, ctx)
            GLES20.glClearColor(c, 0f, 1 - c, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            EGL14.eglSwapBuffers(dpy, readerEgl)
            reader.acquireLatestImage()?.let { readerFrames++; it.close() }

            EGL14.eglMakeCurrent(dpy, encEgl, encEgl, ctx)
            GLES20.glClearColor(c, 0f, 1 - c, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            EGLExt.eglPresentationTimeANDROID(dpy, encEgl, i * 33_333_333L)
            EGL14.eglSwapBuffers(dpy, encEgl)

            while (true) {
                val idx = codec.dequeueOutputBuffer(info, 10_000)
                if (idx < 0) break
                if (info.size > 0) { encBytes += info.size; encFrames++ }
                codec.releaseOutputBuffer(idx, false)
            }
        }
        log.i("GL: RESULT readerFrames=%d/30 encodedFrames=%d encodedBytes=%d", readerFrames, encFrames, encBytes)

        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(dpy, readerEgl); EGL14.eglDestroySurface(dpy, encEgl)
        EGL14.eglDestroyContext(dpy, ctx); EGL14.eglTerminate(dpy)
        stSurface.release(); st.release(); codec.stop(); codec.release(); encSurface.release(); reader.close()
    }
}
