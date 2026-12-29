# SolVelt R8 / ProGuard keep rules (100% native Kotlin Compose + Glance, zero WebViews).

-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# ---- kotlinx.serialization --------------------------------------------------------------
-dontnote kotlinx.serialization.AnnotationsKt
-keepattributes *Annotation*

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.solvelt.app.**$$serializer { *; }
-keepclassmembers class com.solvelt.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.solvelt.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.solvelt.app.** { *; }
-keep @kotlinx.serialization.Serializable class com.solanamobile.** { *; }

# ---- Ktor + OkHttp ----------------------------------------------------------------------
-keep class io.ktor.client.engine.HttpClientEngineContainer { *; }
-keep class * implements io.ktor.client.engine.HttpClientEngineContainer { *; }
-keep class io.ktor.client.engine.okhttp.** { *; }
-keep class io.ktor.serialization.kotlinx.** { *; }
-keepclassmembers class io.ktor.** {
    <init>(...);
}

-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn sun.misc.**
-dontwarn java.lang.invoke.**
-dontwarn kotlin.reflect.jvm.internal.**

# ---- Seeker Connect & Mobile Wallet Adapter --------------------------------------------
-keep class com.solanamobile.seekerconnect.** { *; }
-keep class com.solana.mobilewalletadapter.** { *; }
-keep class com.neovisionaries.ws.client.** { *; }
-keep class * extends android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}
-dontwarn com.solanamobile.**
-dontwarn com.solana.mobilewalletadapter.**
-dontwarn com.neovisionaries.ws.client.**

# ---- CameraX ----------------------------------------------------------------------------
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class androidx.camera.core.** { *; }
-keep class androidx.camera.camera2.** { *; }
-keep class androidx.camera.lifecycle.** { *; }
-keep class androidx.camera.compose.** { *; }

# ---- ML Kit (Barcode Scanning & Text Recognition) ---------------------------------------
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.libraries.barhopper.** { *; }
-keep class com.google.android.libraries.vision.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-dontwarn com.google.mlkit.**

# ---- Jetpack Glance 1.2.0, WorkManager, DataStore & HCE NFC -----------------------------
-keep class androidx.glance.** { *; }
-keep class androidx.work.** { *; }
-keep class androidx.datastore.** { *; }
-keep class com.solvelt.app.feature.pulse.PulseGlanceWidget { *; }
-keep class com.solvelt.app.feature.pulse.PulseGlanceReceiver { *; }
-keep class com.solvelt.app.feature.pulse.RefreshPulseAction { *; }
-keep class com.solvelt.app.feature.pulse.PulseSyncWorker { *; }
-keep class com.solvelt.app.feature.tapsettle.nfc.SolVeltHceService { *; }
-keep class com.solvelt.app.core.system.TapSettlePosTileService { *; }
-keep class com.solvelt.app.core.system.LensRugXrayTileService { *; }

# Keep FileProvider & VerifiedReceiptRecord serializer for PNG receipt sharing and ledger
-keep class androidx.core.content.FileProvider { *; }
-keepnames class com.solvelt.app.feature.tapsettle.VerifiedReceiptRecord
-keepclassmembers class com.solvelt.app.feature.tapsettle.VerifiedReceiptRecord {
    <fields>;
    <methods>;
}
-keepclassmembers class com.solvelt.app.feature.tapsettle.VerifiedReceiptRecord$Companion {
    kotlinx.serialization.KSerializer serializer();
}
-keep class com.solvelt.app.feature.tapsettle.VerifiedReceiptRecord$$serializer { *; }
-keepnames class com.solvelt.app.feature.tapsettle.VerifiedTreasurySweepRecord
-keepclassmembers class com.solvelt.app.feature.tapsettle.VerifiedTreasurySweepRecord {
    <fields>;
    <methods>;
}
-keepclassmembers class com.solvelt.app.feature.tapsettle.VerifiedTreasurySweepRecord$Companion {
    kotlinx.serialization.KSerializer serializer();
}
-keep class com.solvelt.app.feature.tapsettle.VerifiedTreasurySweepRecord$$serializer { *; }
