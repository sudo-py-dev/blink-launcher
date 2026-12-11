# Blink release rules (R8 full mode). Hilt, Room, Compose, DataStore and kotlinx.serialization
# ship their own consumer rules; only what reflection or crash reports need lives here.

# Readable stack traces in the local crash log: keep line numbers, hide source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization: keep @Serializable classes' generated serializers (DockConfig and later configs).
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class com.blink.launcher.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.blink.launcher.**$$serializer { *; }

# Room entities are read by generated code; keep field names stable for schema export.
-keep class com.blink.launcher.core.data.db.** { *; }

# SystemShade calls android.app.StatusBarManager#expandNotificationsPanel by reflection.
# Framework classes are not shrunk, but silence warnings about the hidden API.
-dontwarn android.app.StatusBarManager

# Strip debug/verbose logging from release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

# The experimental selective AAR does not inherit the Maven artifact's consumer rules.
-keep class org.tensorflow.lite.annotations.UsedByReflection
-keep @org.tensorflow.lite.annotations.UsedByReflection class *
-keepclassmembers class * {
    @org.tensorflow.lite.annotations.UsedByReflection *;
}
