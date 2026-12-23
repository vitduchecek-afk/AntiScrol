# Called from the page's JavaScript by name.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface,RuntimeVisibleAnnotations

# Readable crash logs; the source is public anyway.
-dontobfuscate
