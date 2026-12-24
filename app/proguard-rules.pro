# Preserve line numbers for crash debugging without leaking build paths
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WorkManager & Worker subclasses
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class androidx.work.impl.WorkDatabase { *; }

# Keep Android org.json and OkHttp cleanly
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

# Keep BuildConfig fields
-keepclassmembers class com.ldp.store.BuildConfig { *; }
