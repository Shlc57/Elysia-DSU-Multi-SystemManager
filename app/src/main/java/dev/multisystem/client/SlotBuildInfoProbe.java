package dev.multisystem.client;

import android.os.IBinder;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;

/** Root app_process entry point. All mounts stay in the caller's private mount namespace. */
public final class SlotBuildInfoProbe {
    private Object gsi;
    private Class<?> gsiType;

    public static void main(String[] args) {
        SlotBuildInfoProbe probe = new SlotBuildInfoProbe();
        for (String slot : args) {
            if (!slot.equals(MultiSystemBackend.validateSlotId(slot))) continue;
            long time = 0;
            try { time = probe.read(slot); }
            catch (Exception error) {
                Throwable cause = error instanceof InvocationTargetException ? error.getCause() : error;
                System.err.println("BUILD_TIME_UNAVAILABLE:" + slot + ":" + cause);
            }
            System.out.println("BUILD_TIME:" + slot + ":" + time / 1000L);
        }
    }

    private long read(String slot) throws Exception {
        File metadata = new File("/metadata/gsi/dsu", slot);
        File data = new File("/data/gsi/dsu", slot);
        if (!metadata.getCanonicalFile().equals(metadata) || !data.getCanonicalFile().equals(data)) return 0;
        String installDir = readText(new File(metadata, "install_dir")).trim().replaceFirst("/+$", "");
        if (!data.getPath().equals(installDir) || new File(data, ".elysia-installing").exists()) return 0;
        File complete = new File(metadata, "complete");
        if (!"OK".equals(readText(complete).trim())) return 0;
        File lp = new File(metadata, "lp_metadata");
        String stamp = complete.lastModified() + ":" + lp.lastModified() + ":" + lp.length();
        File cache = new File(metadata, ".elysia-build-time");
        if (!cache.getCanonicalFile().equals(cache)) return 0;
        if (cache.isFile()) {
            String[] lines = readText(cache).split("\\r?\\n");
            if (lines.length == 2 && stamp.equals(lines[0])) {
                long time = SlotBuildTime.fromSeconds(lines[1]);
                if (time > 0) return time;
            }
        }
        connect();
        long time;
        if ((boolean) gsiType.getMethod("isGsiRunning").invoke(gsi)) {
            // Only the actually running slot may use live properties; other slots keep their own cached date.
            Class<?> properties = Class.forName("android.os.SystemProperties");
            String running = (String) properties.getMethod("get", String.class).invoke(null, "ro.gsid.dsu_slot");
            if (!slot.equals(running)) return 0;
            String value = (String) properties.getMethod("get", String.class).invoke(null, "ro.system.build.date.utc");
            time = SlotBuildTime.fromSeconds(value);
            if (time == 0) time = SlotBuildTime.fromSeconds((String) properties.getMethod("get", String.class)
                    .invoke(null, "ro.build.date.utc"));
        } else {
            if ((boolean) gsiType.getMethod("isGsiInstallInProgress").invoke(gsi)) return 0;
            time = readImage(slot);
        }
        if (time > 0) {
            File temporary = File.createTempFile(".elysia-build-time-", ".tmp", metadata);
            try {
                Files.write(temporary.toPath(), (stamp + "\n" + time / 1000L + "\n").getBytes(StandardCharsets.UTF_8));
                Files.move(temporary.toPath(), cache.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } finally { temporary.delete(); }
        }
        return time;
    }

    private void connect() throws Exception {
        if (gsi != null) return;
        Class<?> manager = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) manager.getMethod("getService", String.class).invoke(null, "gsiservice");
        if (binder == null) throw new IOException("gsiservice unavailable");
        gsiType = Class.forName("android.gsi.IGsiService");
        gsi = Class.forName("android.gsi.IGsiService$Stub").getMethod("asInterface", IBinder.class)
                .invoke(null, binder);
    }

    private long readImage(String slot) throws Exception {
        Object images = gsiType.getMethod("openImageService", String.class).invoke(gsi, "dsu/" + slot);
        Class<?> imageType = Class.forName("android.gsi.IImageService");
        String name = "system_gsi";
        // Never borrow/unmap a device already owned by a running install or another tool.
        if ((boolean) imageType.getMethod("isImageMapped", String.class).invoke(images, name)) return 0;
        Class<?> mappedType = Class.forName("android.gsi.MappedImage");
        Object mapping = mappedType.getConstructor().newInstance();
        boolean mapped = false;
        boolean mounted = false;
        File directory = Files.createTempDirectory(new File("/data/local/tmp").toPath(), "elysia-build-").toFile();
        try {
            imageType.getMethod("mapImageDevice", String.class, int.class, mappedType)
                    .invoke(images, name, 10_000, mapping);
            mapped = true;
            String device = (String) mappedType.getField("path").get(mapping);
            if (device == null || !device.matches("/dev/block/(dm-[0-9]+|mapper/[A-Za-z0-9_-]+)")) return 0;
            String filesystem;
            try (RandomAccessFile image = new RandomAccessFile(device, "r")) {
                image.seek(1024);
                if (Integer.reverseBytes(image.readInt()) == 0xe0f5e1e2) filesystem = "erofs";
                else {
                    image.seek(1080);
                    if (Short.reverseBytes(image.readShort()) != (short) 0xef53) return 0;
                    filesystem = "ext4";
                }
            }
            String options = "ro,nodev,nosuid,noexec" + (filesystem.equals("ext4") ? ",noload" : "");
            run("mount", "-t", filesystem, "-o", options, device, directory.getPath());
            mounted = true;
            for (String relative : new String[]{"system/build.prop", "build.prop", "system/etc/prop.default", "etc/prop.default"}) {
                File properties = new File(directory, relative);
                if (!properties.getCanonicalPath().startsWith(directory.getCanonicalPath() + "/")) continue;
                if (!properties.isFile()) continue;
                long time = SlotBuildTime.parse(readText(properties));
                if (time > 0) return time;
            }
            return 0;
        } finally {
            boolean unmounted = !mounted;
            try {
                if (mounted) { run("umount", directory.getPath()); unmounted = true; }
            } finally {
                // If unmount fails, exiting the private namespace releases it; leave its mapper alone.
                if (mapped && unmounted) imageType.getMethod("unmapImageDevice", String.class).invoke(images, name);
                directory.delete();
            }
        }
    }

    private static String readText(File file) throws IOException {
        if (!file.isFile() || file.length() > 1024 * 1024) return "";
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static void run(String... command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
        if (!process.waitFor(15, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IOException(command[0] + " timed out");
        }
        if (process.exitValue() != 0) throw new IOException(command[0] + " failed: " + process.exitValue());
    }
}
