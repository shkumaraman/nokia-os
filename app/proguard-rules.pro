# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Preserve native JNI entrypoints and classes invoked by libnokia_os.so
-keepclasseswithmembernames class * {
    native <methods>;
}

-keep class com.example.nativeos.NokiaNativeBridge { *; }
-keep class com.example.browser.NokiaBrowserFacade { *; }
-keep class com.example.j2me.NativeJvmHostCallback {
    public *;
}

# Preserve line numbers for release crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

