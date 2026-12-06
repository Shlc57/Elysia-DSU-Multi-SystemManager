# Reflective serializers used by the Miuix navigation back stack.
-keepattributes *Annotation*,InnerClasses

# Invoked by name in the root app_process used to read slot build properties.
-keep class dev.multisystem.client.SlotBuildInfoProbe { public static void main(java.lang.String[]); }

# Commons Compress's XZ and Zstandard codecs are optional; this app only uses ZIP archives.
-dontwarn com.github.luben.zstd.ZstdInputStream
-dontwarn org.tukaani.xz.MemoryLimitException
-dontwarn org.tukaani.xz.SingleXZInputStream
-dontwarn org.tukaani.xz.XZInputStream
