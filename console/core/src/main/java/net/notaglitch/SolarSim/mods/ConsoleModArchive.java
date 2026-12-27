package net.notaglitch.SolarSim.mods;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.notaglitch.solarsim.api.ModDependency;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * TeaVM-C-compatible declarative mod archive parser & verifier.
 * Loads {@code mod.json}, SHA-256 {@code META-INF/SOLARSIM.MF}, optional Ed25519
 * {@code META-INF/SOLARSIM.SIG}, {@code data/{resources,techs,craft,species,events,lore,rules}/*.json},
 * {@code scripts/*.solar} and {@code assets/*}. Never loads or executes JVM/DEX bytecode.
 */
public final class ConsoleModArchive {
    private static final String MANIFEST = "META-INF/SOLARSIM.MF", SIGNATURE = "META-INF/SOLARSIM.SIG",
            PUBLIC_KEY = "SOLARSIM-ED25519-PUB-V1:";

    public static final int STATUS_VERIFIED = 0;
    public static final int STATUS_INCOMPATIBLE_PLATFORM = 1;
    public static final int STATUS_REJECTED_SIGNATURE = 2;
    public static final int STATUS_JAVA_ONLY_UNSUPPORTED = 3;
    public static final int STATUS_CORRUPT = 4;

    public final String id;
    public final String name;
    public final String version;
    public final String description;
    public String startsAt;
    public final List<String> platforms;
    public final String sha256;
    public final boolean signed;
    public final String signerFingerprint;
    public final String signerLabel;
    public final int status;
    public final String statusMessage;
    public final long archiveSize;

    public final List<JSONObject> resources = new ArrayList<>();
    public final List<JSONObject> techs = new ArrayList<>();
    public final List<JSONObject> craft = new ArrayList<>();
    public final List<JSONObject> species = new ArrayList<>();
    public final List<JSONObject> events = new ArrayList<>();
    public final List<JSONObject> lore = new ArrayList<>();
    public final List<JSONObject> rules = new ArrayList<>();
    public final Map<String, byte[]> assets = new LinkedHashMap<>();
    public final List<ModDependency> dependencies = new ArrayList<>();
    /** what it can't do without, by {@link net.notaglitch.solarsim.api.ModCapability}'s ids */
    public final List<String> capabilities = new ArrayList<>();

    /** the platforms it can be sent to: those it names that have all it needs */
    List<String> offeredPlatforms() {
        List<String> out = new ArrayList<>();
        for (String p : platforms) {
            try {
                if (net.notaglitch.solarsim.api.ModCapability.missing(capabilities, net.notaglitch.solarsim.api.ModPlatform.parse(p)).isEmpty()) out.add(p);
            } catch (IllegalArgumentException unknown) { }
        }
        return out;
    }

    private ConsoleModArchive(String id, String name, String version, String description,
                              List<String> platforms, String sha256, boolean signed,
                              String signerFingerprint, String signerLabel, int status,
                              String statusMessage, long archiveSize) {
        this.id = id;
        this.name = name;
        this.version = version;
        this.description = description;
        this.platforms = platforms;
        this.sha256 = sha256;
        this.signed = signed;
        this.signerFingerprint = signerFingerprint;
        this.signerLabel = signerLabel;
        this.status = status;
        this.statusMessage = statusMessage;
        this.archiveSize = archiveSize;
    }

    /** whether it can be switched on here */
    public boolean usable() {
        return status == STATUS_VERIFIED;
    }

    /** a file that isn't a mod that can be read */
    static ConsoleModArchive refused(String fileName, String why, long size) {
        return new ConsoleModArchive(fileName, fileName, "", "", new ArrayList<>(), "", false, "", "", STATUS_CORRUPT, why, size);
    }

    static List<ModDependency> dependencies(JSONArray in) {
        List<ModDependency> out = new ArrayList<>();
        for (int i = 0; in != null && i < in.length(); i++) {
            JSONObject o = in.optJSONObject(i);
            if (o != null) out.add(new ModDependency(o.optString("id", ""), o.optString("version", "*"), o.optBoolean("optional", false)));
        }
        return out;
    }

    public static ConsoleModArchive inspect(byte[] bytes, String fileName, String currentPlatformSlug, String platformLabel,
                                            int maxTotalBytes, int maxEntryBytes) {
        String archiveSha = ConsoleCrypto.sha256Hex(bytes);
        Map<String, byte[]> entries;
        try {
            entries = ConsoleZipReader.readAll(bytes, maxTotalBytes, maxEntryBytes);
        } catch (Throwable t) {
            return refused(fileName, t.getMessage() == null ? "Damaged file" : t.getMessage(), bytes.length);
        }

        byte[] modJsonBytes = entries.get("mod.json");
        if (modJsonBytes == null) {
            return refused(fileName, "Not a SolarSim mod (no mod.json)", bytes.length);
        }

        String id, name, version, desc, startsAt;
        List<String> platforms = new ArrayList<>();
        List<ModDependency> needs = new ArrayList<>();
        List<String> capabilities = new ArrayList<>();
        String minGame, api;
        try {
            JSONObject obj = new JSONObject(ConsoleCrypto.utf8(modJsonBytes));
            id = obj.getString("id").trim();
            if (!validId(id)) return refused(fileName, "Its mod.json has no valid id", bytes.length);
            name = obj.optString("name", id);
            version = obj.optString("version", "0.1.0");
            desc = obj.optString("description", "");
            String sa = obj.optString("startsAt", "").trim();
            startsAt = sa.isEmpty() ? null : sa;
            needs.addAll(dependencies(obj.optJSONArray("dependencies")));
            api = obj.optString("apiVersion", "0.1.0");
            minGame = obj.has("minGameVersion") ? obj.optString("minGameVersion", "") : null;
            JSONArray ca = obj.optJSONArray("capabilities");
            for (int i = 0; ca != null && i < ca.length(); i++) capabilities.add(ca.getString(i).trim());
            JSONArray pa = obj.optJSONArray("platforms");
            if (pa != null) {
                for (int i = 0; i < pa.length(); i++) {
                    platforms.add(pa.getString(i).trim().toLowerCase());
                }
            } else {
                String side = obj.optString("side", "universal").toLowerCase();
                if ("server".equals(side)) platforms.add("server");
                else if ("client".equals(side)) { platforms.add("android"); platforms.add("desktop"); }
                else { platforms.add("android"); platforms.add("desktop"); platforms.add("server"); }
            }
        } catch (Throwable t) {
            return refused(fileName, "Its mod.json can't be read", bytes.length);
        }

        // Verify SHA-256 digest manifest if present
        byte[] mfBytes = entries.get(MANIFEST);
        if (mfBytes != null && !verifyDigestManifest(mfBytes, entries)) {
            return new ConsoleModArchive(id, name, version, desc, platforms, archiveSha, false, "", "",
                    STATUS_REJECTED_SIGNATURE, "Changed since it was made: refused", bytes.length);
        }

        // Verify optional Ed25519 signature
        boolean signed = false;
        String fp = "", label = "";
        byte[] sigBytes = entries.get(SIGNATURE);
        if (sigBytes != null) {
            if (mfBytes == null) {
                return new ConsoleModArchive(id, name, version, desc, platforms, archiveSha, false, "", "",
                        STATUS_REJECTED_SIGNATURE, "Its signature is wrong: refused", bytes.length);
            }
            String[] sigInfo = verifySignatureFile(mfBytes, sigBytes);
            if (sigInfo == null) {
                return new ConsoleModArchive(id, name, version, desc, platforms, archiveSha, false, "", "",
                        STATUS_REJECTED_SIGNATURE, "Its signature is wrong: refused", bytes.length);
            }
            signed = true;
            fp = sigInfo[0];
            label = sigInfo[1];
        }

        if (!platforms.contains(currentPlatformSlug.toLowerCase())) {
            return new ConsoleModArchive(id, name, version, desc, platforms, archiveSha, signed, fp, label,
                    STATUS_INCOMPATIBLE_PLATFORM,
                    "Not made for " + platformLabel + " (only " + join(platforms) + ")", bytes.length);
        }

        String refused = net.notaglitch.solarsim.api.contract.ApiCompatibility.refusal(api, capabilities, minGame,
                net.notaglitch.solarsim.api.ModPlatform.parse(currentPlatformSlug), net.notaglitch.SolarSim.BuildConfig.VERSION_NAME);
        if (refused != null) return new ConsoleModArchive(id, name, version, desc, platforms, archiveSha, signed, fp, label, STATUS_INCOMPATIBLE_PLATFORM, refused, bytes.length);

        boolean hasBytecode = false;
        for (String path : entries.keySet()) if (path.endsWith(".class") || path.endsWith(".dex")) hasBytecode = true;
        ConsoleModArchive arch = new ConsoleModArchive(id, name, version, desc, platforms, archiveSha,
                signed, fp, label, STATUS_VERIFIED, (signed ? "Signed " + fp : "Not signed") + (hasBytecode ? ". Its Java code doesn't run here" : ""), bytes.length);
        arch.dependencies.addAll(needs);
        arch.capabilities.addAll(capabilities);
        arch.startsAt = startsAt;
        int scripts = 0;
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String path = e.getKey();
            if (path.endsWith(".class") || path.endsWith(".dex")) continue;
            if (net.notaglitch.solarsim.api.script.Script.isScript(path)) scripts++;
            if (path.startsWith("assets/")) {
                arch.assets.put(path.substring("assets/".length()), e.getValue());
                continue;
            }
            if (path.startsWith("data/") && path.endsWith(".json")) {
                try {
                    JSONObject o = new JSONObject(ConsoleCrypto.utf8(e.getValue()));
                    if (path.startsWith("data/resources/")) arch.resources.add(o);
                    else if (path.startsWith("data/techs/")) arch.techs.add(o);
                    else if (path.startsWith("data/craft/")) arch.craft.add(o);
                    else if (path.startsWith("data/species/")) arch.species.add(o);
                    else if (path.startsWith("data/events/")) arch.events.add(o);
                    else if (path.startsWith("data/lore/")) arch.lore.add(o);
                    else if (path.startsWith("data/rules/")) arch.rules.add(o);
                } catch (Throwable ignored) {}
            }
        }
        int declarativeCount = arch.resources.size() + arch.techs.size() + arch.craft.size()
                + arch.species.size() + arch.events.size() + arch.lore.size()
                + arch.rules.size() + arch.assets.size() + scripts;
        if (hasBytecode && declarativeCount == 0) {
            return new ConsoleModArchive(id, name, version, desc, platforms, archiveSha, signed, fp, label,
                    STATUS_JAVA_ONLY_UNSUPPORTED,
                    "Made of Java code only, which can't run on " + platformLabel, bytes.length);
        }
        return arch;
    }

    /** as ModId's namespace: small letters, digits, _ . - , starting with a letter */
    private static boolean validId(String id) {
        if (id.length() < 2 || id.length() > 48 || id.charAt(0) < 'a' || id.charAt(0) > 'z') return false;
        for (int i = 1; i < id.length(); i++) {
            char c = id.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == '-')) return false;
        }
        return !id.equals("solarsim");
    }

    /** every file must be listed with its SHA-256, and every listed file must be there (ModArchiveInspector's format) */
    private static boolean verifyDigestManifest(byte[] mfBytes, Map<String, byte[]> entries) {
        java.util.HashSet<String> listed = new java.util.HashSet<>();
        for (String raw : ConsoleCrypto.utf8(mfBytes).split("\n")) {
            String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            if (line.trim().isEmpty() || line.equals("SOLARSIM-MANIFEST-V1")) continue;
            int sep = line.indexOf("  ");
            if (sep <= 0) return false;
            String path = line.substring(sep + 2);
            byte[] content = entries.get(path);
            if (content == null || !line.substring(0, sep).equalsIgnoreCase(ConsoleCrypto.sha256Hex(content))) return false;
            listed.add(path);
        }
        for (String name : entries.keySet()) if (!name.equals(MANIFEST) && !name.equals(SIGNATURE) && !listed.contains(name)) return false;
        return true;
    }

    /** the signer's fingerprint and name, or null when the signature isn't theirs */
    private static String[] verifySignatureFile(byte[] mfBytes, byte[] sigBytes) {
        try {
            JSONObject o = new JSONObject(ConsoleCrypto.utf8(sigBytes));
            String key = o.optString("publicKey", "").trim();
            if (key.startsWith(PUBLIC_KEY)) key = key.substring(PUBLIC_KEY.length()).trim();
            byte[] pub = ConsoleCrypto.decodeBase64(key);
            if (!ConsoleCrypto.ed25519Verify(pub, mfBytes, ConsoleCrypto.decodeBase64(o.optString("signature", "")))) return null;
            return new String[]{ConsoleCrypto.fingerprint(pub), o.optString("signerLabel", "")};
        } catch (org.json.JSONException | RuntimeException broken) {
            return null;
        }
    }

    private static String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(list.get(i));
        }
        return sb.toString();
    }
}
