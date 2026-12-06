package dev.multisystem.client;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Runs in the target app domain. Optional Binder probe transfers zero bytes with no active installation. */
public final class ImageImportInstrumentation extends Instrumentation {
    private Bundle arguments;

    @Override public void onCreate(Bundle arguments) {
        this.arguments = arguments == null ? new Bundle() : arguments;
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        File root = new File(getTargetContext().getCacheDir(), "image-regression-" + System.nanoTime());
        try {
            if (!root.mkdirs()) throw new AssertionError("Cannot create test directory");
            Context context = getTargetContext();
            result.putString("uid", String.valueOf(android.os.Process.myUid()));
            result.putString("domain", new String(java.nio.file.Files.readAllBytes(new File("/proc/self/attr/current").toPath())).trim());
            if ("true".equals(arguments.getString("binderProbe"))) {
                verifyRootRelay(result);
            }
            byte[] expected = new byte[1024 * 1024];
            for (int i = 0; i < expected.length; i++) expected[i] = (byte) (i % 251);
            File archive = new File(root, "rom.zip");
            try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
                zip.putNextEntry(new ZipEntry("system.img"));
                zip.write(expected);
                zip.closeEntry();
            }
            File staging = new File(root, "zip-staging");
            try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(archive, ParcelFileDescriptor.MODE_READ_ONLY)) {
                SeekableImage source = new SeekableImage(new ParcelFileDescriptor.AutoCloseInputStream(fd));
                if (!archive.delete()) throw new AssertionError("Cannot remove fixture path");
                long start = System.nanoTime();
                try (RomImageImporter.PreparedRom rom = RomImageImporter.fromSeekable(source, "rom.zip", staging, null)) {
                    result.putString("zip_plan_ms", String.valueOf((System.nanoTime() - start) / 1_000_000d));
                    if (staging.listFiles().length != 0) throw new AssertionError("Unexpected full ZIP/partition copy");
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    rom.partitions.get(0).image.writeTo(output);
                    if (!Arrays.equals(expected, output.toByteArray())) throw new AssertionError("Partition bytes differ");
                } finally { source.close(); }
            }
            File raw = new File(root, "system.img");
            java.nio.file.Files.write(raw.toPath(), expected);
            try (RomImageImporter.PreparedRom rom = new RomImageImporter(context).fromFile(Uri.fromFile(raw), "system.img", new File(root, "raw-staging"))) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                rom.partitions.get(0).image.writeTo(output);
                if (!Arrays.equals(expected, output.toByteArray())) throw new AssertionError("Raw bytes differ");
            }
            String requestedUri = arguments.getString("uri");
            if (requestedUri != null) {
                inspectDocument(context, Uri.parse(requestedUri), root, result);
            } else {
                int checked = 0;
                for (UriPermission permission : context.getContentResolver().getPersistedUriPermissions()) {
                    if (!permission.isReadPermission()) continue;
                    String name = displayName(context, permission.getUri());
                    if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) continue;
                    inspectDocument(context, permission.getUri(), root, result);
                    checked++;
                }
                result.putString("persisted_zip_documents_checked", String.valueOf(checked));
            }
            result.putString("stream", "IMAGE_IMPORT_REGRESSION=PASS\n" + result);
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", "IMAGE_IMPORT_REGRESSION=FAIL\n" + android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            InstallationService.deleteTemporary(root);
        }
    }

    private void verifyRootRelay(Bundle result) throws Exception {
        String classpath = getTargetContext().getApplicationInfo().sourceDir + ":" + getContext().getApplicationInfo().sourceDir;
        String probe = "CLASSPATH=" + CommandRunner.quote(classpath)
                + " app_process /system/bin dev.multisystem.client.GsiStreamPermissionProbe";
        CommandRunner runner = new CommandRunner();
        // gsid is lazy: gsi_tool starts the service without creating an install session.
        CommandRunner.Result statusResult = runner.root("gsi_tool", "status");
        if (statusResult.exitCode != 0) throw new AssertionError("Cannot start gsid: " + statusResult.output);
        CommandRunner.Result check = runner.rootWithWriter(CommandRunner.relayRootInput(probe),
                output -> output.write(new byte[4096]), 4096, null, null);
        if (check.exitCode != 0 || !check.output.contains("GSID_PIPE_BINDER_ACCEPTED=true")) {
            throw new AssertionError("Root relay rejected by gsid: " + check.output);
        }
        result.putString("gsid_binder_transport", check.output);
        Bundle status = new Bundle();
        status.putString("stream", check.output + "\n");
        sendStatus(0, status);
    }

    private void inspectDocument(Context context, Uri uri, File root, Bundle result) throws Exception {
        String name = displayName(context, uri);
        long start = System.nanoTime();
        try (RomImageImporter.PreparedRom rom = new RomImageImporter(context).fromFile(uri, name, new File(root, "document-staging-" + start))) {
            MultiSystemBackend.validatePartitionImages(rom.partitions);
            result.putString("document", name);
            result.putString("document_plan_ms", String.valueOf((System.nanoTime() - start) / 1_000_000d));
            result.putString("document_partitions", rom.summary());
            Bundle status = new Bundle();
            status.putString("stream", "DOCUMENT_PLAN_PASS name=" + name + " ms=" + result.getString("document_plan_ms")
                    + " partitions=" + rom.partitions.size() + " bytes=" + rom.totalBytes + "\n");
            sendStatus(0, status);
        }
    }

    private static String displayName(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
        }
        return "";
    }
}
