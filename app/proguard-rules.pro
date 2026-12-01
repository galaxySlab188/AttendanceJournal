# Kotlinx Serialization rules
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt

-keep,includedescriptorclasses class com.attendancejournal.app.data.model.**$$serializer { *; }
-keepclassmembers class com.attendancejournal.app.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.attendancejournal.app.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
