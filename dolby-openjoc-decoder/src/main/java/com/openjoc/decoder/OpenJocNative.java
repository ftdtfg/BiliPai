package com.openjoc.decoder;

/**
 * JNI bridge to libopenjoc_jni.so (OpenJOC 0.22.0 streaming 7.1.2 decoder).
 */
public final class OpenJocNative {

    static {
        System.loadLibrary("openjoc_jni");
    }

    private OpenJocNative() {
    }

    public static native long nativeCreate(String layout);

    public static native float[] nativePushPacket(
            long handle, byte[] packetBytes, long ptsSamples, boolean discontinuity);

    public static native float[] nativeDrain(long handle);

    public static native void nativeReset(long handle);

    public static native int nativeGetSampleRate(long handle);

    public static native int nativeGetChannelCount(long handle);

    public static native void nativeDestroy(long handle);
}
