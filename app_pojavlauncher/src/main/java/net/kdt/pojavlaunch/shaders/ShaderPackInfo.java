package net.kdt.pojavlaunch.shaders;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Metadata and Mali/mobile GPU compatibility analysis for an installed shader pack.
 */
public class ShaderPackInfo {
    public enum CompatibilityStatus {
        COMPATIBLE("Compatible"),
        CAUTION_MALI("Caution on Mali"),
        UNSUPPORTED_MALI("Heavy / Unsupported");

        public final String label;

        CompatibilityStatus(String label) {
            this.label = label;
        }
    }

    public File file;
    public String name;
    public boolean enabled;
    public long sizeBytes;
    public CompatibilityStatus compatibility = CompatibilityStatus.COMPATIBLE;
    public List<String> warnings = new ArrayList<String>();
    public boolean hasComputeShaders;
    public boolean hasGeometryShaders;
    public boolean hasTessellation;
    public boolean hasSsboOrImages;
    public boolean hasRayTracing;
    public int maxGlslVersion;
}
