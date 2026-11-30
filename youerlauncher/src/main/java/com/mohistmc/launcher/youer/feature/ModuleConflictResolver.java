/*
 * Youer - MohistMC
 * Copyright (C) 2018-2026.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package com.mohistmc.launcher.youer.feature;

import com.mohistmc.launcher.youer.Main;
import com.mohistmc.launcher.youer.util.JarLoader;
import com.mohistmc.launcher.youer.util.JarModule;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Detects jars that would claim the same JPMS module name or the same package in two
 * different module layers and takes the legacy classpath copy out of the module layer.
 * <p>
 * The bootstrap launcher turns every legacy classpath entry into a module of the
 * MC-BOOTSTRAP layer, while mods and the libraries they bundle become modules of the
 * plugin and game layers. The resolver of the JDK refuses such a setup when a module
 * reads two modules with the same name or when two of them offer the same package to
 * a module that reads both, the resolver then reports
 * {@code Module x reads more than one module named y} or
 * {@code Modules x and y export package z to module w}.
 * <p>
 * The check here follows the rules of the JDK resolver, a module reads the modules it
 * requires and an automatic module reads every module of its own layer and of every
 * layer below it, an automatic module offers all of its packages while an explicit one
 * only offers its exports.
 * <p>
 * The legacy copy is only removed from the module layer, it is appended to the system
 * class loader instead, so its classes stay reachable from the unnamed module and the
 * library the mod bundles is the one that gets used. A legacy copy another module still
 * has to read is left alone, taking it out would only replace one failure of the resolver
 * with another one.
 * <p>
 * The entry is dropped from {@code legacyClassPath} rather than added to the
 * {@code ignoreList} of the bootstrap launcher, because that list keeps the entry on the
 * classpath and a jar that is both a classpath entry of the system loader and an ignored
 * legacy entry makes the mod launcher lose the {@code minecraft} module of the game layer.
 */
public final class ModuleConflictResolver {

    private static final String JARJAR_PREFIX = "META-INF/jarjar/";
    private static final String JARJAR_METADATA = JARJAR_PREFIX + "metadata.json";
    private static final Pattern JARJAR_PATH = Pattern.compile("\"path\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern JARJAR_GROUP = Pattern.compile("\"group\"\\s*:\\s*\"([^\"]*)\"");
    private static final Map<String, Set<String>> BUNDLED_PACKAGES = new LinkedHashMap<>();
    private static final String LEGACY_CLASS_PATH = "legacyClassPath";
    private static final int MAX_NESTED_DEPTH = 5;
    private static final long MAX_NESTED_BYTES = 64L * 1024 * 1024;
    private static final Set<String> MOD_LAYER_DROPS = new LinkedHashSet<>();
    private static final Map<String, Set<String>> EXPORT_DROPS = new LinkedHashMap<>();

    private ModuleConflictResolver() {
    }

    public static void resolve(List<String> args, List<String> legacyClassPath) {
        MOD_LAYER_DROPS.clear();
        EXPORT_DROPS.clear();
        BUNDLED_PACKAGES.clear();
        List<JarModule> boot = legacyModules(legacyClassPath);
        List<JarModule> game = gameModules(modFiles(args));
        if (boot.isEmpty() || game.isEmpty()) {
            return;
        }

        Layer bootLayer = new Layer(boot, List.of());
        Layer pluginLayer = new Layer(pluginModules(args), List.of(bootLayer));
        Layer gameLayer = new Layer(game, List.of(pluginLayer, bootLayer));

        Set<JarModule> legacy = new LinkedHashSet<>(boot);
        Map<JarModule, Set<JarModule>> duplicates = new LinkedHashMap<>();
        Map<String, Integer> inbound = inboundCounts(bootLayer, pluginLayer, gameLayer);
        for (JarModule reader : game) {
            collect(reader, gameLayer, legacy, duplicates);
        }
        for (JarModule reader : pluginLayer.modules()) {
            collect(reader, pluginLayer, legacy, duplicates);
        }
        dropBundledLibraries(pluginLayer, gameLayer);
        detectExportConflicts(pluginLayer, gameLayer, legacy, inbound);
        if (duplicates.isEmpty() && EXPORT_DROPS.isEmpty() && MOD_LAYER_DROPS.isEmpty()) {
            return;
        }
        ModuleLayerFilter.install(legacyClassPath);

        Set<JarModule> modDuplicates = new LinkedHashSet<>();
        for (Set<JarModule> copies : duplicates.values()) {
            modDuplicates.addAll(copies);
        }
        Set<Path> dropped = new LinkedHashSet<>();
        for (Map.Entry<JarModule, Set<JarModule>> entry : duplicates.entrySet()) {
            JarModule module = entry.getKey();
            Set<JarModule> copies = entry.getValue();
            boolean nestedOnly = copies.stream().allMatch(copy -> copy.source().getParent() == null);
            if (nestedOnly && isNeededBySurvivor(module, duplicates.keySet(), modDuplicates, bootLayer, pluginLayer, gameLayer)) {
                for (JarModule copy : copies) {
                    MOD_LAYER_DROPS.add(copy.name());
                }
                if (Main.DEBUG) {
                    System.out.println("[ModuleConflict] module '" + module.name() + "' of " + module.source()
                        + " stays in the bootstrap layer, the bundled copy is kept off the mod layer");
                }
                continue;
            }
            dropped.add(module.source());
            JarLoader.loadJar(module.source());
        }
        System.setProperty("youer.modLayerDrops", String.join(",", MOD_LAYER_DROPS));
        StringBuilder encoded = new StringBuilder();
        for (Map.Entry<String, Set<String>> entry : EXPORT_DROPS.entrySet()) {
            if (encoded.length() > 0) {
                encoded.append(';');
            }
            encoded.append(entry.getKey()).append('=').append(String.join("|", entry.getValue()));
        }
        System.setProperty("youer.modLayerExportDrops", encoded.toString());
        List<String> fileNames = removeFromLegacyClassPath(legacyClassPath, dropped);
        if (Main.DEBUG) {
            for (String fileName : fileNames) {
                System.out.println("[ModuleConflict] " + fileName + " is no longer a module of the"
                    + " bootstrap layer, the copy the mods ship is used instead");
            }
        }
    }

    /**
     * Takes the given jars out of the legacy classpath the bootstrap launcher turns into
     * the modules of its layer and returns the file names of the entries that went away.
     */
    private static List<String> removeFromLegacyClassPath(List<String> legacyClassPath, Set<Path> dropped) {
        Set<Path> sources = new LinkedHashSet<>();
        for (Path path : dropped) {
            sources.add(path.toAbsolutePath().normalize());
        }
        List<String> kept = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        for (String entry : legacyClassPath) {
            if (sources.contains(Path.of(entry).toAbsolutePath().normalize())) {
                removed.add(Path.of(entry).getFileName().toString());
            } else {
                kept.add(entry);
            }
        }
        if (!removed.isEmpty()) {
            System.setProperty(LEGACY_CLASS_PATH, String.join(File.pathSeparator, kept));
        }
        return removed;
    }

    /**
     * Tells whether a module that survives the fix still needs the legacy copy. A
     * bootstrap automatic module reads every other bootstrap module, while a mod is
     * only counted when it names the module in a require clause.
     */
    private static boolean isNeededBySurvivor(JarModule module, Set<JarModule> conflictingLegacy,
                                             Set<JarModule> modDuplicates, Layer bootLayer, Layer pluginLayer, Layer gameLayer) {
        for (Layer layer : List.of(bootLayer, pluginLayer, gameLayer)) {
            for (JarModule reader : layer.modules()) {
                if (reader == module || conflictingLegacy.contains(reader) || modDuplicates.contains(reader)) {
                    continue;
                }
                Set<JarModule> reads = !reader.automatic() || layer == bootLayer
                    ? reads(reader, layer) : requiredReads(reader, layer);
                if (reads.contains(module)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Walks the modules the reader reads and reports the ones that offer the same
     * module name or the same package twice, exactly like the resolver of the JDK does.
     */
    private static void collect(JarModule reader, Layer layer, Set<JarModule> legacy,
                                Map<JarModule, Set<JarModule>> duplicates) {
        Map<String, JarModule> byName = new HashMap<>();
        byName.put(reader.name(), reader);
        Map<String, JarModule> byPackage = new HashMap<>();
        for (String pkg : reader.packages()) {
            byPackage.put(pkg, reader);
        }

        for (JarModule module : reads(reader, layer)) {
            JarModule sameName = byName.putIfAbsent(module.name(), module);
            if (sameName != null) {
                mark(sameName, module, legacy, duplicates);
            }
            for (String pkg : module.suppliedTo(reader.name())) {
                JarModule samePackage = byPackage.putIfAbsent(pkg, module);
                if (samePackage != null) {
                    mark(samePackage, module, legacy, duplicates);
                }
            }
        }
    }

    /**
     * The modules the reader reads, the ones it requires plus, when it is an automatic
     * module, every module of its own layer and of every layer below it.
     */
    private static Set<JarModule> reads(JarModule reader, Layer layer) {
        Set<JarModule> reads = requiredReads(reader, layer);
        if (reader.automatic()) {
            for (JarModule module : layer.all()) {
                if (module != reader) {
                    reads.add(module);
                }
            }
        }
        return reads;
    }

    private static Set<JarModule> requiredReads(JarModule reader, Layer layer) {
        Set<JarModule> reads = new LinkedHashSet<>();
        for (String required : reader.requires()) {
            Located located = layer.locate(required);
            if (located == null) {
                continue;
            }
            reads.add(located.module());
            if (located.module().automatic()) {
                // a module that requires an automatic module of a lower layer reads
                // all the automatic modules that one reads
                for (JarModule other : located.layer().automaticModules()) {
                    if (other != located.module()) {
                        reads.add(other);
                    }
                }
            }
        }
        return reads;
    }

    /**
     * Remembers the legacy jar of a conflict, only a conflict between a legacy jar and
     * a mod can be solved by taking one of the two out of its module layer.
     */
    private static void detectExportConflicts(Layer pluginLayer, Layer gameLayer, Set<JarModule> legacy,
                                              Map<String, Integer> inbound) {
        Map<String, List<JarModule>> byPackage = new LinkedHashMap<>();
        // nested copies are deduplicated by FML under one module name, hiding a package would hide it from the survivor
        for (JarModule module : pluginLayer.modules()) {
            if (!legacy.contains(module) && module.source().getParent() != null) {
                addOffers(module, byPackage);
            }
        }
        for (JarModule module : gameLayer.modules()) {
            if (!legacy.contains(module) && module.source().getParent() != null) {
                addOffers(module, byPackage);
            }
        }
        for (Map.Entry<String, List<JarModule>> entry : byPackage.entrySet()) {
            List<JarModule> modules = entry.getValue();
            if (modules.size() < 2) {
                continue;
            }
            Set<String> names = new HashSet<>();
            for (JarModule module : modules) {
                names.add(module.name());
            }
            if (names.size() != modules.size()) {
                continue;
            }
            JarModule keeper = modules.get(0);
            for (JarModule candidate : modules) {
                boolean candidateOwns = candidate.packages().contains(entry.getKey());
                boolean keeperOwns = keeper.packages().contains(entry.getKey());
                if (candidateOwns != keeperOwns ? candidateOwns
                    : inbound.getOrDefault(candidate.name(), 0) > inbound.getOrDefault(keeper.name(), 0)) {
                    keeper = candidate;
                }
            }
            for (JarModule module : modules) {
                if (module != keeper) {
                    EXPORT_DROPS.computeIfAbsent(module.name(), key -> new LinkedHashSet<>()).add(entry.getKey());
                }
            }
        }
    }

    private static void addOffers(JarModule module, Map<String, List<JarModule>> byPackage) {
        Set<String> supplied = new HashSet<>(module.suppliedTo(null));
        Set<String> bundled = BUNDLED_PACKAGES.get(module.name());
        if (bundled != null) {
            supplied.addAll(bundled);
        }
        for (String pkg : supplied) {
            byPackage.computeIfAbsent(pkg, key -> new ArrayList<>()).add(module);
        }
    }

    /**
     * FML folds a private nested library into the virtual descriptor of its parent mod,
     * so the standalone module of that library only adds a second export of the same
     * packages. Dropping it keeps the classes reachable through the parent.
     */
    private static void dropBundledLibraries(Layer pluginLayer, Layer gameLayer) {
        Set<String> bundled = new HashSet<>();
        for (Set<String> packages : BUNDLED_PACKAGES.values()) {
            bundled.addAll(packages);
        }
        if (bundled.isEmpty()) {
            return;
        }
        for (Layer layer : List.of(pluginLayer, gameLayer)) {
            for (JarModule module : layer.modules()) {
                if (module.source().getParent() != null) {
                    continue;
                }
                for (String pkg : module.packages()) {
                    if (!bundled.contains(pkg)) {
                        continue;
                    }
                    MOD_LAYER_DROPS.add(module.name());
                    if (Main.DEBUG) {
                        System.out.println("[ModuleConflict] bundled module '" + module.name()
                            + "' is not added to the mod layer, its parent mod already exports the classes");
                    }
                    break;
                }
            }
        }
    }

    private static void mark(JarModule first, JarModule second, Set<JarModule> legacy,
                             Map<JarModule, Set<JarModule>> duplicates) {
        JarModule legacyModule;
        JarModule modCopy;
        if (legacy.contains(first) && !legacy.contains(second)) {
            legacyModule = first;
            modCopy = second;
        } else if (legacy.contains(second) && !legacy.contains(first)) {
            legacyModule = second;
            modCopy = first;
        } else {
            return;
        }
        duplicates.computeIfAbsent(legacyModule, key -> new LinkedHashSet<>()).add(modCopy);
    }

    private static Map<String, Integer> inboundCounts(Layer bootLayer, Layer pluginLayer, Layer gameLayer) {
        Map<String, Integer> counts = new HashMap<>();
        for (Layer layer : List.of(bootLayer, pluginLayer, gameLayer)) {
            for (JarModule module : layer.modules()) {
                for (String required : module.mandatoryRequires()) {
                    counts.merge(required, 1, Integer::sum);
                }
            }
        }
        return counts;
    }

    private static List<JarModule> legacyModules(List<String> legacyClassPath) {
        List<JarModule> modules = new ArrayList<>();
        for (String entry : legacyClassPath) {
            Path path = Path.of(entry);
            if (!Files.isRegularFile(path)) {
                continue;
            }
            JarModule module = JarModule.of(path);
            if (module != null) {
                modules.add(module);
            }
        }
        return modules;
    }

    private static List<JarModule> gameModules(Set<Path> modFiles) {
        List<JarModule> modules = new ArrayList<>();
        for (Path mod : modFiles) {
            JarModule module = JarModule.of(mod);
            if (module != null) {
                modules.add(module);
            }
            collectNestedModules(mod, module == null ? null : module.name(), modules);
        }
        return modules;
    }

    private static void collectNestedModules(Path mod, String parent, List<JarModule> modules) {
        try (ZipFile zip = new ZipFile(mod.toFile())) {
            ZipEntry metadata = zip.getEntry(JARJAR_METADATA);
            if (metadata == null) {
                return;
            }
            byte[] bytes = read(zip, metadata);
            if (bytes == null) {
                return;
            }
            for (Map.Entry<String, Boolean> declared : declaredJars(new String(bytes, StandardCharsets.UTF_8)).entrySet()) {
                ZipEntry entry = zip.getEntry(declared.getKey());
                if (entry == null) {
                    continue;
                }
                byte[] jar = read(zip, entry);
                if (jar == null) {
                    continue;
                }
                if (declared.getValue() && parent != null) {
                    JarModule bundled = JarModule.ofNested(jar, Path.of(declared.getKey()).getFileName().toString());
                    if (bundled != null) {
                        BUNDLED_PACKAGES.computeIfAbsent(parent, key -> new LinkedHashSet<>()).addAll(bundled.packages());
                    }
                }
                collectNestedModules(jar, declared.getKey(), modules, 1);
            }
        } catch (IOException e) {
            // an unreadable mod simply contributes no module
        }
    }

    /**
     * Walks the jars nested inside a jar that is itself nested in a mod. The dependency
     * locator of the mod launcher does that recursively, so a library two levels down is
     * a module of the game layer as well and has to be seen here.
     */
    private static void collectNestedModules(byte[] jar, String entryName, List<JarModule> modules, int depth) {
        JarModule module = JarModule.ofNested(jar, Path.of(entryName).getFileName().toString());
        if (module != null) {
            modules.add(module);
        }
        if (depth >= MAX_NESTED_DEPTH) {
            return;
        }
        Set<String> declared = new LinkedHashSet<>();
        Map<String, byte[]> jars = new HashMap<>();
        try (ZipInputStream nested = new ZipInputStream(new ByteArrayInputStream(jar))) {
            ZipEntry entry;
            while ((entry = nested.getNextEntry()) != null) {
                if (JARJAR_METADATA.equals(entry.getName())) {
                    byte[] bytes = read(nested);
                    if (bytes != null) {
                        declared.addAll(declaredJars(new String(bytes, StandardCharsets.UTF_8)).keySet());
                    }
                } else if (isNestedJar(entry.getName())) {
                    byte[] bytes = read(nested);
                    if (bytes != null) {
                        jars.put(entry.getName(), bytes);
                    }
                }
            }
        } catch (IOException e) {
            // an unreadable nested jar simply contributes no module
        }
        for (Map.Entry<String, byte[]> entry : jars.entrySet()) {
            if (declared.contains(entry.getKey())) {
                collectNestedModules(entry.getValue(), entry.getKey(), modules, depth + 1);
            }
        }
    }

    /**
     * Returns the declared nested jars and whether each one is a private library FML
     * merges into its parent module descriptor instead of loading it as its own mod.
     */
    private static Map<String, Boolean> declaredJars(String metadata) {
        Map<String, Boolean> paths = new LinkedHashMap<>();
        Matcher matcher = JARJAR_PATH.matcher(metadata);
        while (matcher.find()) {
            String path = matcher.group(1);
            if (!path.endsWith(".jar")) {
                continue;
            }
            String before = metadata.substring(Math.max(0, matcher.start() - 512), matcher.start());
            Matcher group = JARJAR_GROUP.matcher(before);
            boolean privateLibrary = false;
            while (group.find()) {
                privateLibrary = group.group(1).isEmpty();
            }
            paths.put(path, privateLibrary);
        }
        return paths;
    }

    private static boolean isNestedJar(String entryName) {
        return entryName.startsWith(JARJAR_PREFIX) && entryName.endsWith(".jar");
    }

    /**
     * The bytes of an entry, or null when it is too big to be worth reading or cannot be read.
     */
    private static byte[] read(ZipFile zip, ZipEntry entry) {
        if (entry.getSize() > MAX_NESTED_BYTES) {
            return null;
        }
        try (InputStream in = zip.getInputStream(entry)) {
            return read(in);
        } catch (IOException e) {
            return null;
        }
    }

    private static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long read = 0;
        int chunk;
        while ((chunk = in.read(buffer)) != -1) {
            read += chunk;
            if (read > MAX_NESTED_BYTES) {
                return null;
            }
            out.write(buffer, 0, chunk);
        }
        return out.toByteArray();
    }

    private static Set<Path> modFiles(List<String> args) {
        Set<Path> files = new LinkedHashSet<>();
        File[] mods = new File("mods").listFiles((dir, name) -> name.endsWith(".jar"));
        if (mods != null) {
            for (File mod : mods) {
                files.add(mod.toPath());
            }
        }
        files.addAll(universalJars(args));
        files.addAll(layerLibraries(args, "fml.gameLayerLibraries"));
        return files;
    }

    private static List<JarModule> pluginModules(List<String> args) {
        List<JarModule> modules = new ArrayList<>();
        for (Path path : layerLibraries(args, "fml.pluginLayerLibraries")) {
            JarModule module = JarModule.of(path);
            if (module != null) {
                modules.add(module);
            }
            collectNestedModules(path, module == null ? null : module.name(), modules);
        }
        return modules;
    }

    private static List<Path> universalJars(List<String> args) {
        String libraryDirectory = property(args, "libraryDirectory", "libraries");
        String version = argumentValue(args, "--fml.neoForgeVersion ");
        if (version != null) {
            Path jar = Path.of(libraryDirectory, "net/neoforged/neoforge", version, "neoforge-" + version + "-universal.jar");
            if (Files.isRegularFile(jar)) {
                return List.of(jar);
            }
        }
        Path root = Path.of(libraryDirectory);
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(root, 8)) {
            return stream.filter(path -> path.getFileName().toString().endsWith("-universal.jar"))
                .filter(Files::isRegularFile)
                .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static List<Path> layerLibraries(List<String> args, String key) {
        String libraryDirectory = property(args, "libraryDirectory", "libraries");
        List<Path> paths = new ArrayList<>();
        for (String name : property(args, key, "").split(",")) {
            if (name.isBlank()) {
                continue;
            }
            Path path = Path.of(name);
            if (!Files.isRegularFile(path)) {
                path = Path.of(libraryDirectory, name);
            }
            if (Files.isRegularFile(path)) {
                paths.add(path);
            }
        }
        return paths;
    }

    private static String argumentValue(List<String> args, String prefix) {
        for (String arg : args) {
            if (arg.startsWith(prefix)) {
                String value = arg.substring(prefix.length()).trim();
                if (!value.isEmpty()) {
                    return value;
                }
            }
        }
        return null;
    }

    private static String property(List<String> args, String key, String defaultValue) {
        String prefix = "-D" + key + "=";
        for (String arg : args) {
            if (arg.startsWith(prefix)) {
                return arg.substring(prefix.length());
            }
        }
        return defaultValue;
    }

    /**
     * A layer of modules, the layers below it are the ones a module of this layer reads
     * when it is an automatic module.
     */
    private static final class Layer {

        private final List<JarModule> modules;
        private final List<Layer> parents;

        private Layer(List<JarModule> modules, List<Layer> parents) {
            this.modules = modules;
            this.parents = parents;
        }

        private List<JarModule> modules() {
            return modules;
        }

        /**
         * Every module of this layer and of the layers below it.
         */
        private List<JarModule> all() {
            List<JarModule> all = new ArrayList<>(modules);
            for (Layer parent : parents) {
                all.addAll(parent.all());
            }
            return all;
        }

        private List<JarModule> automaticModules() {
            List<JarModule> automatic = new ArrayList<>();
            for (JarModule module : all()) {
                if (module.automatic()) {
                    automatic.add(module);
                }
            }
            return automatic;
        }

        /**
         * The module with the given name, the own layer comes first, then the layers
         * below it.
         */
        private Located locate(String name) {
            for (JarModule module : modules) {
                if (module.name().equals(name)) {
                    return new Located(module, this);
                }
            }
            for (Layer parent : parents) {
                Located located = parent.locate(name);
                if (located != null) {
                    return located;
                }
            }
            return null;
        }
    }

    private record Located(JarModule module, Layer layer) {
    }
}
