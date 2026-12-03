# Keep kotlinx.serialization serializers & Room entities
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.puckwidget.app.data.remote.**$$serializer { *; }
-keepclassmembers class com.puckwidget.app.data.remote.** {
    *** Companion;
}
