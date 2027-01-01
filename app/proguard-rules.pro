# ==========================================
# General Android & Debugging
# ==========================================
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes RuntimeVisibleAnnotations, RuntimeInvisibleAnnotations
-keepattributes RuntimeVisibleParameterAnnotations, RuntimeInvisibleParameterAnnotations

# ==========================================
# App Models & Download Models (com.ronbox)
# ==========================================
-keep class com.ronbox.data.model.** { *; }
-keep class com.ronbox.data.local.** { *; }
-keep class com.ronbox.download.DownloadOptionsModels** { *; }

# Keep CastOptionsProvider explicitly
-keep class com.ronbox.cast.CastOptionsProvider { *; }
-keep class com.ronbox.cast.CastForegroundService { *; }

# ==========================================
# Moshi (Codegen + Reflection)
# ==========================================
-keep class kotlin.Metadata { *; }
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keepclasseswithmembers class * {
    @com.squareup.moshi.JsonClass <init>(...);
}
-keep class * extends com.squareup.moshi.JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}
-keep class * extends com.squareup.moshi.JsonAdapter {
    public <init>(com.squareup.moshi.Moshi, java.lang.reflect.Type[]);
}
-keep @com.squareup.moshi.JsonQualifier @interface *
-dontwarn kotlin.reflect.**

# ==========================================
# Retrofit & OkHttp
# ==========================================
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keepattributes Exceptions
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ==========================================
# Room Database
# ==========================================
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class *
-keepclassmembers @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# ==========================================
# Media3 / ExoPlayer & Cast Framework
# ==========================================
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-keep class * implements com.google.android.gms.cast.framework.OptionsProvider {
    public <init>();
}
-dontwarn com.google.android.gms.cast.**
-dontwarn androidx.mediarouter.**

# ==========================================
# Kotlin Coroutines
# ==========================================
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**
