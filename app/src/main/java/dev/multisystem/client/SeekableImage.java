package dev.multisystem.client;

import java.io.Closeable;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.SeekableByteChannel;

/** Positional readers share an authorized handle, never reopen its path or close each other's streams. */
final class SeekableImage implements Closeable {
    private final FileInputStream owner;
    private final FileChannel channel;
    final long sizeBytes;

    SeekableImage(FileInputStream owner) throws IOException {
        this.owner = owner;
        channel = owner.getChannel();
        sizeBytes = channel.size();
    }

    static SeekableImage open(File file) throws IOException {
        FileInputStream input = new FileInputStream(file);
        try { return new SeekableImage(input); }
        catch (IOException failure) { input.close(); throw failure; }
    }

    int read(long position, byte[] bytes, int offset, int length) throws IOException {
        if (position < 0) throw new IOException("镜像读取位置异常。");
        if (length == 0) return 0;
        if (position >= sizeBytes) return -1;
        return channel.read(ByteBuffer.wrap(bytes, offset, (int) Math.min(length, sizeBytes - position)), position);
    }

    void readFully(long position, byte[] bytes) throws IOException {
        int done = 0;
        while (done < bytes.length) {
            int count = read(position + done, bytes, done, bytes.length - done);
            if (count < 0) throw new EOFException("镜像被截断。");
            done += count;
        }
    }

    InputStream openStream() { return openStream(0, sizeBytes); }

    InputStream openStream(long start, long length) {
        if (start < 0 || length < 0 || start > sizeBytes - length) throw new IllegalArgumentException("镜像读取范围越界。");
        return new InputStream() {
            long position;
            boolean closed;
            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) == -1 ? -1 : one[0] & 255;
            }
            @Override public int read(byte[] bytes, int offset, int count) throws IOException {
                if (closed) throw new IOException("镜像流已关闭。");
                if (count == 0) return 0;
                if (position >= length) return -1;
                int read = SeekableImage.this.read(start + position, bytes, offset, (int) Math.min(count, length - position));
                if (read < 0) throw new EOFException("镜像被截断。");
                position += read;
                return read;
            }
            @Override public void close() { closed = true; }
        };
    }

    /** The archive owns this view; the PreparedRom owns the underlying handle. */
    SeekableByteChannel archiveChannel() {
        return new SeekableByteChannel() {
            long position;
            boolean open = true;
            @Override public int read(ByteBuffer buffer) throws IOException {
                if (!isOpen()) throw new java.nio.channels.ClosedChannelException();
                int count = channel.read(buffer, position);
                if (count > 0) position += count;
                return count;
            }
            @Override public long position() { return position; }
            @Override public SeekableByteChannel position(long value) {
                if (value < 0) throw new IllegalArgumentException("Negative position");
                position = value;
                return this;
            }
            @Override public long size() { return sizeBytes; }
            @Override public int write(ByteBuffer buffer) { throw new java.nio.channels.NonWritableChannelException(); }
            @Override public SeekableByteChannel truncate(long size) { throw new java.nio.channels.NonWritableChannelException(); }
            @Override public boolean isOpen() { return open && channel.isOpen(); }
            @Override public void close() { open = false; }
        };
    }

    @Override public void close() throws IOException { owner.close(); }
}
