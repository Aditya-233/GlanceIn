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

# Preserve line numbers for R8 Retrace
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ML Kit Face Detection & Firebase ComponentRegistrar (R8 full mode fix for AGP 9+)
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}
-keepclassmembers,allowoptimization,allowobfuscation public class com.google.mlkit.common.** {
    public <init>(...);
}
-keep class com.google.mlkit.common.** { *; }
-keep class com.google.mlkit.vision.common.** { *; }
-keep class com.google.mlkit.vision.face.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_face.** { *; }
-dontwarn com.google.firebase.components.Component$Instantiation
-dontwarn com.google.firebase.components.Component$ComponentType

# CameraX reflective providers & PreviewView (explicit <init> required in R8 full mode)
-keep class * implements androidx.camera.core.CameraXConfig$Provider {
    public <init>();
}
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider {
    public <init>();
}
-keep class androidx.camera.view.PreviewView { *; }

# WorkManager reflective Worker & InputMerger constructors (R8 full mode)
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.InputMerger {
    public <init>();
}

# AndroidX Startup Initializers (R8 full mode requires explicit no-arg <init>)
-keep class * implements androidx.startup.Initializer {
    public <init>();
}

# SQLCipher for Android JNI layer
-keep,includedescriptorclasses class net.zetetic.database.** { *; }
-keep,includedescriptorclasses interface net.zetetic.database.** { *; }

# Google Tink shaded protobuf reflection (Android Keystore + AEAD)
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
    <methods>;
}
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
