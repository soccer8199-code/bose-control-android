# BoseControl / QCTap Release R8 / ProGuard Rules

# 1. Preserve BMAP protocol models, enums (valueOf), codecs, and preset serializers
-keep class com.bosecontrol.bmap.** { *; }

# 2. Preserve BluetoothGattCallback and DynamicsProcessing 10-band DSP engine
-keep class com.bosecontrol.audio.** { *; }
-keep class * extends android.bluetooth.BluetoothGattCallback { *; }

# 3. Preserve all AndroidManifest components (Activity, Service, TileService, Receivers, Widgets, FileProvider)
-keep class com.bosecontrol.MainActivity { *; }
-keep class com.bosecontrol.service.BoseActionService { *; }
-keep class com.bosecontrol.tile.BoseQuickTileService { *; }
-keep class com.bosecontrol.widget.** { *; }
-keep class androidx.core.content.FileProvider { *; }

# 4. Preserve Kotlinx Serialization metadata if present in any dependency
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.bosecontrol.**$$serializer { *; }
-keepclassmembers class com.bosecontrol.** {
    *** Companion;
}
-keepclasseswithmembers class com.bosecontrol.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# 5. Keep Android RemoteViews reflective setter targets intact
-keepclassmembers class android.view.View {
    public void setBackgroundResource(int);
}
-keepclassmembers class android.widget.ImageView {
    public void setColorFilter(int);
}

# 6. Google Mobile Ads (AdMob), UMP Consent & Play Billing v7 rules (active in play flavor)
-keep public class com.google.android.gms.ads.** { public *; }
-keep public class com.google.ads.** { public *; }
-keep class com.google.android.ump.** { *; }
-keep class com.android.billingclient.** { *; }
-dontwarn com.google.android.gms.ads.**
-dontwarn com.google.android.ump.**
-dontwarn com.android.billingclient.**
