package net.kdt.pojavlaunch.crash;

import net.kdt.pojavlaunch.Tools;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Inspects latestlog.txt and crash-reports/ to diagnose common Minecraft Java,
 * MediaTek/Mali OpenGL, runtime mismatch, OOM, and mod dependency crashes.
 */
public final class CrashLogManager {
    private static final long MAX_TAIL_BYTES = 64 * 1024;

    public static class CrashDiagnosis {
        public final String title;
        public final String probableCause;
        public final List<String> suggestedFixes;
        public final String matchedSnippet;

        public CrashDiagnosis(String title, String probableCause, List<String> suggestedFixes, String matchedSnippet) {
            this.title = title;
            this.probableCause = probableCause;
            this.suggestedFixes = suggestedFixes;
            this.matchedSnippet = matchedSnippet;
        }

        public String formatForDialog() {
            StringBuilder sb = new StringBuilder();
            sb.append(title).append("\n\n");
            sb.append("Probable Cause:\n").append(probableCause).append("\n\n");
            sb.append("Recommended Steps:\n");
            for (String fix : suggestedFixes) {
                sb.append("• ").append(fix).append("\n");
            }
            if (matchedSnippet != null && !matchedSnippet.isEmpty()) {
                sb.append("\nSnippet:\n").append(matchedSnippet);
            }
            return sb.toString().trim();
        }
    }

    private CrashLogManager() {
    }

    public static File getLatestLogFile() {
        if (Tools.DIR_GAME_HOME == null) return null;
        File f = new File(Tools.DIR_GAME_HOME, "latestlog.txt");
        return f.exists() ? f : null;
    }

    public static File getNewestCrashReport(File gameDir) {
        if (gameDir == null) return null;
        File crashDir = new File(gameDir, "crash-reports");
        File[] files = crashDir.listFiles();
        if (files == null || files.length == 0) return null;
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(".txt")) {
                return f;
            }
        }
        return null;
    }

    public static String readTail(File file, long maxBytes) {
        if (file == null || !file.exists() || !file.isFile()) return "";
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(file, "r");
            long length = raf.length();
            long start = Math.max(0L, length - maxBytes);
            raf.seek(start);
            byte[] buf = new byte[(int) (length - start)];
            raf.readFully(buf);
            return new String(buf, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        } finally {
            if (raf != null) {
                try {
                    raf.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    public static CrashDiagnosis analyzeLatestCrash(File gameDir) {
        File crashReport = getNewestCrashReport(gameDir);
        String combined = "";
        if (crashReport != null) {
            combined = readTail(crashReport, MAX_TAIL_BYTES);
        }
        File latestLog = getLatestLogFile();
        if (latestLog != null) {
            combined = combined + "\n" + readTail(latestLog, MAX_TAIL_BYTES);
        }
        if (combined.trim().isEmpty()) {
            return new CrashDiagnosis(
                    "No Crash Log Found",
                    "No crash-reports or latestlog.txt data is available yet.",
                    Arrays.asList("Launch Minecraft once to generate logs."),
                    ""
            );
        }
        return analyzeCrashText(combined);
    }

    public static CrashDiagnosis analyzeCrashText(String logText) {
        if (logText == null || logText.trim().isEmpty()) {
            return new CrashDiagnosis(
                    "Empty Log",
                    "The log file did not contain any diagnostic output.",
                    Arrays.asList("Share the full log if the issue persists."),
                    ""
            );
        }
        String lower = logText.toLowerCase(Locale.US);

        if (lower.contains("outofmemoryerror") || lower.contains("java heap space")) {
            return new CrashDiagnosis(
                    "Out of Memory (Java Heap Exhausted)",
                    "Minecraft ran out of allocated JVM heap memory.",
                    Arrays.asList(
                            "Switch to the Performance or Balanced preset in Graphics.",
                            "Lower render distance or disable heavy shader packs/mods.",
                            "Increase RAM allocation safely (do not exceed 50% of total device RAM)."
                    ),
                    extractMatchingLine(logText, "OutOfMemoryError", "heap space")
            );
        }

        if (lower.contains("unsupportedclassversionerror") || lower.contains("compiled by a more recent version of the java runtime")) {
            return new CrashDiagnosis(
                    "Java Runtime Version Mismatch",
                    "The selected Minecraft version or mod requires a newer Java runtime (Java 17, 21, or 25).",
                    Arrays.asList(
                            "Open Versions to verify the required Java version for this release.",
                            "Open Settings → Java Runtime and install or select the required JRE."
                    ),
                    extractMatchingLine(logText, "UnsupportedClassVersionError", "more recent version of the Java Runtime")
            );
        }

        if (lower.contains("modresolutionexception")
                || lower.contains("missing or unsupported mandatory dependencies")
                || lower.contains("incompatible mods found")) {
            return new CrashDiagnosis(
                    "Mod Dependency or Version Conflict",
                    "A mod is missing a required dependency or targets a different Minecraft/loader version.",
                    Arrays.asList(
                            "Open the Mods section to review red/amber warnings.",
                            "Install missing dependencies (such as Fabric API) or disable incompatible mods."
                    ),
                    extractMatchingLine(logText, "ModResolutionException", "mandatory dependencies", "Incompatible mods")
            );
        }

        if (lower.contains("shader compile")
                || lower.contains("program link")
                || lower.contains("unsupported glsl")
                || lower.contains("gl_invalid")
                || lower.contains("libmali")
                || lower.contains("opengl error")
                || lower.contains("eglcreatecontext")) {
            return new CrashDiagnosis(
                    "GPU / Shader / OpenGL Error",
                    "The rendering backend or active shader pack used OpenGL/GLSL features that failed on the mobile GPU driver.",
                    Arrays.asList(
                            "Disable the active shader pack in the Shaders section.",
                            "Switch rendering backend to MobileGlues (recommended for MediaTek Mali) in Graphics.",
                            "Disable experimental compute shader / DSA extensions in Extra Renderer Settings."
                    ),
                    extractMatchingLine(logText, "shader compile", "GL_INVALID", "Unsupported GLSL", "libmali", "OpenGL Error", "eglCreateContext")
            );
        }

        if (lower.contains("sigsegv") || lower.contains("sigabrt") || lower.contains("hs_err_pid") || lower.contains("fatal signal")) {
            return new CrashDiagnosis(
                    "Native Library / Driver Crash",
                    "A native graphics driver or JVM component aborted unexpectedly.",
                    Arrays.asList(
                            "Avoid experimental Zink/ANGLE toggles on Mali unless verified stable.",
                            "Switch to MobileGlues with default GLSL cache (128 MB) in Graphics.",
                            "Disable recently added mods or shaders and retest."
                    ),
                    extractMatchingLine(logText, "SIGSEGV", "SIGABRT", "hs_err_pid", "fatal signal")
            );
        }

        return new CrashDiagnosis(
                "Unclassified Game Exit",
                "Minecraft exited abnormally, and no common signature matched automatically.",
                Arrays.asList(
                        "Tap Share Logs to inspect the full latestlog.txt.",
                        "Verify Java runtime, mod loader compatibility, and rendering backend in Graphics."
                ),
                lastNonEmptyLine(logText)
        );
    }

    private static String extractMatchingLine(String text, String... needles) {
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String l = line.toLowerCase(Locale.US);
            for (String n : needles) {
                if (l.contains(n.toLowerCase(Locale.US))) {
                    String trimmed = line.trim();
                    return trimmed.length() > 220 ? trimmed.substring(0, 220) + "..." : trimmed;
                }
            }
        }
        return "";
    }

    private static String lastNonEmptyLine(String text) {
        String[] lines = text.split("\\r?\\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String trimmed = lines[i].trim();
            if (!trimmed.isEmpty()) {
                return trimmed.length() > 220 ? trimmed.substring(0, 220) + "..." : trimmed;
            }
        }
        return "";
    }
}
