# Minification is disabled for release builds (see app/build.gradle).
# Keep the JavaScript bridge if minification is ever turned on.
-keepclassmembers class com.kindhour.dongji.MainActivity$DownloadBridge {
    public *;
}
