package org.openme.app;
import java.nio.charset.StandardCharsets;
final class NativeEngine {
    static { System.loadLibrary("localchat"); }
    interface Callback { void onToken(byte[] whole); }
    native byte[] generate(byte[] path, byte[][] roles, byte[][] texts, int context, int limit, int threads, float temp, boolean fast, Callback callback);
    native void reset();
    native void cancel();
    native void close();
    static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }
}
