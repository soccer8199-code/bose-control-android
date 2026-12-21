# BoseControl ProGuard rules
-keep class com.bosecontrol.bmap.** { *; }
-keepclassmembers class android.bluetooth.BluetoothDevice {
    public android.bluetooth.BluetoothSocket createInsecureRfcommSocket(int);
    public boolean isConnected();
}
