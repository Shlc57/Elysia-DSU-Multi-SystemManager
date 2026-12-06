package dev.multisystem.client;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipEntry;

/** The default DEFLATE reader uses 512-byte input buffers, which is costly for multi-GiB images. */
final class ZipImageStreams {
    static final int INPUT_BUFFER_BYTES = 256 * 1024;

    static InputStream open(ZipFile zip, ZipArchiveEntry entry) throws IOException {
        if (!zip.canReadEntryData(entry)) throw new IOException("ZIP 镜像使用了不支持的压缩或加密格式。");
        InputStream decoded;
        if (entry.getMethod() == ZipEntry.DEFLATED) {
            InputStream raw = zip.getRawInputStream(entry);
            if (raw == null) throw new IOException("无法打开 ZIP 分区。");
            Inflater inflater = new Inflater(true);
            // Raw DEFLATE can require one padding byte after the bounded compressed entry.
            decoded = new InflaterInputStream(new SequenceInputStream(raw,
                    new ByteArrayInputStream(new byte[]{0})), inflater, INPUT_BUFFER_BYTES) {
                private boolean closed;
                @Override public void close() throws IOException {
                    if (closed) return;
                    closed = true;
                    try { super.close(); }
                    finally { inflater.end(); }
                }
            };
        } else if (entry.getMethod() == ZipEntry.STORED) {
            decoded = zip.getRawInputStream(entry);
            if (decoded == null) throw new IOException("无法打开 ZIP 分区。");
        } else {
            decoded = zip.getInputStream(entry);
            if (decoded == null) throw new IOException("无法打开 ZIP 分区。");
        }
        return ImageSource.checkedZip(decoded, entry.getSize(), entry.getCrc());
    }
}
