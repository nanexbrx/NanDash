package com.goldendash.launcher;

import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;

/** Konteks OpenGL ES 3 di atas SurfaceTexture, atau di luar layar bila window null. Milik satu thread. */
final class GlSurface {
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surface = EGL14.EGL_NO_SURFACE;

    /** Lempar RuntimeException bila GPU atau drivernya tidak sanggup. */
    GlSurface(Object window, int w, int h) {
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] v = new int[2];
            if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, v, 0, v, 1)) throw fail("display");
            EGLConfig cfg = null;
            // Tepi halus (MSAA 4×) bila ada; murah di GPU berbasis tile seperti Mali dan PowerVR.
            int[][] tries = {{4, 24}, {4, 16}, {0, 24}, {0, 16}};
            for (int[] k : tries) {
                cfg = choose(k[0], k[1], window == null);
                if (cfg != null) break;
            }
            if (cfg == null) throw fail("config");
            context = EGL14.eglCreateContext(display, cfg, EGL14.EGL_NO_CONTEXT,
                    new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
            if (context == null || context == EGL14.EGL_NO_CONTEXT) throw fail("context");
            surface = window == null
                    ? EGL14.eglCreatePbufferSurface(display, cfg, new int[] {EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE}, 0)
                    : EGL14.eglCreateWindowSurface(display, cfg, window, new int[] {EGL14.EGL_NONE}, 0);
            if (surface == null || surface == EGL14.EGL_NO_SURFACE) throw fail("surface");
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) throw fail("current");
        } catch (RuntimeException e) {
            release();
            throw e;
        }
    }

    private static IllegalStateException fail(String what) {
        return new IllegalStateException("EGL " + what + " 0x" + Integer.toHexString(EGL14.eglGetError()));
    }

    private EGLConfig choose(int samples, int depth, boolean offscreen) {
        int[] a = {EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT_KHR */,
            EGL14.EGL_SURFACE_TYPE, offscreen ? EGL14.EGL_PBUFFER_BIT : EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, depth,
            EGL14.EGL_SAMPLE_BUFFERS, samples > 0 ? 1 : 0, EGL14.EGL_SAMPLES, samples, EGL14.EGL_NONE};
        EGLConfig[] c = new EGLConfig[1];
        int[] n = new int[1];
        return EGL14.eglChooseConfig(display, a, 0, c, 0, 1, n, 0) && n[0] > 0 ? c[0] : null;
    }

    /** Ukuran permukaan yang sebenarnya; bisa berbeda dari yang diminta setelah tampilan diubah ukurannya. */
    int width() {
        return size(EGL14.EGL_WIDTH);
    }

    int height() {
        return size(EGL14.EGL_HEIGHT);
    }

    private int size(int what) {
        int[] v = new int[1];
        return EGL14.eglQuerySurface(display, surface, what, v, 0) ? v[0] : 0;
    }

    boolean swap() {
        return EGL14.eglSwapBuffers(display, surface);
    }

    void release() {
        if (display == EGL14.EGL_NO_DISPLAY) return;
        // eglTerminate tidak dipanggil: display-nya dipakai bersama seluruh tampilan aplikasi ini.
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        if (surface != null && surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
        if (context != null && context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
        surface = EGL14.EGL_NO_SURFACE;
        context = EGL14.EGL_NO_CONTEXT;
        display = EGL14.EGL_NO_DISPLAY;
    }
}
