package dev.multisystem.client;

import android.content.Context;
import android.net.Uri;
import android.database.Cursor;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.system.Os;
import android.system.OsConstants;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;

/** Import only an explicit set of DSU partition images; never use archive paths as output paths. */
final class RomImageImporter {
    static final long MAX_IMAGE_BYTES = ImageSource.MAX_BYTES;
    private static final long DISK_RESERVE = 64L * 1024L * 1024L;
    private final Context context;
    private final Progress progress;

    interface Progress { void onProgress(String stage, long done, long total); }

    RomImageImporter(Context context) { this(context, null); }
    RomImageImporter(Context context, Progress progress) {
        this.context = context.getApplicationContext();
        this.progress = progress;
    }

    static final class PreparedRom implements Closeable {
        final File directory;
        final List<MultiSystemBackend.PartitionImage> partitions;
        final List<String> ignoredFiles;
        final long totalBytes;
        private final List<Closeable> resources = new ArrayList<>();
        private final List<StreamingImageCache> caches = new ArrayList<>();

        PreparedRom(File directory, List<MultiSystemBackend.PartitionImage> partitions,
                    List<String> ignoredFiles, long totalBytes) {
            this.directory = directory;
            this.partitions = partitions;
            this.ignoredFiles = ignoredFiles;
            this.totalBytes = totalBytes;
        }

        String summary() {
            StringBuilder result = new StringBuilder();
            for (MultiSystemBackend.PartitionImage part : partitions) {
                result.append("• ").append(part.partition).append("  ·  ")
                        .append(formatBytes(part.image.sizeBytes)).append('\n');
            }
            result.append("合计：").append(formatBytes(totalBytes));
            if (!ignoredFiles.isEmpty()) result.append("\n\n未安装：").append(String.join("、", ignoredFiles));
            return result.toString();
        }

        PreparedRom keep(Closeable resource) { resources.add(resource); return this; }

        long pendingTemporaryBytes() {
            long bytes = 0;
            for (StreamingImageCache cache : caches) bytes = Math.addExact(bytes, cache.pendingBytes());
            return bytes;
        }

        @Override public void close() throws IOException {
            IOException failure = null;
            // Stop decoders before closing their ZIP/file-descriptor sources.
            for (StreamingImageCache cache : caches) {
                try { cache.close(); }
                catch (IOException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
            }
            caches.clear();
            for (int i = resources.size() - 1; i >= 0; i--) {
                try { resources.get(i).close(); }
                catch (IOException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
            }
            resources.clear();
            if (failure != null) throw failure;
        }
    }

    static final class NamedUri {
        final String name;
        final Uri uri;
        NamedUri(String name, Uri uri) { this.name = name; this.uri = uri; }
    }

    PreparedRom fromFile(Uri uri, String displayName, File directory) throws Exception {
        prepareDirectory(directory);
        report(progress, "正在读取镜像目录和分区头…", 0, -1);
        ParcelFileDescriptor descriptor = openSeekable(uri);
        if (descriptor != null) {
            SeekableImage source = null;
            try {
                // AutoCloseInputStream owns the granted descriptor. Positional channel reads preserve
                // independent cursors without reopening /proc/self/fd (blocked for SAF/FUSE handles).
                source = new SeekableImage(new ParcelFileDescriptor.AutoCloseInputStream(descriptor));
                return fromSeekable(source, displayName, directory, progress);
            } catch (Exception failure) {
                try { if (source != null) source.close(); else descriptor.close(); }
                catch (IOException close) { failure.addSuppressed(close); }
                throw failure;
            }
        }
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("无法打开所选文件。");
            return fromStream(input, displayName, directory, documentSize(uri), progress);
        }
    }

    private ParcelFileDescriptor openSeekable(Uri uri) {
        ParcelFileDescriptor descriptor = null;
        try {
            descriptor = context.getContentResolver().openFileDescriptor(uri, "r");
            if (descriptor != null) {
                Os.lseek(descriptor.getFileDescriptor(), 0, OsConstants.SEEK_SET);
                return descriptor;
            }
        } catch (Exception ignored) { }
        if (descriptor != null) try { descriptor.close(); } catch (IOException ignored) { }
        return null;
    }

    private long documentSize(Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getLong(0);
        } catch (Exception ignored) { }
        return -1;
    }

    /** Takes ownership of source only when preparation succeeds. */
    static PreparedRom fromSeekable(SeekableImage source, String displayName, File directory, Progress progress) throws Exception {
        prepareDirectory(directory);
        if (displayName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            return extractZip(source, directory, progress);
        }
        byte[] header = new byte[4];
        source.readFully(0, header);
        if (isSuperImage(displayName) && !displayName.toLowerCase(Locale.ROOT).endsWith(".gz")
                && !SuperImage.isSparse(header)) {
            return extractSuper(source, directory, new ArrayList<>(), null).keep(source);
        }
        PreparedRom rom;
        try {
            ImageSource image = ImageSource.inspect(displayName, source.sizeBytes, source::openStream);
            if (isSuperImage(displayName)) {
                rom = streamSuper(image, directory, new ArrayList<>(), progress);
            } else {
                List<MultiSystemBackend.PartitionImage> parts = new ArrayList<>();
                parts.add(new MultiSystemBackend.PartitionImage(singlePartition(displayName), image));
                rom = result(directory, parts, new ArrayList<>());
            }
        } catch (ImageSource.UnknownSizeException unknown) {
            try (InputStream input = source.openStream()) {
                rom = fromStream(input, displayName, directory, source.sizeBytes, progress);
            }
        }
        return rom.keep(source);
    }

    static PreparedRom fromStream(InputStream input, String filename, File directory) throws Exception {
        return fromStream(input, filename, directory, -1, null);
    }

    private static PreparedRom fromStream(InputStream input, String filename, File directory,
                                          long sourceBytes, Progress progress) throws Exception {
        prepareDirectory(directory);
        List<String> ignored = new ArrayList<>();
        if (filename.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            File archive = new File(directory, "rom-source.zip");
            report(progress, "正在缓存无法随机读取的镜像包…", 0, sourceBytes);
            try (OutputStream out = boundedOutput(archive, directory)) {
                copy(input, out, "正在缓存镜像包", sourceBytes, progress);
            }
            return extractZip(archive, directory, progress);
        }
        if (isSuperImage(filename)) {
            File source = new File(directory, "super-raw.img");
            saveNormalized(input, filename, source, directory, sourceBytes, progress);
            return extractSuper(source, directory, ignored);
        }
        String partition = singlePartition(filename);
        File output = new File(directory, partition + ".img");
        saveNormalized(input, filename, output, directory, sourceBytes, progress);
        List<MultiSystemBackend.PartitionImage> parts = new ArrayList<>();
        parts.add(new MultiSystemBackend.PartitionImage(partition, output));
        return result(directory, parts, ignored);
    }

    private static String singlePartition(String filename) throws IOException {
        String partition = MultiSystemBackend.partitionFromFilename(filename);
        if (partition == null) {
            // A single GSI commonly has a release-specific name. Never reinterpret known
            // firmware/container names as system images.
            String lower = filename.toLowerCase(Locale.ROOT);
            if (!(lower.endsWith(".img") || lower.endsWith(".img.gz"))
                    || lower.matches("(?:boot|init_boot|vendor_boot|recovery|dtbo|vbmeta.*|userdata|persist|super_empty)(?:_[ab])?\\.img(?:\\.gz)?")) {
                throw new IOException("无法识别可安装镜像；请选择 system.img、多分区镜像 ZIP 或 super.img。");
            }
            partition = "system";
        }
        return partition;
    }

    static PreparedRom extractZip(File archive, File directory, Progress progress) throws Exception {
        SeekableImage source = SeekableImage.open(archive);
        try { return extractZip(source, directory, progress); }
        catch (Exception failure) { source.close(); throw failure; }
    }

    private static PreparedRom extractZip(SeekableImage source, File directory, Progress progress) throws Exception {
        prepareDirectory(directory);
        report(progress, "正在读取 ZIP 分区目录…", 0, -1);
        List<MultiSystemBackend.PartitionImage> parts = new ArrayList<>();
        List<String> ignored = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        ArrayList<ZipArchiveEntry> entries = new ArrayList<>();
        ZipArchiveEntry superEntry = null;
        ZipFile zip = ZipFile.builder().setSeekableByteChannel(source.archiveChannel()).get();
        try {
            Enumeration<ZipArchiveEntry> enumeration = zip.getEntries();
            int count = 0;
            while (enumeration.hasMoreElements()) {
                ZipArchiveEntry entry = enumeration.nextElement();
                if (++count > 10000) throw new IOException("ZIP 条目过多。");
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                if (name.startsWith("/") || name.contains(":")) throw new IOException("ZIP 包含不安全路径。");
                for (String component : name.split("/")) {
                    if (component.equals("..")) throw new IOException("ZIP 包含父目录路径。");
                }
                String base = name.substring(name.lastIndexOf('/') + 1);
                String partition = MultiSystemBackend.partitionFromFilename(base);
                if (isSuperImage(base)) {
                    if (superEntry != null) throw new IOException("ZIP 包含多个 super 镜像。");
                    superEntry = entry;
                } else if (partition != null) {
                    if (!seen.add(partition)) throw new IOException("ZIP 包含重复分区（含 A/B）：" + partition);
                    entries.add(entry);
                } else if ((base.endsWith(".img") || base.equals("payload.bin")) && ignored.size() < 24) {
                    ignored.add(base);
                }
            }
            if (superEntry != null) {
                if (!entries.isEmpty()) throw new IOException("ZIP 同时包含 super 和独立分区；请只保留一种镜像来源。");
                ZipArchiveEntry entry = superEntry;
                if (!zip.canReadEntryData(entry)) throw new IOException("ZIP 镜像使用了不支持的压缩或加密格式。");
                ImageSource.Opener opener = () -> ZipImageStreams.open(zip, entry);
                try {
                    ImageSource image = ImageSource.inspect(entry.getName(), entry.getSize(), opener);
                    return streamSuper(image, directory, ignored, progress).keep(source).keep(zip);
                } catch (ImageSource.UnknownSizeException unknown) {
                    File staged = new File(directory, "super-raw.img");
                    try (InputStream input = opener.open()) {
                        saveNormalized(input, entry.getName(), staged, directory, entry.getSize(), progress);
                    }
                    return extractSuper(staged, directory, ignored).keep(source).keep(zip);
                }
            }
            for (ZipArchiveEntry entry : entries) {
                if (!zip.canReadEntryData(entry)) throw new IOException("ZIP 镜像使用了不支持的压缩或加密格式。");
                String name = entry.getName().replace('\\', '/');
                String partition = MultiSystemBackend.partitionFromFilename(name.substring(name.lastIndexOf('/') + 1));
                ImageSource.Opener opener = () -> ZipImageStreams.open(zip, entry);
                try {
                    parts.add(new MultiSystemBackend.PartitionImage(partition, ImageSource.inspect(name, entry.getSize(), opener)));
                } catch (ImageSource.UnknownSizeException unknown) {
                    File output = new File(directory, partition + ".img");
                    try (InputStream input = opener.open()) {
                        saveNormalized(input, name, output, directory, entry.getSize(), progress);
                    }
                    parts.add(new MultiSystemBackend.PartitionImage(partition, output));
                }
            }
            return result(directory, parts, ignored).keep(source).keep(zip);
        } catch (Exception failure) {
            zip.close();
            throw failure;
        }
    }

    PreparedRom fromFolder(List<NamedUri> files, File directory) throws Exception {
        prepareDirectory(directory);
        List<MultiSystemBackend.PartitionImage> parts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        // Validate the complete input set before creating or overwriting any staged file.
        boolean hasSuper = false;
        for (NamedUri file : files) {
            if (isSuperImage(file.name)) {
                if (hasSuper) throw new IOException("选择了多个 super 镜像。");
                hasSuper = true;
            } else {
                String partition = MultiSystemBackend.partitionFromFilename(file.name);
                if (partition == null) throw new IOException("多选时文件名必须明确对应分区：" + file.name);
                if (!seen.add(partition)) throw new IOException("选择了重复分区（含 A/B）：" + partition);
            }
        }
        if (hasSuper && files.size() != 1) throw new IOException("super 与独立分区不能混合安装。");
        if (hasSuper) return fromFile(files.get(0).uri, files.get(0).name, directory);
        List<PreparedRom> children = new ArrayList<>();
        try {
            for (NamedUri file : files) {
                PreparedRom child = fromFile(file.uri, file.name, directory);
                children.add(child);
                parts.addAll(child.partitions);
            }
            PreparedRom rom = result(directory, parts, new ArrayList<>());
            for (PreparedRom child : children) rom.keep(child);
            return rom;
        } catch (Exception failure) {
            for (PreparedRom child : children) try { child.close(); } catch (IOException close) { failure.addSuppressed(close); }
            throw failure;
        }
    }

    private static PreparedRom extractSuper(File source, File directory, List<String> ignored) throws Exception {
        return extractSuper(source, directory, ignored, null);
    }

    static PreparedRom streamSuper(ImageSource source, File directory, List<String> ignored, Progress progress) throws Exception {
        prepareDirectory(directory);
        StreamingImageCache cache = new StreamingImageCache(source, directory, progress);
        try { return extractSuper(cache.file, directory, ignored, cache); }
        catch (Exception failure) {
            try { cache.close(); } catch (IOException close) { failure.addSuppressed(close); }
            throw failure;
        }
    }

    private static PreparedRom extractSuper(File source, File directory, List<String> ignored,
                                            StreamingImageCache cache) throws Exception {
        SeekableImage handle = SeekableImage.open(source);
        try { return extractSuper(handle, directory, ignored, cache).keep(handle); }
        catch (Exception failure) { handle.close(); throw failure; }
    }

    private static PreparedRom extractSuper(SeekableImage source, File directory, List<String> ignored,
                                            StreamingImageCache cache) throws Exception {
        SuperImage.Info info = SuperImage.parse(source, cache);
        if (!info.error.isEmpty()) throw new IOException("解析 super.img 失败：" + info.error);
        List<MultiSystemBackend.PartitionImage> parts = new ArrayList<>();
        for (SuperImage.Partition part : info.partitions) {
            ImageSource image = ImageSource.rawPartition(part.size, () -> SuperImage.openPartition(source, part, cache));
            parts.add(new MultiSystemBackend.PartitionImage(part.name, image));
        }
        PreparedRom rom = result(directory, parts, ignored);
        if (cache != null) {
            rom.caches.add(cache);
            int last = rom.partitions.size() - 1;
            MultiSystemBackend.PartitionImage part = rom.partitions.get(last);
            // No slot can become complete until the entire container's sparse/gzip/ZIP checks pass.
            rom.partitions.set(last, new MultiSystemBackend.PartitionImage(part.partition,
                    part.image.withVerification(cache::verifyComplete)));
        }
        return rom;
    }

    static boolean isSuperImage(String name) {
        return "super.img".equalsIgnoreCase(name) || "super.img.gz".equalsIgnoreCase(name);
    }

    private static PreparedRom result(File directory, List<MultiSystemBackend.PartitionImage> parts,
                                      List<String> ignored) throws Exception {
        // A folder may contain one explicit non-system partition; validate the complete set at its caller.
        if (parts.isEmpty()) throw new IOException("镜像包没有可安装的分区。");
        parts.sort((a, b) -> MultiSystemBackend.partitionOrder(a.partition) - MultiSystemBackend.partitionOrder(b.partition));
        long total = 0L;
        for (MultiSystemBackend.PartitionImage part : parts) total = Math.addExact(total, part.image.sizeBytes);
        return new PreparedRom(directory, parts, ignored, total);
    }

    private static void saveNormalized(InputStream input, String filename, File output, File directory,
                                       long sourceBytes, Progress progress) throws Exception {
        String stage = "正在展开 " + filename;
        report(progress, stage, 0, -1);
        boolean gzip = filename.toLowerCase(Locale.ROOT).endsWith(".gz");
        InputStream source = gzip ? new GZIPInputStream(input, 256 * 1024) : input;
        long[] lastReport = {0};
        try (BufferedInputStream buffered = new BufferedInputStream(source, 256 * 1024);
             OutputStream target = boundedOutput(output, directory)) {
            SuperImage.copyToRaw(buffered, target, gzip ? -1 : sourceBytes, (done, total) -> {
                long now = System.nanoTime();
                if (now - lastReport[0] >= 250_000_000L) {
                    lastReport[0] = now;
                    report(progress, stage, done, total);
                }
            });
            if (buffered.read() != -1) throw new IOException("sparse 镜像包含多余数据。");
        }
        long imageBytes = output.length();
        if (imageBytes == 0) throw new IOException("镜像 " + filename + " 展开后为空。");
        if (imageBytes % 512L != 0) {
            throw new IOException("镜像 " + filename + " 展开后长度为 " + imageBytes
                    + " 字节，未按 512 字节对齐；请确认文件完整且格式受支持。");
        }
        report(progress, stage, output.length(), output.length());
    }

    private static void prepareDirectory(File directory) throws IOException {
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("无法创建镜像暂存目录。");
    }

    private static OutputStream boundedOutput(File file, File directory) throws IOException {
        if (directory.getUsableSpace() < DISK_RESERVE) throw new IOException("暂存空间不足（预留 64 MiB）。");
        return new FilterOutputStream(new FileOutputStream(file)) {
            long written;
            long nextSpaceCheck;
            @Override public void write(int value) throws IOException { write(new byte[]{(byte) value}, 0, 1); }
            @Override public void write(byte[] buffer, int offset, int count) throws IOException {
                if (Thread.currentThread().isInterrupted()) throw new IOException("导入已取消。");
                if (count > MAX_IMAGE_BYTES - written) throw new IOException("单个镜像超过 100 GiB 上限。");
                if (written >= nextSpaceCheck) {
                    if (directory.getUsableSpace() < DISK_RESERVE + count) throw new IOException("暂存空间不足（预留 64 MiB）。");
                    nextSpaceCheck = written + 16L * 1024 * 1024;
                }
                out.write(buffer, offset, count);
                written += count;
            }
        };
    }

    private static long copy(InputStream input, OutputStream output, String stage, long total, Progress progress) throws IOException {
        long copied = 0L;
        long lastReport = 0;
        byte[] buffer = new byte[1024 * 1024];
        int count;
        while ((count = input.read(buffer)) != -1) {
            output.write(buffer, 0, count);
            copied += count;
            long now = System.nanoTime();
            if (now - lastReport >= 250_000_000L) {
                lastReport = now;
                report(progress, stage, copied, total);
            }
        }
        report(progress, stage, copied, copied);
        return copied;
    }

    private static void report(Progress progress, String stage, long done, long total) {
        if (progress != null) progress.onProgress(stage, done, total);
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KiB", bytes / 1024d);
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.ROOT, "%.1f MiB", bytes / 1048576d);
        return String.format(Locale.ROOT, "%.2f GiB", bytes / 1073741824d);
    }
}
