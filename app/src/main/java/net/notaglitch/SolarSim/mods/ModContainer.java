package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.ModManifest;
import net.notaglitch.solarsim.api.SolarSimMod;
import net.notaglitch.solarsim.sandbox.ModArchiveInspector;

import java.io.File;

/** Metadata and runtime state for a discovered or loaded SolarSim mod archive. */
public final class ModContainer {
    public enum Source {
        GLOBAL_INSTALLED,
        DEV_DIR,
        SERVER_PUSHED_TEMP
    }

    public enum Status {
        DISCOVERED,
        VERIFIED,
        LOADED,
        ACTIVE,
        REJECTED_SANDBOX,
        REJECTED_SIGNATURE,
        INCOMPATIBLE_PLATFORM,
        CRASHED,
        MISSING_DEPENDENCY,
        DISABLED
    }

    public final File archiveFile;
    public final Source source;
    public final ModArchiveInspector.InspectionResult inspection;
    public final ModManifest manifest;
    public volatile Status status;
    public volatile String statusMessage;
    public volatile SolarSimMod instance;
    public volatile ClassLoader classLoader;
    public volatile AutoCloseable closer;

    public ModContainer(File archiveFile, Source source, ModArchiveInspector.InspectionResult inspection) {
        this.archiveFile = archiveFile;
        this.source = source;
        this.inspection = inspection;
        this.manifest = inspection.manifest();
        if (inspection.signatureStatus() == ModArchiveInspector.SignatureStatus.INVALID_SIGNATURE) {
            this.status = Status.REJECTED_SIGNATURE;
            this.statusMessage = "Ed25519 signature invalid";
        } else if (!inspection.passed()) {
            this.status = Status.REJECTED_SANDBOX;
            this.statusMessage = inspection.violations().isEmpty()
                    ? "Failed archive validation"
                    : inspection.violations().get(0).toString();
        } else {
            this.status = Status.VERIFIED;
            this.statusMessage = "Sandbox verified";
        }
    }

    public String id() {
        return manifest != null ? manifest.id() : archiveFile.getName();
    }

    public boolean isSigned() {
        return inspection.signatureStatus() == ModArchiveInspector.SignatureStatus.VALID_SIGNED;
    }

    public void closeQuietly() {
        if (closer != null) {
            try { closer.close(); } catch (Exception ignored) {}
            closer = null;
        }
        classLoader = null;
        instance = null;
    }
}
