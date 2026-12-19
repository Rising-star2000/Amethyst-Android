package net.kdt.pojavlaunch.mods;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Metadata and compatibility status for a single installed Java mod JAR.
 */
public class ModInfo {
    public enum ModLoaderType {
        FABRIC("Fabric"),
        FORGE("Forge"),
        NEOFORGE("NeoForge"),
        QUILT("Quilt"),
        UNKNOWN("Unknown");

        public final String displayName;

        ModLoaderType(String displayName) {
            this.displayName = displayName;
        }
    }

    public File file;
    public String fileName;
    public boolean enabled;
    public String modId;
    public String name;
    public String version;
    public String description;
    public ModLoaderType loader = ModLoaderType.UNKNOWN;
    public String mcVersionRange;
    public Map<String, String> requiredDeps = new LinkedHashMap<String, String>();
    public List<String> missingDeps = new ArrayList<String>();
    public boolean mcIncompatible;
    public String compatibilityMessage;

    public boolean hasWarnings() {
        return mcIncompatible || !missingDeps.isEmpty();
    }
}
