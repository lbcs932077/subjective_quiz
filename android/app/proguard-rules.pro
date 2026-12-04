# Compose — keep runtime classes accessed via reflection
-keep class androidx.compose.ui.platform.** { *; }
-keep class androidx.compose.runtime.** { *; }

# Keep data classes marked with Compose annotations
-keepclassmembers class * {
    @androidx.compose.runtime.Immutable <fields>;
    @androidx.compose.runtime.Stable <fields>;
}

# Navigation arguments
-keep class * extends androidx.navigation.NavArgs { *; }

# App namespace — keep data models that may be serialized
-keep class com.yiqiu.subjectivequiz.state.** { <fields>; }

# Keep Serializable/Parcelable used by navigation
-keepclassmembers class * implements java.io.Serializable { *; }
-keepclassmembers class * implements android.os.Parcelable { *; }

# OpenCV JNI bridge classes must not be stripped/obfuscated
-keep class org.opencv.** { *; }

# Markwon plugins rely on exact runtime class identity (RegistryImpl checks
# CorePlugin.class.isAssignableFrom to order plugins; R8 horizontal class merging
# into CorePlugin would reorder plugins and let JLatexMathPlugin/CorePlugin
# overwrite custom visitors). CommonMark AST nodes are used as map keys.
-keep class * implements io.noties.markwon.MarkwonPlugin { *; }
-keep class io.noties.markwon.** { *; }
-keep class org.commonmark.** { *; }

# JLaTeXMath uses reflection for macros, environments, XML formula definitions,
# constants, colors, and alphabet registrations.
-keep class org.scilab.forge.jlatexmath.** { *; }
-keep class ru.noties.jlatexmath.** { *; }

# Ktor / SLF4J optional static binder
-dontwarn org.slf4j.**
