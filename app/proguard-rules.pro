# BoseControl Release R8 / ProGuard Rules

# 1. Preserve BMAP protocol models, enums (valueOf), codecs, and preset serializers
-keep class com.bosecontrol.bmap.** { *; }

# 2. Preserve Android reflection calls for Bose Classic BT RFCOMM Ch 2 & connection probe
-keepclassmembers class android.bluetooth.BluetoothDevice {
    public android.bluetooth.BluetoothSocket createInsecureRfcommSocket(int);
    public boolean isConnected();
}

# 3. Preserve BluetoothGattCallback and DynamicsProcessing 10-band DSP engine
-keep class com.bosecontrol.audio.** { *; }
-keep class * extends android.bluetooth.BluetoothGattCallback { *; }

# 4. Preserve all AndroidManifest components (Activity, Service, TileService, Receivers, Widgets, FileProvider)
-keep class com.bosecontrol.MainActivity { *; }
-keep class com.bosecontrol.service.BoseActionService { *; }
-keep class com.bosecontrol.tile.BoseQuickTileService { *; }
-keep class com.bosecontrol.widget.** { *; }
-keep class androidx.core.content.FileProvider { *; }

# 5. Preserve Kotlinx Serialization metadata if present in any dependency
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

# 6. Keep Android RemoteViews reflective setter targets intact
-keepclassmembers class android.view.View {
    public void setBackgroundResource(int);
}
-keepclassmembers class android.widget.ImageView {
    public void setColorFilter(int);
}
