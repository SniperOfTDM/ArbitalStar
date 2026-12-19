# Keep JNI entry points and the NativeSpatialEngine class used by libarbiter-spatial-engine.so
-keep class com.sniperoftdm.arbitalstar.engine.NativeSpatialEngine {
    *;
}
-keep class com.sniperoftdm.arbitalstar.engine.NativeSpatialEngine$* {
    *;
}
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Keep Room database, entities, DAOs, and generated implementations across upgrades
-keep class * extends androidx.room.RoomDatabase
-keep class com.sniperoftdm.arbitalstar.library.db.** { *; }
-dontwarn androidx.room.paging.**

# Keep persisted enum names used by SharedPreferences settings & upgrades (1.0.0 -> 1.4.7+)
-keepclassmembers enum com.sniperoftdm.arbitalstar.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep runtime components & BroadcastReceivers used by Android framework
-keep class com.sniperoftdm.arbitalstar.playback.PlaybackMediaService { *; }
-keep class com.sniperoftdm.arbitalstar.app.UpdateInstallResultReceiver { *; }

# Keep Liquid Glass backdrop shader classes intact under R8 minification
-keep class com.kyant.backdrop.** { *; }
-dontwarn com.kyant.backdrop.**
