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

# --- NOMA Suite: reglas para R8 ---
# Sin ofuscar: los errores de los telefonos se leen y nada se rompe por nombres cambiados.
-dontobfuscate

-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# kotlinx.serialization (modelos de Supabase y de la app)
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** { *** Companion; }

# Moshi (modelos de licencia y catalogos)
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * { @com.squareup.moshi.Json <fields>; }

# Supabase / Ktor
-dontwarn org.slf4j.**
-dontwarn io.ktor.**
-keep class io.github.jan.supabase.** { *; }

# --- Modo kiosco ---
# Android instancia estas clases por nombre desde el manifiesto (administrador de
# dispositivos, arranque del equipo) y las pantallas de kiosco las buscan por nombre de
# clase. Sin el keep, R8 puede dejarlas afuera y el equipo arranca sin kiosco o sin poder
# pedir el modo dueno del dispositivo.
-keep class com.example.admin.** { *; }
-keep class com.example.MainActivity { *; }
# El receptor de administrador se declara con su accion de sistema.
-keepclassmembers class * extends android.content.BroadcastReceiver {
    public void onReceive(...);
}
