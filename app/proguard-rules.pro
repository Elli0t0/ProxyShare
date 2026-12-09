# Strip Log.v / Log.d calls from release builds.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# JNI: keep native method names so the engine can find them.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# JNI: the engine calls EngineListener.onEvent from Rust, so the interface
# and its method must survive R8 with their names intact.
-keep class io.github.elli0t0.proxyshare.engine.EngineListener {
    *;
}

# Hotspot Mode: Shizuku creates the user service by reflection.
-keep class io.github.elli0t0.proxyshare.hotspot.TetherService { *; }
-keep interface io.github.elli0t0.proxyshare.hotspot.ITetherService { *; }
-keep class io.github.elli0t0.proxyshare.hotspot.ITetherService$* { *; }

-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-keep class org.lsposed.hiddenapibypass.** { *; }
-dontwarn org.lsposed.hiddenapibypass.**

-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keepattributes Signature,InnerClasses,EnclosingMethod
