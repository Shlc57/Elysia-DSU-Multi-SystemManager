package dev.multisystem.client;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps image preparation and partition writes alive independently of the Activity. */
public final class InstallationService extends Service {
    static final String PREPARE = "dev.multisystem.PREPARE";
    static final String INSTALL = "dev.multisystem.INSTALL";
    static final String CANCEL = "dev.multisystem.CANCEL";
    private static final String CHANNEL = "elysia-installation";
    private static final int NOTIFICATION = 11;
    enum Phase { IDLE, PREPARING, REVIEW, WRITING, SUCCEEDED, FAILED }
    static volatile Phase phase = Phase.IDLE;
    static volatile String message = "";
    static volatile String installSummary = "";
    static volatile String slotName = "";
    static volatile String currentPartition = "";
    static volatile String progressDetail = "";
    static volatile String timingDetail = "";
    static volatile int currentPartitionIndex;
    static volatile int partitionCount;
    static volatile int progressPercent;
    static volatile int partitionProgressPercent;
    private static final ArrayList<String> OPERATION_EVENTS = new ArrayList<>();
    private static String operationId = "";
    static volatile long partitionSent;
    static volatile long partitionBytes;
    static volatile long totalSent;
    static volatile long totalBytes;
    private static Runnable listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private RomImageImporter.PreparedRom prepared;
    private long userdata;
    private File operationDirectory;
    private volatile boolean cancelled;
    private InstallProgressMetrics metrics;
    private String preparationStage = "";
    private final Runnable heartbeat = new Runnable() {
        @Override public void run() {
            if (!isBusy()) return;
            updateMetrics(false);
            updateNotification(message, progressPercent);
            publish();
            main.postDelayed(this, 1000);
        }
    };

    static boolean isBusy() { return phase == Phase.PREPARING || phase == Phase.WRITING; }
    static void listen(Runnable callback) { listener = callback; }
    static void unlisten(Runnable callback) { if (listener == callback) listener = null; }

    static synchronized void beginOperationLog() {
        // UI cursors survive process restarts; a process-local counter would reuse an old task number.
        operationId = UUID.randomUUID().toString();
        OPERATION_EVENTS.clear();
    }

    static synchronized void recordOperation(String line) { OPERATION_EVENTS.add(line); }

    static synchronized String operationId() { return operationId; }

    static synchronized ArrayList<String> operationEventsFrom(int index) {
        int start = Math.max(0, Math.min(index, OPERATION_EVENTS.size()));
        return new ArrayList<>(OPERATION_EVENTS.subList(start, OPERATION_EVENTS.size()));
    }

    @Override public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "系统安装", NotificationManager.IMPORTANCE_LOW));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) { stopSelf(); return START_NOT_STICKY; }
        String action = intent.getAction();
        if (PREPARE.equals(action)) {
            if (isBusy()) return START_NOT_STICKY;
            cancelled = false;
            slotName = intent.getStringExtra("slot");
            userdata = intent.getLongExtra("userdata", 0L);
            ArrayList<Uri> uris = intent.getParcelableArrayListExtra("uris");
            ArrayList<String> names = intent.getStringArrayListExtra("names");
            phase = Phase.PREPARING;
            message = "正在读取镜像目录和分区头…";
            preparationStage = "";
            metrics = new InstallProgressMetrics(System.nanoTime());
            progressDetail = "";
            timingDetail = "";
            currentPartition = "";
            currentPartitionIndex = 0;
            partitionCount = 0;
            progressPercent = -1;
            partitionProgressPercent = -1;
            installSummary = "";
            beginOperationLog();
            recordOperation("开始安装槽位：" + slotName + "，userdata "
                    + String.format(java.util.Locale.ROOT, "%.2f GiB", userdata / 1073741824d));
            currentPartition = "";
            totalSent = 0;
            totalBytes = 0;
            recordOperation("开始准备镜像：" + slotName);
            startForeground(NOTIFICATION, notification(message, -1));
            main.removeCallbacks(heartbeat);
            main.postDelayed(heartbeat, 1000);
            publish();
            worker.execute(() -> prepare(uris, names));
        } else if (INSTALL.equals(action) && phase == Phase.REVIEW && prepared != null) {
            phase = Phase.WRITING;
            message = "正在创建 DSU 槽并写入分区…";
            updateNotification(message, -1);
            publish();
            worker.execute(this::install);
        } else if (CANCEL.equals(action) && phase == Phase.REVIEW) {
            worker.execute(() -> {
                closePrepared();
                deleteTemporary(operationDirectory);
                finish(Phase.IDLE, "已取消，未写入设备分区。");
            });
        }
        return START_NOT_STICKY;
    }

    private void prepare(List<Uri> uris, List<String> names) {
        try {
            if (uris == null || names == null || uris.isEmpty() || uris.size() != names.size()) {
                throw new IllegalArgumentException("镜像选择信息缺失。");
            }
            File external = getExternalFilesDir(null);
            if (external == null) throw new IllegalStateException("外部存储不可用。");
            operationDirectory = new File(external, "imports/rom-" + Long.toHexString(System.nanoTime()));
            RomImageImporter importer = new RomImageImporter(this, this::onPreparationProgress);
            if (uris.size() == 1) {
                prepared = importer.fromFile(uris.get(0), names.get(0), operationDirectory);
            } else {
                ArrayList<RomImageImporter.NamedUri> inputs = new ArrayList<>();
                for (int i = 0; i < uris.size(); i++) inputs.add(new RomImageImporter.NamedUri(names.get(i), uris.get(i)));
                prepared = importer.fromFolder(inputs, operationDirectory);
            }
            if (cancelled) throw new IllegalStateException("任务已取消。");
            MultiSystemBackend.validatePartitionImages(prepared.partitions);
            installSummary = "目标槽：" + slotName + "\nuserdata："
                    + String.format(java.util.Locale.ROOT, "%.2f GiB", userdata / 1073741824d)
                    + "\n\n" + prepared.summary();
            partitionCount = prepared.partitions.size();
            synchronized (this) {
                phase = Phase.WRITING;
                totalSent = 0;
                totalBytes = prepared.totalBytes;
                progressPercent = 0;
                metrics.resetStage(System.nanoTime());
                message = "镜像目录已就绪，正在检查安装条件…";
                updateMetrics(false);
            }
            recordOperation("镜像解析完成：" + prepared.summary().replace('\n', '；'));
            updateNotification(message, -1);
            publish();
            install();
        } catch (Exception error) {
            closePrepared();
            deleteTemporary(operationDirectory);
            recordOperation("镜像准备错误：" + error.getMessage());
            finish(Phase.FAILED, "镜像准备失败，详情见设置中的安装日志。");
        }
    }

    private synchronized void onPreparationProgress(String stage, long done, long total) {
        if (phase != Phase.PREPARING) return;
        if (!stage.equals(preparationStage)) {
            preparationStage = stage;
            metrics.resetStage(System.nanoTime());
            recordOperation(stage);
        }
        message = stage;
        totalSent = done;
        totalBytes = total;
        progressPercent = InstallProgressMetrics.percent(done, total);
        updateMetrics(false);
        updateNotification(message, progressPercent);
        publish();
    }

    private void install() {
        try {
            new MultiSystemBackend(this).install(slotName, prepared.partitions, userdata, prepared.pendingTemporaryBytes(),
                    new MultiSystemBackend.InstallProgressListener() {
                @Override public void onPartitionStarted(String partition, int index, int count,
                                                          long totalBytesValue) {
                    currentPartition = partition;
                    currentPartitionIndex = index;
                    partitionCount = count;
                    partitionSent = 0;
                    partitionBytes = prepared.partitions.get(index - 1).image.sizeBytes;
                    totalBytes = totalBytesValue;
                    partitionProgressPercent = 0;
                    message = "正在分配空间并准备写入 " + partition + "（" + index + "/" + count + "）";
                    recordOperation("开始写入分区：" + partition + "（" + index + "/" + count + "）");
                    updateMetrics(false);
                    updateNotification(message, progressPercent);
                    publish();
                }

                @Override public void onPartitionProgress(String partition, long sent, long partBytes,
                                                          long aggregate, long total) {
                    currentPartition = partition;
                    partitionSent = sent;
                    partitionBytes = partBytes;
                    totalSent = aggregate;
                    totalBytes = total;
                    partitionProgressPercent = InstallProgressMetrics.percent(sent, partBytes);
                    progressPercent = InstallProgressMetrics.percent(aggregate, total);
                    message = (sent >= partBytes ? "正在校验并完成 " : "正在解压并写入 ")
                            + partition + "（" + currentPartitionIndex + "/" + partitionCount + "）";
                    updateMetrics(false);
                    updateNotification(message, progressPercent);
                    publish();
                }

                @Override public void onPartitionCompleted(String partition, int index, int count,
                                                            long aggregate, long total) {
                    totalSent = aggregate;
                    totalBytes = total;
                    progressPercent = InstallProgressMetrics.percent(aggregate, total);
                    partitionProgressPercent = 100;
                    message = partition + " 已完成（" + index + "/" + count + "）";
                    recordOperation("分区安装完成：" + partition + "（" + index + "/" + count + "）");
                    updateNotification(message, progressPercent);
                    publish();
                }

                @Override public void onFinalizing() {
                    message = "正在核对槽位和分区完整性…";
                    progressPercent = 99;
                    updateMetrics(false);
                    updateNotification(message, progressPercent);
                    publish();
                }

                @Override public void onAllocationProgress(String label) {
                    if (partitionSent > 0) return;
                    message = label;
                    updateNotification(message, progressPercent);
                    publish();
                }
            });
            progressPercent = 100;
            recordOperation("所有分区写入完成：" + slotName);
            finish(Phase.SUCCEEDED, "多分区安装完成：" + slotName + "。可选择单次启动。");
        } catch (Exception error) {
            recordOperation("安装错误：" + error.getMessage()
                    + "\n若已创建槽位，将保留未完成标记，不会覆盖或删除已有槽位。");
            finish(Phase.FAILED, "安装未完成，详情见设置中的安装日志。");
        } finally {
            closePrepared();
            deleteTemporary(operationDirectory);
        }
    }

    private void finish(Phase next, String text) {
        main.post(() -> {
            phase = next;
            message = text;
            main.removeCallbacks(heartbeat);
            updateMetrics(true);
            stopForeground(STOP_FOREGROUND_REMOVE);
            publish();
            stopSelf();
        });
    }

    private void closePrepared() {
        if (prepared == null) return;
        try { prepared.close(); }
        catch (java.io.IOException error) { recordOperation("关闭镜像资源：" + error.getMessage()); }
        prepared = null;
    }

    private void updateMetrics(boolean finished) {
        if (metrics == null) return;
        String[] details = metrics.describe(totalSent, totalBytes, System.nanoTime(), finished);
        progressDetail = details[0];
        timingDetail = details[1];
    }

    private void publish() {
        main.post(() -> { Runnable callback = listener; if (callback != null) callback.run(); });
    }

    private Notification notification(String text, int progress) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Elysia 多系统工具箱")
                .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text + "\n" + progressDetail + "\n" + timingDetail))
                .setContentIntent(pending).setOngoing(true).setOnlyAlertOnce(true)
                .setProgress(100, Math.max(0, progress), progress < 0).build();
    }

    private void updateNotification(String text, int progress) {
        getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(text, progress));
    }

    static void deleteTemporary(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteTemporary(child);
        }
        file.delete();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        cancelled = true;
        main.removeCallbacks(heartbeat);
        worker.shutdown();
        super.onDestroy();
    }
}
