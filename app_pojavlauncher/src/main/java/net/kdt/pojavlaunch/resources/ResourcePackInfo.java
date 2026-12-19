package net.kdt.pojavlaunch.resources;

import java.io.File;

/**
 * Metadata and enabled state for a Minecraft resource pack.
 */
public class ResourcePackInfo {
    public File file;
    public String name;
    public String description;
    public int packFormat;
    public long sizeBytes;
    public boolean enabled;
}
