# Keep JNI entry points used by the native spatial engine.
-keepclasseswithmembernames class * {
    native <methods>;
}
