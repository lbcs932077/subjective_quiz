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
-keep class com.yiqiu.subjectivequiz.state.** { <fields>; }

# Keep Serializable/Parcelable used by navigation
-keepclassmembers class * implements java.io.Serializable { *; }
-keepclassmembers class * implements android.os.Parcelable { *; }

# OpenCV JNI bridge classes must not be stripped/obfuscated
-keep class org.opencv.** { *; }

# Ktor / SLF4J optional static binder
-dontwarn org.slf4j.**
