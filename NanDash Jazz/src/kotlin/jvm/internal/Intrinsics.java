package kotlin.jvm.internal;

/** Pengganti kecil untuk pustaka Kotlin yang disebut classes.jar sherpa-onnx; hanya dua fungsi ini yang dipakai. */
public final class Intrinsics {
    private Intrinsics() { }

    public static boolean areEqual(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    public static void checkNotNullParameter(Object v, String name) {
        if (v == null) throw new NullPointerException(name);
    }
}
