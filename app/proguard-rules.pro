-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class dev.tote.files.model.** {
    *** Companion;
}
-keepclasseswithmembers class dev.tote.files.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
