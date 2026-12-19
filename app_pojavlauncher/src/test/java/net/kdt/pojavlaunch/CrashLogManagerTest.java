package net.kdt.pojavlaunch;

import net.kdt.pojavlaunch.crash.CrashLogManager;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class CrashLogManagerTest {
    @Test
    public void testDetectsOutOfMemory() {
        CrashLogManager.CrashDiagnosis d = CrashLogManager.analyzeCrashText(
                "Exception in thread main: java.lang.OutOfMemoryError: Java heap space");
        assertTrue(d.title.contains("Out of Memory"));
    }

    @Test
    public void testDetectsJavaVersionMismatch() {
        CrashLogManager.CrashDiagnosis d = CrashLogManager.analyzeCrashText(
                "java.lang.UnsupportedClassVersionError: net/minecraft/client/main/Main has been compiled by a more recent version of the Java Runtime");
        assertTrue(d.title.contains("Java Runtime"));
    }

    @Test
    public void testDetectsModConflict() {
        CrashLogManager.CrashDiagnosis d = CrashLogManager.analyzeCrashText(
                "net.fabricmc.loader.impl.FormattedException: ModResolutionException: Incompatible mods found!");
        assertTrue(d.title.contains("Mod Dependency"));
    }

    @Test
    public void testDetectsOpenGlShaderError() {
        CrashLogManager.CrashDiagnosis d = CrashLogManager.analyzeCrashText(
                "ERROR: shader compile failed on libmali GL_INVALID_OPERATION");
        assertTrue(d.title.contains("GPU / Shader"));
    }

    @Test
    public void testDetectsNativeSignal() {
        CrashLogManager.CrashDiagnosis d = CrashLogManager.analyzeCrashText(
                "Fatal signal 11 (SIGSEGV), code 1 (SEGV_MAPERR)");
        assertTrue(d.title.contains("Native Library"));
    }
}
