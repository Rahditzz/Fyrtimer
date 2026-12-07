package android.util;

/**
 * Stub af Androids Base64 til JVM-simuleringen. Appen bruger kun
 * encodeToString/decode med NO_WRAP, saa det er det, der er lavet.
 */
public final class Base64 {

    public static final int NO_WRAP = 2;

    private Base64() {
    }

    public static String encodeToString(byte[] data, int flags) {
        return java.util.Base64.getEncoder().encodeToString(data);
    }

    public static byte[] decode(String text, int flags) {
        return java.util.Base64.getMimeDecoder().decode(text);
    }
}
