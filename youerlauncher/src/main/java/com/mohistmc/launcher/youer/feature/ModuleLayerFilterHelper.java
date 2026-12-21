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

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.module.ModuleDescriptor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class ModuleLayerFilterHelper {

    private static final String DROPS = "youer.modLayerDrops";
    private static final String EXPORT_DROPS = "youer.modLayerExportDrops";
    private static final String[] GAME_MODULES = {"neoforge", "minecraft"};
    private static final MethodHandle ADD_READS = createAddReads();

    private ModuleLayerFilterHelper() {
    }

    private static MethodHandle createAddReads() {
        try {
            Field theUnsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) theUnsafe.get(null);
            MethodHandles.lookup().ensureInitialized(MethodHandles.Lookup.class);
            Field implLookup = MethodHandles.Lookup.class.getDeclaredField("IMPL_LOOKUP");
            Object base = unsafe.staticFieldBase(implLookup);
            long offset = unsafe.staticFieldOffset(implLookup);
            MethodHandles.Lookup lookup = (MethodHandles.Lookup) unsafe.getObject(base, offset);
            return lookup.findVirtual(Module.class, "implAddReads", MethodType.methodType(void.class, Module.class));
        } catch (Throwable t) {
            System.err.println("[ModuleLayerFilter] cannot access Module.implAddReads: " + t);
            return null;
        }
    }

    public static Object[] filter(Object[] jars) {
        return adjustExports(dropModules(jars));
    }

    /**
     * Youer compiles the Paper patched Brigadier classes and the game classes into the
     * {@code neoforge} and {@code minecraft} modules of the game layer. Libraries nested
     * in mods are defined as modules of the plugin layer, which only reads its parent
     * layers, so an automatic library module cannot see those classes and fails with an
     * {@code IllegalAccessError} even though the class loader of the plugin layer falls
     * back to the game layer.
     * <p>
     * Adding a read edge from every module of the game layer and its parents to the game
     * modules restores the visibility those libraries expect from the boot layer.
     */
    public static void afterLayerDefined(ModuleLayer layer) {
        Set<ModuleLayer> layers = new HashSet<>();
        Deque<ModuleLayer> queue = new ArrayDeque<>();
        queue.add(layer);
        while (!queue.isEmpty()) {
            ModuleLayer current = queue.poll();
            if (current == null || !layers.add(current)) {
                continue;
            }
            queue.addAll(current.parents());
        }
        for (String name : GAME_MODULES) {
            Module target = null;
            for (ModuleLayer current : layers) {
                Optional<Module> module = current.findModule(name);
                if (module.isPresent()) {
                    target = module.get();
                    break;
                }
            }
            if (target != null) {
                addReads(layers, target);
            }
        }
    }

    private static void addReads(Set<ModuleLayer> layers, Module target) {
        if (ADD_READS == null) {
            return;
        }
        for (ModuleLayer layer : layers) {
            for (Module module : layer.modules()) {
                if (module == target || skips(module)) {
                    continue;
                }
                if (!module.canRead(target)) {
                    try {
                        ADD_READS.invoke(module, target);
                    } catch (Throwable t) {
                        System.err.println("[ModuleLayerFilter] cannot make '" + module.getName()
                            + "' read '" + target.getName() + "': " + t);
                        continue;
                    }
                    if (Boolean.getBoolean("youer.debug")) {
                        System.out.println("[ModuleLayerFilter] module '" + module.getName()
                            + "' now reads '" + target.getName() + "'");
                    }
                }
            }
        }
    }

    private static boolean skips(Module module) {
        String name = module.getName();
        return name.startsWith("java.") || name.startsWith("jdk.");
    }

    private static Object[] dropModules(Object[] jars) {
        String names = System.getProperty(DROPS, "");
        if (names.isEmpty()) {
            return jars;
        }
        Set<String> drops = new HashSet<>(Arrays.asList(names.split(",")));
        int kept = 0;
        for (Object jar : jars) {
            String name = moduleName(jar);
            if (name != null && drops.contains(name)) {
                if (Boolean.getBoolean("youer.debug")) {
                    System.out.println("[ModuleConflict] bundled module '" + name + "' is not added to the mod layer");
                }
                continue;
            }
            jars[kept++] = jar;
        }
        return Arrays.copyOf(jars, kept);
    }

    private static Object[] adjustExports(Object[] jars) {
        Map<String, Set<String>> drops = exportDrops();
        if (drops.isEmpty()) {
            return jars;
        }
        for (int i = 0; i < jars.length; i++) {
            String name = moduleName(jars[i]);
            Set<String> packages = name == null ? null : drops.get(name);
            if (packages != null) {
                jars[i] = wrap(jars[i], packages);
            }
        }
        return jars;
    }

    private static Map<String, Set<String>> exportDrops() {
        String encoded = System.getProperty(EXPORT_DROPS, "");
        Map<String, Set<String>> drops = new LinkedHashMap<>();
        if (encoded.isEmpty()) {
            return drops;
        }
        for (String entry : encoded.split(";")) {
            int split = entry.indexOf('=');
            if (split <= 0 || split == entry.length() - 1) {
                continue;
            }
            drops.put(entry.substring(0, split),
                new HashSet<>(Arrays.asList(entry.substring(split + 1).split("\\|"))));
        }
        return drops;
    }

    private static Object wrap(Object jar, Set<String> packages) {
        try {
            Class<?> jarType = findInterface(jar.getClass(), "cpw.mods.jarhandling.SecureJar");
            Object provider = jarType.getMethod("moduleDataProvider").invoke(jar);
            Class<?> providerType = findInterface(provider.getClass(), "cpw.mods.jarhandling.SecureJar$ModuleDataProvider");
            Object wrappedProvider = Proxy.newProxyInstance(providerType.getClassLoader(), new Class<?>[]{providerType},
                new ProviderHandler(provider, packages));
            Object wrapped = Proxy.newProxyInstance(jarType.getClassLoader(), new Class<?>[]{jarType},
                new JarHandler(jar, wrappedProvider));
            if (Boolean.getBoolean("youer.debug")) {
                System.out.println("[ModuleConflict] module '" + moduleName(jar) + "' no longer exports " + packages);
            }
            return wrapped;
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (Boolean.getBoolean("youer.debug")) {
                System.out.println("[ModuleConflict] cannot adjust exports: " + e);
            }
            return jar;
        }
    }

    private static final class JarHandler implements InvocationHandler {

        private final Object delegate;
        private final Object provider;

        private JarHandler(Object delegate, Object provider) {
            this.delegate = delegate;
            this.provider = provider;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("moduleDataProvider".equals(method.getName())) {
                return provider;
            }
            try {
                return method.invoke(delegate, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }

    private static final class ProviderHandler implements InvocationHandler {

        private final Object delegate;
        private final Set<String> packages;

        private ProviderHandler(Object delegate, Set<String> packages) {
            this.delegate = delegate;
            this.packages = packages;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if ("descriptor".equals(name)) {
                return descriptor((ModuleDescriptor) method.invoke(delegate, args));
            }
            if (("open".equals(name) || "findFile".equals(name)) && args != null && args.length == 1) {
                if (hidden((String) args[0])) {
                    return Optional.empty();
                }
            }
            try {
                return method.invoke(delegate, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }

        private boolean hidden(String path) {
            for (String pkg : packages) {
                if (path.startsWith(pkg.replace('.', '/') + "/")) {
                    return true;
                }
            }
            return false;
        }

        private ModuleDescriptor descriptor(ModuleDescriptor old) {
            ModuleDescriptor.Builder builder = ModuleDescriptor.newModule(old.name(), old.modifiers());
            if (old.isAutomatic()) {
                Set<String> remaining = new HashSet<>(old.packages());
                remaining.removeAll(packages);
                builder.packages(remaining);
                services(builder, old);
                return builder.build();
            }
            for (ModuleDescriptor.Requires require : old.requires()) {
                if (!"java.base".equals(require.name())) {
                    builder.requires(require.modifiers(), require.name());
                }
            }
            for (ModuleDescriptor.Exports export : old.exports()) {
                if (!packages.contains(export.source())) {
                    qualified(builder, export.source(), export.targets(), true);
                }
            }
            for (ModuleDescriptor.Opens open : old.opens()) {
                if (!packages.contains(open.source())) {
                    qualified(builder, open.source(), open.targets(), false);
                }
            }
            services(builder, old);
            builder.packages(old.packages());
            return builder.build();
        }

        private void services(ModuleDescriptor.Builder builder, ModuleDescriptor old) {
            for (String service : old.uses()) {
                if (!hiddenClass(service)) {
                    builder.uses(service);
                }
            }
            for (ModuleDescriptor.Provides provide : old.provides()) {
                List<String> providers = provide.providers().stream()
                    .filter(provider -> !hiddenClass(provider))
                    .toList();
                if (!hiddenClass(provide.service()) && !providers.isEmpty()) {
                    builder.provides(provide.service(), providers);
                }
            }
        }

        private boolean hiddenClass(String className) {
            int dot = className.lastIndexOf('.');
            return dot > 0 && packages.contains(className.substring(0, dot));
        }

        private static void qualified(ModuleDescriptor.Builder builder, String pkg, Set<String> targets, boolean exports) {
            if (targets.isEmpty()) {
                if (exports) {
                    builder.exports(pkg);
                } else {
                    builder.opens(pkg);
                }
            } else if (exports) {
                builder.exports(pkg, targets);
            } else {
                builder.opens(pkg, targets);
            }
        }
    }

    private static String moduleName(Object jar) {
        try {
            Class<?> type = findInterface(jar.getClass(), "cpw.mods.jarhandling.SecureJar");
            Object provider = type.getMethod("moduleDataProvider").invoke(jar);
            Class<?> providerType = findInterface(provider.getClass(), "cpw.mods.jarhandling.SecureJar$ModuleDataProvider");
            return (String) providerType.getMethod("name").invoke(provider);
        } catch (ReflectiveOperationException | NullPointerException e) {
            return null;
        }
    }

    private static Class<?> findInterface(Class<?> type, String name) {
        for (Class<?> candidate : type.getInterfaces()) {
            if (candidate.getName().equals(name)) {
                return candidate;
            }
            Class<?> found = findInterface(candidate, name);
            if (found != null) {
                return found;
            }
        }
        return type.getSuperclass() == null ? null : findInterface(type.getSuperclass(), name);
    }
}
