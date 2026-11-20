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

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Gson/Retrofit serialize models and DTOs via reflection at runtime.
-keep class pl.kamjer.shoppinglist.model.** { *; }
# WS protocol messages are (de)serialized by Gson — field names such as "command"
# and "headers" must survive obfuscation or the server sees a null command.
-keep class pl.kamjer.shoppinglist.websocketconnect.message.** { *; }
-keep interface pl.kamjer.shoppinglist.service.service.** { *; }
-keep class pl.kamjer.shoppinglist.gsonconverter.** { *; }

# Retrofit resolves service methods through reflection and needs the generic signature
# of Call<T>. Without Signature the release build sees a raw Call and crashes with
# "Call return type must be parameterized as Call<Foo> or Call<? extends Foo>".
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault
-keep interface retrofit2.Call { *; }
-keepclassmembers,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}