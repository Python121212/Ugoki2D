# Ugoki2D ProGuard Rules

# Keep OpenGL ES classes
-keep class com.ugoki2d.app.** { *; }

# Keep native methods
-keepclasseswithmembernames class * {
    native <methods>;
}
