# Keep line numbers and source file names for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# Preserve Kotlin metadata for Moshi KotlinJsonAdapterFactory & reflection
-keep class kotlin.Metadata { *; }

# Keep Android entry points & manifest-registered services
-keep public class com.example.MainActivity
-keep public class com.example.service.ChessForegroundService
-keep public class com.example.service.ChessAccessibilityService

# Keep Retrofit service interfaces and Moshi DTO models
-keep interface com.example.network.Stockfish19Api { *; }
-keep interface com.example.network.StockfishOnlineApi { *; }
-keep interface com.example.network.LichessCloudApi { *; }
-keep class com.example.network.** { *; }
-keep class com.example.chess.** { *; }

# Moshi codegen & reflection adapters
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class * extends com.squareup.moshi.JsonAdapter {
    public <init>(...);
}

# Retrofit2 & OkHttp3
-dontwarn retrofit2.**
-keepattributes Exceptions
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**

# Kotlin Coroutines
-dontwarn kotlinx.coroutines.**
