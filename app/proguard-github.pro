# GitHub sideload flavor only: preserve Classic BT reflection fallbacks
-keepclassmembers class android.bluetooth.BluetoothDevice {
    public android.bluetooth.BluetoothSocket createInsecureRfcommSocket(int);
    public boolean isConnected();
}
