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

import com.mohistmc.launcher.youer.util.JarLoader;
import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class ModuleLayerFilter {

    private static boolean installed;

    private ModuleLayerFilter() {
    }

    public static void install(List<String> legacyClassPath) {
        if (installed) {
            return;
        }
        Instrumentation inst = JarLoader.instrumentation();
        if (inst == null) {
            return;
        }
        installed = true;
        try {
            Path jar = helperJar().toAbsolutePath().normalize();
            legacyClassPath.add(jar.toString());
            System.setProperty("legacyClassPath", String.join(System.getProperty("path.separator"), legacyClassPath));
        } catch (IOException | URISyntaxException e) {
            throw new RuntimeException(e);
        }
        inst.addTransformer(new Transformer(), false);
    }

    private static Path helperJar() throws IOException, URISyntaxException {
        Path path = Path.of("libraries/com/mohistmc/youer-layerfilter/youer-layerfilter.jar");
        Files.createDirectories(path.getParent());
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Automatic-Module-Name", "youer.layerfilter");
        Path source = Path.of(ModuleLayerFilter.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String prefix = "com/mohistmc/launcher/youer/feature/ModuleLayerFilterHelper";
        try (ZipFile zip = new ZipFile(source.toFile());
             JarOutputStream out = new JarOutputStream(Files.newOutputStream(path), manifest)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.getName().startsWith(prefix) || !entry.getName().endsWith(".class")) {
                    continue;
                }
                out.putNextEntry(new JarEntry(entry.getName()));
                try (InputStream in = zip.getInputStream(entry)) {
                    in.transferTo(out);
                }
                out.closeEntry();
            }
        }
        return path;
    }

    private static final class Transformer implements ClassFileTransformer {

        @Override
        public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                                ProtectionDomain protectionDomain, byte[] classfileBuffer) {
            if (!"cpw/mods/modlauncher/ModuleLayerHandler".equals(className)) {
                return null;
            }
            ClassReader reader = new ClassReader(classfileBuffer);
            ClassWriter writer = new ClassWriter(0);
            reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    MethodVisitor visitor = super.visitMethod(access, name, descriptor, signature, exceptions);
                    if (!"buildLayer".equals(name) || !descriptor.startsWith("(Lcpw/mods/modlauncher/api/IModuleLayerManager$Layer;")) {
                        return visitor;
                    }
                    return new MethodVisitor(Opcodes.ASM9, visitor) {
                        private boolean injected;
                        private boolean layerInjected;

                        @Override
                        public void visitVarInsn(int opcode, int var) {
                            super.visitVarInsn(opcode, var);
                            if (opcode != Opcodes.ASTORE || var != 3 || injected) {
                                return;
                            }
                            injected = true;
                            super.visitVarInsn(Opcodes.ALOAD, 3);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC,
                                "com/mohistmc/launcher/youer/feature/ModuleLayerFilterHelper",
                                "filter", "([Ljava/lang/Object;)[Ljava/lang/Object;", false);
                            super.visitTypeInsn(Opcodes.CHECKCAST, "[Lcpw/mods/jarhandling/SecureJar;");
                            super.visitVarInsn(Opcodes.ASTORE, 3);
                        }

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
                            super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                            if (layerInjected || opcode != Opcodes.INVOKEVIRTUAL
                                || !"java/lang/ModuleLayer$Controller".equals(owner)
                                || !"layer".equals(name) || !"()Ljava/lang/ModuleLayer;".equals(descriptor)) {
                                return;
                            }
                            // the defined layer is on top of the stack right after Controller.layer()
                            layerInjected = true;
                            super.visitInsn(Opcodes.DUP);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC,
                                "com/mohistmc/launcher/youer/feature/ModuleLayerFilterHelper",
                                "afterLayerDefined", "(Ljava/lang/ModuleLayer;)V", false);
                        }
                    };
                }
            }, 0);
            return writer.toByteArray();
        }
    }
}
