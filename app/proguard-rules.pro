# Keep Hilt and Android entry points intact for release minification
-keepattributes *Annotation*

# Keep Room DAO interfaces intact for reloadable dynamic Proxy wrappers
-keep interface com.sumberbarokah.adminapp.data.local.dao.** { *; }

# Keep ML Kit / Firebase ComponentRegistrar implementations, their public no-arg
# constructors, and getComponents() intact under R8 full mode.
# firebase-components:16.1.0 only ships:
#   -keep class * implements com.google.firebase.components.ComponentRegistrar
# Without explicit member keeps, R8 strips <init>() from CommonComponentRegistrar,
# VisionCommonRegistrar, and BarcodeRegistrar. ComponentDiscovery then silently skips
# them, causing BarcodeScanning.getClient(...) to hit null zzg -> NullPointerException.
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
    public java.util.List getComponents();
}

# Keep ML Kit Dynamite API descriptors and ThickBarcodeScannerCreator constructors
# intact under R8 full mode so offline barcode processing never fails to instantiate.
-keep @com.google.android.gms.common.util.DynamiteApi public class * {
    public <init>();
    public <fields>;
    public <methods>;
}
