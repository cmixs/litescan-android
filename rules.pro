-keep public class tw.litescan.pocket.Scan { public <init>(); }
-keepclassmembers enum com.google.zxing.BarcodeFormat { *; }
# EnumMap and EnumSet look up values() reflectively, including during activity construction.
-keepclassmembers enum com.google.zxing.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep public class tw.litescan.pocket.ScanTile { public <init>(); }
