# AndroidX Startup / WorkManager: инициализаторы создаются рефлексией в InitializationProvider.
# Без этих правил R8 удаляет конструктор без аргументов, и приложение падает на старте.
-keep class androidx.startup.** { *; }
-keep class * implements androidx.startup.Initializer { *; }
-keepclassmembers class * implements androidx.startup.Initializer {
    <init>();
}

# Kotlinx Serialization rules
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt

-keep,includedescriptorclasses class com.attendancejournal.app.data.model.** { *; }
-keep,includedescriptorclasses class com.attendancejournal.app.data.model.**$$serializer { *; }
-keepclassmembers class com.attendancejournal.app.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.attendancejournal.app.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class **
-keep class <1>$$serializer { *; }
