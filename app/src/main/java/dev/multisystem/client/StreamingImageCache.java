package dev.multisystem.client;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;

/** One decoder fills a private sparse cache while partition readers wait only for their own extents. */
final class StreamingImageCache implements Closeable, SuperImage.Availability {
    final File file;
    private final long sizeBytes;
    private final Thread producer;
    private long available;
    private boolean finished;
    private boolean closed;
    private IOException failure;

    StreamingImageCache(ImageSource source, File directory, RomImageImporter.Progress progress) throws IOException {
        sizeBytes = source.sizeBytes;
        file = File.createTempFile("super-stream-", ".img", directory);
        try (RandomAccessFile output = new RandomAccessFile(file, "rw")) {
            // Logical length is needed to validate LP extent bounds; no full-size allocation or zero fill.
            output.setLength(sizeBytes);
        } catch (IOException failure) {
            file.delete();
            throw failure;
        }
        producer = new Thread(() -> produce(source, directory, progress), "rom-super-decode");
        producer.setDaemon(true);
        producer.start();
    }

    private void produce(ImageSource source, File directory, RomImageImporter.Progress progress) {
        try (RandomAccessFile output = new RandomAccessFile(file, "rw")) {
            source.writeTo(new OutputStream() {
                long written;
                long nextSpaceCheck;
                long lastReport;
                @Override public void write(int value) throws IOException { write(new byte[]{(byte) value}, 0, 1); }
                @Override public void write(byte[] buffer, int offset, int count) throws IOException {
                    synchronized (StreamingImageCache.this) {
                        if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("super 展开已取消。");
                    }
                    if (written >= nextSpaceCheck) {
                        if (directory.getUsableSpace() < 64L * 1024 * 1024 + count) throw new IOException("super 暂存空间不足。");
                        nextSpaceCheck = written + 16L * 1024 * 1024;
                    }
                    output.write(buffer, offset, count);
                    written += count;
                    synchronized (StreamingImageCache.this) {
                        available = written;
                        StreamingImageCache.this.notifyAll();
                    }
                    long now = System.nanoTime();
                    if (progress != null && now - lastReport >= 250_000_000L) {
                        lastReport = now;
                        progress.onProgress("正在流式展开 super 镜像", written, sizeBytes);
                    }
                }
            });
        } catch (Exception error) {
            synchronized (this) {
                failure = error instanceof IOException ? (IOException) error : new IOException("super 展开失败。", error);
            }
        } finally {
            synchronized (this) { finished = true; notifyAll(); }
        }
    }

    @Override public synchronized void await(long offset, long length) throws IOException {
        if (offset < 0 || length < 0 || offset > sizeBytes - length) throw new IOException("super 读取范围越界。");
        while (available < offset + length && !finished && !closed) waitForData();
        if (failure != null) throw new IOException("super 来源校验或展开失败：" + failure.getMessage(), failure);
        if (closed) throw new IOException("super 来源已关闭。");
        if (available < offset + length) throw new IOException("super 来源被截断。");
    }

    synchronized void verifyComplete() throws IOException {
        while (!finished && !closed) waitForData();
        if (failure != null) throw new IOException("super 来源校验失败：" + failure.getMessage(), failure);
        if (closed || available != sizeBytes) throw new IOException("super 来源未完整展开。");
    }

    synchronized long pendingBytes() { return Math.max(0, sizeBytes - available); }

    private void waitForData() throws IOException {
        try { wait(); }
        catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("等待 super 分区数据已取消。");
        }
    }

    @Override public void close() throws IOException {
        synchronized (this) { closed = true; notifyAll(); }
        producer.interrupt();
        try { producer.join(15_000); }
        catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("关闭 super 来源已取消。");
        }
        if (producer.isAlive()) throw new IOException("super 解码线程尚未结束。");
    }
}
