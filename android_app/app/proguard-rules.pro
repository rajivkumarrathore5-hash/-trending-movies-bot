# Keep all CinePulse Gson data models & serialized fields intact under R8
-keep class in.cinepulse.app.data.** { *; }
-keepattributes Signature
-keepattributes *Annotation*
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
