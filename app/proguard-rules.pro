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

# CRASH REPORTS MUST BE READABLE (owner directive, July 22 2026). This app's
# source is public on GitHub, so obfuscation protects nothing — but it made
# every crash report useless: real reports arrived as "vf.e.g(SourceFile:663)"
# with no shipped mapping.txt anywhere to decode them (CI never archived one),
# including in the app's own crash screen and Error Log. R8 keeps SHRINKING
# (dead code + resources still stripped, minifyEnabled stays on) but no longer
# RENAMES classes/methods/fields, and real source file names + line numbers
# are kept. Never re-enable obfuscation or -renamesourcefileattribute without
# also building a mapping-file retrieval story the owner has approved.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
# -optimizationpasses 5
-dontusemixedcaseclassnames
-verbose

-optimizations !code/simplification/arithmetic,!field/*,!class/merging/*

-keepclassmembers,allowobfuscation class * {
  @com.google.gson.annotations.SerializedName <fields>;
}

-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}

-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keepclassmembers class com.aallam.openai.api.** {
    *** Companion;
}

-keep class com.google.android.gms.ads.** { *; }
-keep class com.google.ads.** { *; }
# The application's own package is org.teslasoft.assistant (namespace in
# app/build.gradle). The keep rule below carried the upstream fork's old
# com.teslasoft.assistant package, so it matched NOTHING and left every one of
# this app's classes exposed to R8 shrinking. Obfuscation is already off, but
# shrinking still removes members it cannot see used -- including fields that
# exist only to be written/read reflectively by Gson. Those fields serialize as
# {} at runtime, which no JVM unit test can reproduce because unit tests never
# run R8. Keep the app's real package, and keep the stale rule out of the way.
-keep class org.teslasoft.assistant.** { *; }
-keep class org.teslasoft.core.** { *; }
-keep class com.didalgo.gpt3.** { *; }
-keep class com.theokanning.openai.** { *; }
-keep class com.theokanning.openai.completion.** { *; }
-keep class com.theokanning.openai.completion.chat.** { *; }
-keep class com.google.android.material.** { *; }
-keep class com.google.android.material.bottomnavigation.** { *; }
-keep class com.google.android.material.bottomnavigation.BottomNavigationView
-keep class org.scilab.forge.jlatexmath.** { *; }
-keep class org.commonmark.node.** { *; }
-keep class com.openai.client.** { *; }
-keep class com.openai.models.** { *; }
-keep class com.openai.core.** { *; }
-keep class java.lang.reflect.** { *; }
-keep class org.apache.hc.client5.** { *; }
-keep class org.apache.hc.core5.** { *; }
-keep class io.noties.markwon.ext.latex.** { *; }
-keep class java.lang.reflect.AnnotatedParameterizedType { *; }
-keep class java.lang.reflect.AnnotatedType { *; }
-keep class org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder { *; }
-keep class org.apache.hc.core5.http.ContentType { *; }
-keep class org.apache.hc.core5.http.HttpEntity { *; }
-keep class org.apache.hc.** { *; }
-dontwarn org.apache.hc.**

# Keep types used via reflection
-keepattributes Signature, RuntimeVisibleAnnotations, RuntimeInvisibleAnnotations, *Annotation*

# Keep JSON Schema Generator internals (if used directly or via reflection)
-keep class com.github.victools.jsonschema.generator.** { *; }
-dontwarn com.github.victools.jsonschema.generator.**

-keepattributes InnerClasses

-keep class **.R
-keep class **.R$* {
    <fields>;
}

-if @kotlinx.serialization.Serializable class
com.aallam.openai.api.**,
com.aallam.openai.client.internal.data.**,
com.bumptech.glide.**,
com.openai.client.**,
com.openai.core.**,
com.openai.models.**,
java.lang.reflect.**,
org.apache.hc.client5.**,
org.apache.hc.core5.**

{
    static **$* *;
}

-keepnames class <1>$$serializer {
    static <1>$$serializer INSTANCE;
}

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
   static <1>$Companion Companion;
}

# Keep `serializer()` on companion objects (both default and named) of serializable classes.
-if @kotlinx.serialization.Serializable class ** {
   static **$* *;
}
-keepclassmembers class <2>$<3> {
   kotlinx.serialization.KSerializer serializer(...);
}

# Keep `INSTANCE.serializer()` of serializable objects.
-if @kotlinx.serialization.Serializable class ** {
   public static ** INSTANCE;
}
-keepclassmembers class <1> {
   public static <1> INSTANCE;
   kotlinx.serialization.KSerializer serializer(...);
}

# @Serializable and @Polymorphic are used at runtime for polymorphic serialization.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
  public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
  public static void checkFieldIsNotNull(java.lang.Object, java.lang.String);
  public static void checkFieldIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
  public static void checkNotNull(java.lang.Object);
  public static void checkNotNull(java.lang.Object, java.lang.String);
  public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
  public static void checkNotNullParameter(java.lang.Object, java.lang.String);
  public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
  public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String);
  public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
  public static void throwUninitializedPropertyAccessException(java.lang.String);
}

# Please add these rules to your existing keep rules in order to suppress warnings.
# This is generated automatically by the Android Gradle plugin.
-dontwarn org.slf4j.impl.StaticLoggerBinder

# ONNX Runtime (Silero VAD): the native layer resolves Java classes and
# callbacks reflectively; stripping/renaming them breaks session creation.
-keep class ai.onnxruntime.** { *; }

# SQLCipher (companion memory store): native layer binds these classes by
# name; renaming them breaks database open on minified release builds.
-keep class net.zetetic.database.** { *; }

# WorkManager instantiates workers reflectively with the
# (Context, WorkerParameters) constructor. R8 shrinking is on for BOTH build
# types, and this worker is only referenced as a class literal when the job is
# enqueued — without this rule R8 could strip the constructor and the Automatic
# Backups job would crash on instantiation. Keep the worker whole.
-keep class org.teslasoft.assistant.preferences.backup.AutoBackupWorker { *; }

# Flexmark resolves extensions and parser components by runtime class identity.
# Keep the document parser consistent with the unminified test build.
# The optional Swing and AWT helpers cannot run on Android. Let R8
# discard them instead of pulling desktop graphics into the APK.
-keep class !com.vladsch.flexmark.util.html.ui.**,!com.vladsch.flexmark.util.misc.ImageUtils*,com.vladsch.flexmark.** { *; }
