package dev.multisystem.client;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;

/** A reopenable image: inspect its header now, decode and verify it while writing to DSU. */
final class ImageSource {
    static final long MAX_BYTES = 100L * 1024 * 1024 * 1024;
    interface Opener { InputStream open() throws IOException; }
    interface Verification { void verify() throws IOException; }

    static final class UnknownSizeException extends IOException {
        UnknownSizeException() { super("镜像大小未知，需要先暂存此镜像。"); }
    }

    final long sizeBytes;
    private final Opener opener;
    private final Verification verification;

    private ImageSource(long sizeBytes, Opener opener) {
        this(sizeBytes, opener, null);
    }

    private ImageSource(long sizeBytes, Opener opener, Verification verification) {
        this.sizeBytes = sizeBytes;
        this.opener = opener;
        this.verification = verification;
    }

    /** Length and bounds were already checked by the checksummed LP metadata parser. */
    static ImageSource rawPartition(long sizeBytes, Opener opener) throws IOException {
        if (sizeBytes <= 0 || sizeBytes > MAX_BYTES || sizeBytes % 512 != 0) throw new IOException("super 分区大小异常。");
        return new ImageSource(sizeBytes, () -> new BufferedInputStream(opener.open(), 64 * 1024));
    }

    ImageSource withVerification(Verification verification) {
        return new ImageSource(sizeBytes, opener, verification);
    }

    static ImageSource fromFile(File file) throws IOException {
        return inspect(file.getName(), file.length(), () -> new FileInputStream(file));
    }

    static ImageSource inspect(String name, long sourceBytes, Opener encoded) throws IOException {
        boolean gzip = name.toLowerCase(Locale.ROOT).endsWith(".gz");
        Opener decoded = () -> {
            InputStream input = encoded.open();
            if (input == null) throw new IOException("无法打开镜像：" + name);
            try {
                return new BufferedInputStream(gzip ? new GZIPInputStream(input, 256 * 1024) : input, 64 * 1024);
            } catch (IOException failure) {
                input.close();
                throw failure;
            }
        };
        long size;
        try (InputStream input = decoded.open()) {
            byte[] head = new byte[28];
            int length = 0;
            while (length < head.length) {
                int count = input.read(head, length, head.length - length);
                if (count < 0) break;
                length += count;
            }
            if (length < 4) throw new IOException("镜像为空或头部被截断。");
            if (SuperImage.isSparse(head)) {
                if (length < 28) throw new IOException("sparse 头不完整。");
                ByteBuffer header = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
                long blockSize = Integer.toUnsignedLong(header.getInt(12));
                long blocks = Integer.toUnsignedLong(header.getInt(16));
                long chunks = Integer.toUnsignedLong(header.getInt(20));
                if (header.getShort(4) != 1 || Short.toUnsignedInt(header.getShort(8)) < 28
                        || Short.toUnsignedInt(header.getShort(10)) < 12 || blockSize == 0
                        || blockSize > Integer.MAX_VALUE || blockSize % 4 != 0 || blocks == 0
                        || blocks > MAX_BYTES / blockSize || chunks > 1_000_000) {
                    throw new IOException("sparse 头或输出大小异常。");
                }
                size = blocks * blockSize;
            } else {
                if (gzip || sourceBytes < 0) throw new UnknownSizeException();
                if ((head[0] & 255) == 0x1f && (head[1] & 255) == 0x8b) {
                    throw new IOException("gzip 镜像请保留 .img.gz 后缀。");
                }
                size = sourceBytes;
            }
        }
        if (size <= 0) throw new IOException("镜像 " + name + " 的长度无效：" + size + " 字节。");
        if (size > MAX_BYTES) throw new IOException("镜像 " + name + " 的长度为 " + size + " 字节，超过 100 GiB 上限。");
        if (size % 512 != 0) {
            throw new IOException("镜像 " + name + " 的长度为 " + size + " 字节，未按 512 字节对齐；请确认文件完整且未被错误压缩或改名。");
        }
        return new ImageSource(size, decoded);
    }

    void writeTo(OutputStream output) throws IOException {
        try (InputStream input = opener.open()) {
            long[] written = {0};
            OutputStream checked = new OutputStream() {
                @Override public void write(int value) throws IOException {
                    write(new byte[]{(byte) value}, 0, 1);
                }
                @Override public void write(byte[] buffer, int offset, int count) throws IOException {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("镜像写入已取消。");
                    if (count > sizeBytes - written[0]) throw new IOException("镜像输出超出声明大小。");
                    output.write(buffer, offset, count);
                    written[0] += count;
                }
            };
            SuperImage.copyToRaw(input, checked, sizeBytes, null);
            // Also consume EOF for sparse inputs: ZIP CRC and gzip trailers must be verified.
            if (input.read() != -1) throw new IOException("sparse 镜像包含多余数据。");
            if (written[0] != sizeBytes) throw new IOException("镜像被截断，实际长度与声明大小不符。");
            if (verification != null) verification.verify();
        }
    }

    static InputStream checkedZip(InputStream input, long expectedBytes, long expectedCrc) {
        return new FilterInputStream(input) {
            final CRC32 crc = new CRC32();
            long count;
            boolean verified;
            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) == -1 ? -1 : one[0] & 255;
            }
            @Override public int read(byte[] buffer, int offset, int length) throws IOException {
                int size = in.read(buffer, offset, length);
                if (size > 0) {
                    count += size;
                    if (count > MAX_BYTES || (expectedBytes >= 0 && count > expectedBytes)) {
                        throw new IOException("ZIP 镜像超出声明大小。");
                    }
                    crc.update(buffer, offset, size);
                    // A gzip decoder can stop at its own trailer without requesting ZIP EOF.
                    if (expectedBytes >= 0 && count == expectedBytes) verify();
                } else if (size == -1 && !verified) {
                    verify();
                }
                return size;
            }
            private void verify() throws IOException {
                if (verified) return;
                if (expectedBytes >= 0 && count != expectedBytes) throw new IOException("ZIP 镜像长度不符。");
                if (expectedCrc >= 0 && crc.getValue() != expectedCrc) throw new IOException("ZIP 镜像 CRC32 校验失败。");
                verified = true;
            }
        };
    }
}
