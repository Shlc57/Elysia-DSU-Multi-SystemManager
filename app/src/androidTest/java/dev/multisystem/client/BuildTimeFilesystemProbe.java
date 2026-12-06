package dev.multisystem.client;

/** Test entry point: caller supplies only isolated fixture image files in a private mount namespace. */
public final class BuildTimeFilesystemProbe {
    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 2) throw new IllegalArgumentException("Expected fixture path and build timestamp");
        String path = arguments[0];
        if (!path.startsWith("/data/local/tmp/elysia-build-regression-") || !path.endsWith(".img")) {
            throw new IllegalArgumentException("Only regression fixture files are accepted");
        }
        long expected = Long.parseLong(arguments[1]);
        long actual = SlotBuildInfoProbe.readFilesystem(path);
        if (actual != expected) throw new AssertionError("Build time differs: " + actual + " != " + expected);
        System.out.println("BUILD_TIME_FILESYSTEM_PASS=" + path + " millis=" + actual
                + " label=" + SlotBuildTime.label(actual));
    }
}
