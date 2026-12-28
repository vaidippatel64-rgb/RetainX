# Keep kotlinx serialization and Room classes intact
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.curveguard.app.data.**$$serializer { *; }
-keepclassmembers class com.curveguard.app.data.** {
    *** Companion;
}
