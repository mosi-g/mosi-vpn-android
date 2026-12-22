package hev.htproxy

/** JNI entry points of hev-socks5-tunnel (class name fixed by hev-jni.c). */
object TProxyService {
    init { System.loadLibrary("hev-socks5-tunnel") }

    external fun TProxyStartService(configPath: String, fd: Int): Boolean
    external fun TProxyStopService(): Boolean
    external fun TProxyIsRunning(): Boolean
    external fun TProxyGetStats(): LongArray
}
