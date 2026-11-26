# Reflective serializers used by the Miuix navigation back stack.
-keepattributes *Annotation*,InnerClasses

# Invoked by name in the root app_process used to read slot build properties.
-keep class dev.multisystem.client.SlotBuildInfoProbe { public static void main(java.lang.String[]); }
