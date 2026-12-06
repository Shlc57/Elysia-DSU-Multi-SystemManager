package dev.multisystem.client;

import android.os.IBinder;
import android.os.ParcelFileDescriptor;

import java.io.FileDescriptor;
import java.lang.reflect.InvocationTargetException;

/** A zero-byte Binder transport check with no active install. Never creates or writes a partition. */
public final class GsiStreamPermissionProbe {
    public static void main(String[] arguments) throws Exception {
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class).invoke(null, "gsiservice");
        if (binder == null) throw new IllegalStateException("gsiservice is not running.");
        Class<?> type = Class.forName("android.gsi.IGsiService");
        Object service = Class.forName("android.gsi.IGsiService$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, binder);
        if ((boolean) type.getMethod("isGsiInstallInProgress").invoke(service)) {
            throw new IllegalStateException("An installation is active; transport probe aborted.");
        }
        try (ParcelFileDescriptor input = ParcelFileDescriptor.dup(FileDescriptor.in)) {
            try {
                Object result = type.getMethod("commitGsiChunkFromStream", ParcelFileDescriptor.class, long.class)
                        .invoke(service, input, 0L);
                System.out.println("GSID_PIPE_BINDER_ACCEPTED=true result=" + result);
            } catch (InvocationTargetException failure) {
                Throwable cause = failure.getCause();
                // A service-side state error still means the descriptor reached the service.
                if (cause != null && cause.getClass().getName().equals("android.os.ServiceSpecificException")) {
                    System.out.println("GSID_PIPE_BINDER_ACCEPTED=true state=" + cause);
                } else { throw failure; }
            }
        }
        // Drain the sample so the sending app also exercises the complete relay lifetime.
        byte[] buffer = new byte[4096];
        while (System.in.read(buffer) != -1) { }
    }
}
