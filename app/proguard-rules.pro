# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.glancein.kiosk.**$$serializer { *; }
-keepclassmembers class com.glancein.kiosk.** {
    *** Companion;
}
-keepclasseswithmembers class com.glancein.kiosk.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Device Owner Receiver
-keep class app.glancein.kiosk.KioskAdminReceiver { *; }

# LiteRT / TFLite JNI
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn com.google.ai.edge.litert.**
