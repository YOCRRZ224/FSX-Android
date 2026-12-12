# FSX ProGuard Rules
# Developer: Renomerx (@renomerx)
-keep class dev.renomerx.fsx.FsxApplication { *; }
-keep class dagger.hilt.** { *; }
-keep @dagger.hilt.android.HiltAndroidApp class * { *; }
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep class androidx.media3.** { *; }
-keep interface androidx.media3.** { *; }
-keep class * extends androidx.room.RoomDatabase
-dontwarn coil.**
-keep class kotlin.Metadata { *; }