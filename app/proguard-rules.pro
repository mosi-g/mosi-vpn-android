# JNI entry points: names/signatures are resolved from native code
# (rakhsh-jni exports Java_com_mosi_vpn_NativeBridge_* and hev-jni.c
# registers natives on hev/htproxy/TProxyService), so R8 must not
# rename or remove them.
-keep class com.mosi.vpn.NativeBridge { *; }
-keep class hev.htproxy.TProxyService { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
