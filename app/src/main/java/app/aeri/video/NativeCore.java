package app.aeri.video;

final class NativeCore {
    static { System.loadLibrary("aeri_core"); }
    static native String request(String directory,String body,String token);
    static native void equalize(java.nio.ByteBuffer samples,int bytes,int rate,int channels,float[] gains);
}
