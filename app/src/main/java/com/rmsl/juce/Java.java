package com.rmsl.juce;

import android.content.Context;

/**
 * Entry point expected by JUCE 9 on Android.
 * JUCE's JNI_OnLoad registers this native method and its implementation
 * initializes all JUCE JNI classes before Thread::initialiseJUCE().
 */
public final class Java {
    private Java() {}

    public static native void initialiseJUCE(Context context);
}
