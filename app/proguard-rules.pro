# Keep JNI entry points and the NativeSpatialEngine class used by libarbiter-spatial-engine.so
-keep class com.sniperoftdm.arbitalstar.engine.NativeSpatialEngine {
    *;
}
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Room database & generated implementations
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
