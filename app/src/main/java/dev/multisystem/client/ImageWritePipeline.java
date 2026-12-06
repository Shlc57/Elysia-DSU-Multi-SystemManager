package dev.multisystem.client;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/** Overlap decode/CRC and root writes with four reusable 1 MiB buffers and backpressure. */
final class ImageWritePipeline {
    private static final int BUFFER_BYTES = 1024 * 1024;
    private static final int BUFFER_COUNT = 4;
    private static final Chunk END = new Chunk(null);

    private static final class Chunk {
        final byte[] bytes;
        int count;
        Chunk(byte[] bytes) { this.bytes = bytes; }
    }

    static void write(CommandRunner.StreamWriter source, OutputStream target) throws IOException {
        ArrayBlockingQueue<Chunk> free = new ArrayBlockingQueue<>(BUFFER_COUNT);
        ArrayBlockingQueue<Chunk> ready = new ArrayBlockingQueue<>(BUFFER_COUNT);
        for (int i = 0; i < BUFFER_COUNT; i++) free.add(new Chunk(new byte[BUFFER_BYTES]));
        FutureTask<Void> decoding = new FutureTask<>(() -> {
            try {
                OutputStream staging = new OutputStream() {
                    Chunk chunk;
                    @Override public void write(int value) throws IOException { write(new byte[]{(byte) value}, 0, 1); }
                    @Override public void write(byte[] bytes, int offset, int count) throws IOException {
                        while (count > 0) {
                            if (chunk == null) chunk = take(free);
                            int copied = Math.min(count, BUFFER_BYTES - chunk.count);
                            System.arraycopy(bytes, offset, chunk.bytes, chunk.count, copied);
                            chunk.count += copied;
                            offset += copied;
                            count -= copied;
                            if (chunk.count == BUFFER_BYTES) publishChunk();
                        }
                    }
                    @Override public void flush() throws IOException { if (chunk != null) publishChunk(); }
                    private void publishChunk() throws IOException {
                        put(ready, chunk);
                        chunk = null;
                    }
                };
                source.writeTo(staging);
                // The final partial buffer is published only after the source's EOF/CRC checks pass.
                staging.flush();
            } finally {
                put(ready, END);
            }
            return null;
        });
        Thread producer = new Thread(decoding, "rom-image-decode");
        producer.setDaemon(true);
        producer.start();
        try {
            while (true) {
                Chunk chunk = take(ready);
                if (chunk == END) break;
                target.write(chunk.bytes, 0, chunk.count);
                chunk.count = 0;
                put(free, chunk);
            }
            decoding.get();
        } catch (ExecutionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            throw new IOException("镜像解码或校验失败：" + cause, cause);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("镜像传输已取消。");
        } finally {
            decoding.cancel(true);
            producer.interrupt();
            try { producer.join(5000); }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); }
            if (producer.isAlive()) throw new IOException("镜像解码线程未能及时结束。");
        }
    }

    private static Chunk take(ArrayBlockingQueue<Chunk> queue) throws IOException {
        try { return queue.take(); }
        catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("镜像传输已取消。");
        }
    }

    private static void put(ArrayBlockingQueue<Chunk> queue, Chunk chunk) throws IOException {
        try { queue.put(chunk); }
        catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("镜像传输已取消。");
        }
    }
}
