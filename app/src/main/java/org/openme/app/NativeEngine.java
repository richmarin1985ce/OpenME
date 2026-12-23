package org.openme.app;
import java.nio.charset.StandardCharsets;
/** One engine instance owns exactly one model; distinct instances can generate independently. */
final class NativeEngine implements AutoCloseable {
    static { System.loadLibrary("localchat"); }
    interface Callback { void onToken(byte[] whole); default void onPhase(String phase){} }
    private long handle = createNative();
    private final Object usage=new Object();
    private static native long createNative();
    private static native byte[] generateNative(long handle, byte[] path, byte[][] roles, byte[][] texts, int context, int limit, int threads, float temp, boolean fast, Callback callback);
    private static native void resetNative(long handle);
    private static native void cancelNative(long handle);
    private static native void unloadNative(long handle);
    private static native void destroyNative(long handle);
    private synchronized long requireHandle(){if(handle==0)throw new IllegalStateException("Model session closed");return handle;}
    byte[] generate(byte[] path,byte[][] roles,byte[][] texts,int context,int limit,int threads,float temp,boolean fast,Callback callback){
        synchronized(usage){return generateNative(requireHandle(),path,roles,texts,context,limit,threads,temp,fast,callback);}
    }
    synchronized void reset(){if(handle!=0)resetNative(handle);}
    synchronized void cancel(){if(handle!=0)cancelNative(handle);}
    // Call only from the owner worker when no generation is running.
    void unload(){synchronized(usage){synchronized(this){if(handle!=0)unloadNative(handle);}}}
    @Override public void close(){synchronized(usage){synchronized(this){if(handle!=0){destroyNative(handle);handle=0;}}}}
    static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }
}
