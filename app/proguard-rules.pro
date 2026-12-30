# Keep Kotlinx Serialization generated serializers if minification is enabled in the future.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.searchai.app.**$$serializer { *; }
-keepclassmembers class com.searchai.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.searchai.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
