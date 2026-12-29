# ChessLens R8 Full Mode / ProGuard Rules

# Keep Room entities, DAOs, projections, migrations, Chess models & Engine JNI classes
-keep class com.example.data.local.** { *; }
-keep class com.example.core.chess.** { *; }
-keep class com.example.core.engine.** { *; }
-keep class com.example.core.report.** { *; }
-keep class com.example.service.** { *; }
-keep class androidx.core.content.FileProvider { *; }
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
-keep class fr.axl_lvy.** { *; }
-dontwarn fr.axl_lvy.**

# Preserve Android 15+ ADPF reflective call cleanly
-keepclassmembers class android.os.PerformanceHintManager$Session {
    public void setPreferPowerEfficiency(boolean);
}

# Keep Moshi / Retrofit / Coroutines metadata safe under R8 Full Mode
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
