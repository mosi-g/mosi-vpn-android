package com.mosi.vpn

/** JNI bridge to the embedded Rakhsh entry (librakhsh_jni.so). */
object NativeBridge {
    init { System.loadLibrary("rakhsh_jni") }

    /** 0 = entry runtime started, negative = failure. */
    external fun nativeStart(configPath: String): Int

    /** Shut the embedded entry runtime down. */
    external fun nativeStop(): Int
}
