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
        if (!metadata.getCanonicalFile().equals(metadata) || !data.getCanonicalFile().equals(data)) {
            throw new IOException("槽位目录包含符号链接。");
        }
        String installDir = readText(new File(metadata, "install_dir")).trim().replaceFirst("/+$", "");
        if (!data.getPath().equals(installDir)) throw new IOException("install_dir 与槽位目录不匹配。");
        if (new File(data, ".elysia-installing").exists()) throw new IOException("槽位仍有未完成标记。");
        File complete = new File(metadata, "complete");
        if (!"OK".equals(readText(complete).trim())) throw new IOException("槽位缺少完成标记。");
        File lp = new File(metadata, "lp_metadata");
        String stamp = complete.lastModified() + ":" + lp.lastModified() + ":" + lp.length();
        File cache = new File(metadata, ".elysia-build-time");
        if (!cache.getCanonicalFile().equals(cache)) throw new IOException("构建时间缓存路径异常。");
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
            if (!slot.equals(running)) throw new IOException("运行 DSU 时不能探测其他槽位的文件系统。");
            // Some ROMs expose only the human-readable date properties at runtime.
            // Parse those too, using the same precedence as the mounted build.prop path.
            StringBuilder buildProperties = new StringBuilder();
            for (String key : new String[]{"ro.system.build.date.utc", "ro.build.date.utc",
                    "ro.system.build.date", "ro.build.date"}) {
                String value = (String) properties.getMethod("get", String.class).invoke(null, key);
                buildProperties.append(key).append('=').append(value).append('\n');
            }
            time = SlotBuildTime.parse(buildProperties.toString());
        } else {
            if ((boolean) gsiType.getMethod("isGsiInstallInProgress").invoke(gsi)) throw new IOException("DSU 正在安装，暂缓读取构建时间。");
            // A single backing segment is already a complete raw filesystem. Mount it read-only
            // via a private loop device instead of taking the globally named system_gsi mapper.
            File image = new File(data, "system_gsi.img");
            File segment = new File(data, "system_gsi.img.0000");
            if (segment.isFile() && !new File(data, "system_gsi.img.0001").exists()) image = segment;
            if (image.isFile() && image.length() > 1082 && image.getCanonicalFile().equals(image)) {
                time = readFilesystem(image.getPath());
            } else {
                time = readImage(slot);
            }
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
        if (binder == null) {
            // gsid is lazy and may have stopped since the slot list was loaded.
            run("gsi_tool", "status");
            binder = (IBinder) manager.getMethod("getService", String.class).invoke(null, "gsiservice");
        }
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
        if ((boolean) imageType.getMethod("isImageMapped", String.class).invoke(images, name)) throw new IOException("system_gsi 映射正在被占用。");
        Class<?> mappedType = Class.forName("android.gsi.MappedImage");
        Object mapping = mappedType.getConstructor().newInstance();
        boolean mapped = false;
        boolean safeToUnmap = true;
        try {
            imageType.getMethod("mapImageDevice", String.class, int.class, mappedType)
                    .invoke(images, name, 10_000, mapping);
            mapped = true;
            String device = (String) mappedType.getField("path").get(mapping);
            if (device == null || !device.matches("/dev/block/(dm-[0-9]+|mapper/[A-Za-z0-9_-]+)")) {
                throw new IOException("映射未返回有效的块设备路径。");
            }
            return readFilesystem(device);
        } catch (MountCleanupException failure) {
            // Exiting the private namespace releases a failed mount. Do not remove a live mapper.
            safeToUnmap = false;
            throw failure;
        } finally {
            if (mapped && safeToUnmap && !(boolean) imageType.getMethod("unmapImageDevice", String.class).invoke(images, name)) {
                throw new IOException("构建时间探测未能释放 system_gsi 映射。");
            }
        }
    }

    /** Caller must already be in the private mount namespace. Also supports loop-backed test images. */
    static long readFilesystem(String device) throws Exception {
        String filesystem;
        try (RandomAccessFile image = new RandomAccessFile(device, "r")) {
            image.seek(1024);
            if (Integer.reverseBytes(image.readInt()) == 0xe0f5e1e2) filesystem = "erofs";
            else {
                image.seek(1080);
                if (Short.reverseBytes(image.readShort()) != (short) 0xef53) throw new IOException("system 镜像不是可识别的 ext4/EROFS 文件系统。");
                filesystem = "ext4";
            }
        }
        File directory = Files.createTempDirectory(new File("/data/local/tmp").toPath(), "elysia-build-").toFile();
        boolean mounted = false;
        try {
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
            throw new IOException("system 镜像属性文件中未找到有效的构建日期。");
        } finally {
            try { if (mounted) run("umount", directory.getPath()); }
            catch (Exception failure) { throw new MountCleanupException(failure); }
            finally { directory.delete(); }
        }
    }

    private static final class MountCleanupException extends IOException {
        MountCleanupException(Exception cause) { super("构建时间探测的只读挂载尚未释放。", cause); }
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
