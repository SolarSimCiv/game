package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.ContentRegistries;
import net.notaglitch.solarsim.api.registry.CraftDef;
import net.notaglitch.solarsim.api.registry.LoreDef;
import net.notaglitch.solarsim.api.registry.RandomEventDef;
import net.notaglitch.solarsim.api.registry.Registry;
import net.notaglitch.solarsim.api.registry.RegistryJsonLoader;
import net.notaglitch.solarsim.api.registry.ResourceTypeDef;
import net.notaglitch.solarsim.api.registry.RuleDef;
import net.notaglitch.solarsim.api.registry.SpeciesDef;
import net.notaglitch.solarsim.api.registry.TechDef;
import net.notaglitch.solarsim.api.registry.VanillaIds;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Central runtime registry holding vanilla SolarSim entries plus all active mod-registered content. */
public final class GameContentRegistry implements ContentRegistries {
    private static final class SimpleRegistry<T> implements Registry<T> {
        private final Map<ModId, T> map = Collections.synchronizedMap(new LinkedHashMap<>());

        @Override public void register(ModId id, T entry) {
            if (id != null && entry != null) map.put(id, entry);
        }
        @Override public Optional<T> get(ModId id) { return Optional.ofNullable(map.get(id)); }
        @Override public boolean contains(ModId id) { return map.containsKey(id); }
        @Override public Set<ModId> ids() { synchronized (map) { return Set.copyOf(map.keySet()); } }
        @Override public Collection<T> all() { synchronized (map) { return java.util.List.copyOf(map.values()); } }
        void clearMod(String namespace) {
            synchronized (map) {
                map.entrySet().removeIf(e -> namespace.equals(e.getKey().namespace()));
            }
        }
    }

    private final SimpleRegistry<ResourceTypeDef> resources = new SimpleRegistry<>();
    private final SimpleRegistry<TechDef> techs = new SimpleRegistry<>();
    private final SimpleRegistry<CraftDef> craft = new SimpleRegistry<>();
    private final SimpleRegistry<SpeciesDef> species = new SimpleRegistry<>();
    private final SimpleRegistry<RandomEventDef> events = new SimpleRegistry<>();
    private final SimpleRegistry<LoreDef> lore = new SimpleRegistry<>();
    private final SimpleRegistry<RuleDef> rules = new SimpleRegistry<>();

    public GameContentRegistry() {
        registerVanillaDefaults();
    }

    private void registerVanillaDefaults() {
        resources.register(VanillaIds.RES_CREDITS, new ResourceTypeDef(VanillaIds.RES_CREDITS, "Credits", "CR", 0xFFFFD166, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_FOOD, new ResourceTypeDef(VanillaIds.RES_FOOD, "Food", "FOOD", 0xFF8BE38B, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_STRUCTURALS, new ResourceTypeDef(VanillaIds.RES_STRUCTURALS, "Structurals", "STRUCT", 0xFFB8C4D6, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_VOLATILES, new ResourceTypeDef(VanillaIds.RES_VOLATILES, "Volatiles", "VOLAT", 0xFFFF9B5A, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_EXOTICS, new ResourceTypeDef(VanillaIds.RES_EXOTICS, "Exotics", "EXO", 0xFFD58BFF, null, 0, 1, true, 0));
        resources.register(VanillaIds.RES_SCIENCE, new ResourceTypeDef(VanillaIds.RES_SCIENCE, "Science", "SCI", 0xFF66C8FF, null, 0, 1, true, 0));

        species.register(VanillaIds.SP_AQUATIC, new SpeciesDef(VanillaIds.SP_AQUATIC, "Aquatic", "Live in the seas.", 1.0, 0.1, 0.1, Map.of(), Map.of(), Map.of(), 0xFF42D6FF));
        species.register(VanillaIds.SP_TERRESTRIAL, new SpeciesDef(VanillaIds.SP_TERRESTRIAL, "Terrestrial", "Live on land.", 0.05, 1.0, 0.25, Map.of(), Map.of(), Map.of(), 0xFF8BE38B));
        species.register(VanillaIds.SP_ROBOTIC, new SpeciesDef(VanillaIds.SP_ROBOTIC, "Robotic", "Machines that live on bare rock.", 0.0, 0.4, 1.0, Map.of(), Map.of(), Map.of(), 0xFFC6FF4D));
    }

    /** Loads all declarative {@code data/{resources,techs,craft,species,events,lore}/*.json} files from an archive. */
    public void loadDataFromArchive(String modId, byte[] archiveBytes) {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archiveBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                if (!name.startsWith("data/") || !name.endsWith(".json")) continue;
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = zis.read(buf)) >= 0) baos.write(buf, 0, n);
                String json = baos.toString(StandardCharsets.UTF_8);
                if (name.startsWith("data/resources/")) {
                    ResourceTypeDef r = RegistryJsonLoader.parseResource(json, modId);
                    resources.register(r.id(), r);
                } else if (name.startsWith("data/techs/")) {
                    TechDef t = RegistryJsonLoader.parseTech(json, modId);
                    techs.register(t.id(), t);
                } else if (name.startsWith("data/craft/")) {
                    CraftDef c = RegistryJsonLoader.parseCraft(json, modId);
                    craft.register(c.id(), c);
                } else if (name.startsWith("data/species/")) {
                    SpeciesDef s = RegistryJsonLoader.parseSpecies(json, modId);
                    species.register(s.id(), s);
                } else if (name.startsWith("data/events/")) {
                    RandomEventDef ev = RegistryJsonLoader.parseRandomEvent(json, modId);
                    events.register(ev.id(), ev);
                } else if (name.startsWith("data/lore/")) {
                    LoreDef l = RegistryJsonLoader.parseLore(json, modId);
                    lore.register(l.id(), l);
                } else if (name.startsWith("data/rules/")) {
                    RuleDef rule = RegistryJsonLoader.parseRule(json, modId);
                    rules.register(rule.id(), rule);
                }
            }
        } catch (Exception ignored) {}
    }

    public void removeMod(String modId) {
        resources.clearMod(modId);
        techs.clearMod(modId);
        craft.clearMod(modId);
        species.clearMod(modId);
        events.clearMod(modId);
        lore.clearMod(modId);
        rules.clearMod(modId);
    }

    public void resetToVanilla() {
        resources.map.clear();
        techs.map.clear();
        craft.map.clear();
        species.map.clear();
        events.map.clear();
        lore.map.clear();
        rules.map.clear();
        registerVanillaDefaults();
    }

    public java.util.List<ResourceTypeDef> customResources() {
        java.util.List<ResourceTypeDef> out = new java.util.ArrayList<>();
        for (ResourceTypeDef r : resources.all()) {
            if (!VanillaIds.NAMESPACE.equals(r.id().namespace())) out.add(r);
        }
        return out;
    }

    @Override public Registry<ResourceTypeDef> resources() { return resources; }
    @Override public Registry<TechDef> techs() { return techs; }
    @Override public Registry<CraftDef> craft() { return craft; }
    @Override public Registry<SpeciesDef> species() { return species; }
    @Override public Registry<RandomEventDef> events() { return events; }
    @Override public Registry<LoreDef> lore() { return lore; }
    @Override public Registry<RuleDef> rules() { return rules; }
}
