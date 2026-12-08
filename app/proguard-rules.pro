# Methods called from JavaScript must keep their names
-keepclassmembers class ** {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.example.adfreeyt.MainActivity$BrowseBridge { *; }
-keep class com.example.adfreeyt.MainActivity$PlayerBridge { *; }
-keep class com.example.adfreeyt.BackgroundWebView { *; }
-keep class com.example.adfreeyt.MediaPlaybackService { *; }
-keep class androidx.media.** { *; }
-keep class android.support.v4.media.** { *; }
-keepattributes *Annotation*
-dontwarn org.json.**
-dontwarn android.support.v4.media.**
