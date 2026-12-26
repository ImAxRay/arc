# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.kts.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

## Reproducible Build Support
# Disable obfuscation to ensure deterministic R8 output across different build environments.
# Without this, R8 assigns short names (e.g. `j`, `k`) to renamed classes in a non-deterministic
# order, causing byte-for-byte differences between builds. This is required for F-Droid / IzzyOnDroid
# Reproducible Build verification. Code shrinking (dead code removal) remains fully enabled.
# Since Arc is fully open-source, obfuscation provides no meaningful security benefit.
-dontobfuscate

# WebView JavaScript interfaces
-keepclassmembers class io.github.imaxray.arc.utils.potoken.PoTokenWebView {
    @android.webkit.JavascriptInterface public *;
}

# Keep PO-token utility classes
-keep class io.github.imaxray.arc.utils.potoken.** { *; }

## Kotlin Coroutines — Reproducible Build Rules
# Keep volatile fields in coroutine classes to prevent AtomicFieldUpdater optimisation issues
# and ensure R8 does not reorder or merge these across builds.
# Source: https://github.com/Kotlin/kotlinx.coroutines/blob/master/kotlinx-coroutines-core/jvm/resources/META-INF/proguard/coroutines.pro
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-keepclassmembers class kotlin.coroutines.SafeContinuation {
    volatile <fields>;
}

# Eliminate coroutines debug-only code paths so R8 sees a single, consistent
# control-flow graph regardless of build machine or JVM configuration.
# Source: https://github.com/Kotlin/kotlinx.coroutines/blob/master/kotlinx-coroutines-core/jvm/resources/META-INF/proguard/r8-from-1.6.0/coroutines.pro
-assumenosideeffects class kotlinx.coroutines.internal.MainDispatcherLoader {
    boolean FAST_SERVICE_LOADER_ENABLED return false;
}
-assumenosideeffects class kotlinx.coroutines.internal.FastServiceLoaderKt {
    boolean ANDROID_DETECTED return true;
}
-assumenosideeffects class kotlinx.coroutines.DebugKt {
    boolean getASSERTIONS_ENABLED() return false;
    boolean getDEBUG() return false;
    boolean getRECOVER_STACK_TRACES() return false;
}

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Preserve line number information for readable crash stack traces.
-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

## Kotlin Serialization
# Keep `Companion` object fields of serializable classes.
# This avoids serializer lookup through `getDeclaredClasses` as done for named companion objects.
-if @kotlinx.serialization.Serializable class **
-keepclasseswithmembers class <1> {
    static <1>$Companion Companion;
}

# Keep `serializer()` on companion objects (both default and named) of serializable classes.
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclasseswithmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep `INSTANCE.serializer()` of serializable objects.
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclasseswithmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# @Serializable and @Polymorphic are used at runtime for polymorphic serialization.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-dontwarn javax.servlet.ServletContainerInitializer
-dontwarn org.bouncycastle.jsse.BCSSLParameters
-dontwarn org.bouncycastle.jsse.BCSSLSocket
-dontwarn org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
-dontwarn org.conscrypt.Conscrypt$Version
-dontwarn org.conscrypt.Conscrypt
-dontwarn org.conscrypt.ConscryptHostnameVerifier
-dontwarn org.openjsse.javax.net.ssl.SSLParameters
-dontwarn org.openjsse.javax.net.ssl.SSLSocket
-dontwarn org.openjsse.net.ssl.OpenJSSE
-dontwarn org.slf4j.impl.StaticLoggerBinder

## Logging
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    ## Leave in release builds
    #public static int i(...);
    #public static int w(...);
    #public static int e(...);
}

## Release plants no Timber tree, so every call is a no-op: strip them and the messages they build
-assumenosideeffects class timber.log.Timber$Forest {
    public *** v(...);
    public *** d(...);
    public *** i(...);
    public *** w(...);
    public *** e(...);
    public *** wtf(...);
    public *** log(...);
    public timber.log.Timber$Tree tag(java.lang.String);
}
-assumenosideeffects class timber.log.Timber$Tree {
    public *** v(...);
    public *** d(...);
    public *** i(...);
    public *** w(...);
    public *** e(...);
    public *** wtf(...);
    public *** log(...);
}

# Generated automatically by the Android Gradle plugin.
-dontwarn java.beans.BeanDescriptor
-dontwarn java.beans.BeanInfo
-dontwarn java.beans.IntrospectionException
-dontwarn java.beans.Introspector
-dontwarn java.beans.PropertyDescriptor

# Keep all classes within the kuromoji package
-keep class com.atilika.kuromoji.** { *; }

## Queue Persistence Rules
# Keep queue-related classes to prevent serialization issues in release builds
-keep class io.github.imaxray.arc.models.PersistQueue { *; }
-keep class io.github.imaxray.arc.models.PersistPlayerState { *; }
-keep class io.github.imaxray.arc.models.QueueData { *; }
-keep class io.github.imaxray.arc.models.QueueType { *; }
-keep class io.github.imaxray.arc.playback.queues.** { *; }

# Keep serialization methods for queue persistence
-keepclassmembers class * implements java.io.Serializable {
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
}

## UCrop Rules (AAPT2 keeps manifest/layout classes; keep custom views for dynamic inflation)
-dontwarn com.yalantis.ucrop**
-keep class com.yalantis.ucrop.UCropActivity { *; }
-keep class com.yalantis.ucrop.view.** { *; }

## Google Cast Rules (GMS flavor; androidx.mediarouter ships its own consumer rules)
-keep class io.github.imaxray.arc.cast.** { *; }
-keep class com.google.android.gms.cast.** { *; }

## JSoup re2j optional dependency
-dontwarn com.google.re2j.**

# Vibra fingerprint library
-keep class io.github.imaxray.arc.recognition.VibraSignature { *; }
-keepclassmembers class io.github.imaxray.arc.recognition.VibraSignature {
    native <methods>;
}

## Kotlin Reflection (unused at runtime)
-dontwarn kotlin.reflect.**

## Ktor (ships its own META-INF/proguard/ktor.pro consumer rules)
-dontwarn io.ktor.**

## Listen Together Protobuf
-keep class io.github.imaxray.arc.listentogether.proto.** { *; }
-keepclassmembers class io.github.imaxray.arc.listentogether.proto.** { *; }

## Discord RPC JNI
-keep class io.github.imaxray.arc.discord.DiscordRpcManager { *; }
-keepclassmembers class io.github.imaxray.arc.discord.DiscordRpcManager {
    native <methods>;
}

## Shazam Kotlinx Serialization
-keepclassmembers class io.github.imaxray.arc.shazamkit.models.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.imaxray.arc.shazamkit.models.** {
    kotlinx.serialization.KSerializer serializer(...);
}
