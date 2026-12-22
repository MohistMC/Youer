package com.mohistmc.youer.feature;

import com.github.luben.zstd.ZstdOutputStream;
import com.mohistmc.tools.NamedThreadFactory;
import com.mohistmc.youer.Youer;
import com.mohistmc.youer.YouerConfig;
import com.mohistmc.youer.util.I18n;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;

public class WorldBackup {

    private static final ScheduledExecutorService SCHEDULER = new ScheduledThreadPoolExecutor(1, new NamedThreadFactory("WorldBackup"));

    private static final int ZSTD_LEVEL = 15;

    // Cap for stop() waiting on a backup that is already unwinding after cancellation.
    private static final long STOP_TIMEOUT_SECONDS = 10L;

    private static final Object BACKUP_LOCK = new Object();

    private static volatile Progress progress;

    // submit() returns a plain Future, only schedule() returns a ScheduledFuture
    private static volatile Future<?> currentTask;

    private static volatile boolean cancelled;

    public static void start() {
        if (YouerConfig.backup_world_enable) {
            SCHEDULER.scheduleAtFixedRate(() -> {
                if (MinecraftServer.getServer().hasStopped()) return;
                backup();
            }, 1000L * YouerConfig.backup_world_interval, 1000L * YouerConfig.backup_world_interval, TimeUnit.MILLISECONDS);
            Youer.LOGGER.info(I18n.as("worldbackupcmd.notice.backupScheduled", YouerConfig.backup_world_interval));
        }
    }

    public static void stop() {
        cancelled = true;
        Future<?> task = currentTask;
        if (task != null) {
            task.cancel(true);
        }
        SCHEDULER.shutdown();
        try {
            if (!SCHEDULER.awaitTermination(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                SCHEDULER.shutdownNow();
            }
        } catch (InterruptedException e) {
            SCHEDULER.shutdownNow();
            Thread.currentThread().interrupt();
        }
        synchronized (BACKUP_LOCK) {
            // wait for a cancelled backup to unwind and clean up its temp file
        }
        if (progress != null) {
            progress = null;
        }
    }

    public static void backup(CommandSender sender) {
        sender.sendMessage(I18n.as("worldbackupcmd.notice.creatingWorldBackup"));
        currentTask = SCHEDULER.submit(() -> {
            try {
                doBackup();
                sender.sendMessage(I18n.as("worldbackupcmd.notice.worldComplete"));
            } catch (Exception e) {
                Youer.LOGGER.error("Failed to backup world.", e);
            }
        });
    }

    public static String progressMessage() {
        Progress current = progress;
        if (current == null) {
            return I18n.as("worldbackupcmd.notice.noBackupInProgress");
        }
        return current.describe();
    }

    public static boolean isRunning() {
        return progress != null;
    }

    public static void backup() {
        try {
            doBackup();
            Youer.LOGGER.info(I18n.as("worldbackupcmd.notice.worldCompleteLog"));
        } catch (Exception e) {
            Youer.LOGGER.error("Failed to backup world.", e);
        }
    }

    private static void doBackup() throws IOException {
        synchronized (BACKUP_LOCK) {
            cancelled = false;
            try {
                String overworldName = MinecraftServer.getServer().getLevel(Level.OVERWORLD).getWorld().getName();
                Path worldPath = Paths.get(MinecraftServer.getServer().getLevel(Level.OVERWORLD).name);
                String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
                boolean useZstd = YouerConfig.backup_world_use_zstd;
                String ext = useZstd ? ".tar.zst" : ".zip";
                File backupDir = new File("./YouerBackups");
                backupDir.mkdirs();

                if (!isBypassed(overworldName)) {
                    Path overworldTarget = new File(backupDir, "world-" + timestamp + ext).toPath();
                    backupDirectory(worldPath, overworldTarget, useZstd);
                    cleanupOldBackups(backupDir, "world-");
                }

                for (World world : Bukkit.getWorlds()) {
                    if (world.isBukkit() && !isBypassed(world.getName())) {
                        // Bukkit世界的存储目录独立于主世界，需单独备份
                        Path bukkitWorldPath = world.getWorldFolder().toPath();
                        String worldName = world.getName();
                        Path bukkitTarget = new File(backupDir, worldName + "-" + timestamp + ext).toPath();
                        backupDirectory(bukkitWorldPath, bukkitTarget, useZstd);
                        cleanupOldBackups(backupDir, worldName + "-");
                    }
                }
            } finally {
                progress = null;
                if (cancelled) {
                    Youer.LOGGER.info(I18n.as("worldbackupcmd.notice.backupCancelled"));
                }
            }
        }
    }

    private static boolean isBypassed(String worldName) {
        return YouerConfig.backup_world_bypass.stream().anyMatch(worldName::startsWith);
    }

    private static void ensureNotCancelled() {
        if (cancelled) {
            throw new CancellationException("backup cancelled");
        }
    }

    private static void backupDirectory(Path sourceDir, Path targetFile, boolean useZstd) throws IOException {
        Path tempFile = targetFile.resolveSibling(targetFile.getFileName() + ".tmp");
        Progress current = new Progress(sourceDir, targetFile);
        progress = current;
        Files.deleteIfExists(tempFile);
        boolean moved = false;
        try {
            if (useZstd) {
                try (OutputStream fos = Files.newOutputStream(tempFile);
                     ZstdOutputStream zos = new ZstdOutputStream(fos, ZSTD_LEVEL)) {
                    writeTarArchive(sourceDir, zos, current);
                }
            } else {
                try (OutputStream fos = Files.newOutputStream(tempFile);
                     ZipOutputStream zos = new ZipOutputStream(fos);
                    Stream<Path> pathStream = Files.walk(sourceDir, FileVisitOption.FOLLOW_LINKS)) {
                    pathStream
                            .filter(p -> !p.equals(sourceDir))
                            .filter(p -> !p.getFileName().toString().equals("session.lock"))
                            .forEach(p -> {
                                addToZip(sourceDir, p, zos);
                                current.onEntry(p);
                            });
                }
            }
            ensureNotCancelled();
            Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            moved = true;
            current.finish();
        } finally {
            if (!moved) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException e) {
                    Youer.LOGGER.warn("Failed to delete partial backup {}", tempFile, e);
                }
            }
        }
    }

    private static void addToZip(Path baseDir, Path file, ZipOutputStream zos) {
        try {
            String entryName = baseDir.relativize(file).toString().replace("\\", "/");
            if (Files.isDirectory(file)) {
                zos.putNextEntry(new ZipEntry(entryName + "/"));
                zos.closeEntry();
            } else {
                zos.putNextEntry(new ZipEntry(entryName));
                try (FileInputStream fis = new FileInputStream(file.toFile())) {
                    fis.transferTo(zos);
                }
                zos.closeEntry();
            }
        } catch (IOException e) {
            Youer.LOGGER.warn(I18n.as("worldbackupcmd.notice.skippedLockedFile", file.getFileName()), e);
        }
    }

    private static void writeTarArchive(Path baseDir, OutputStream os, Progress current) throws IOException {
        try (var stream = Files.walk(baseDir, FileVisitOption.FOLLOW_LINKS)
                .filter(p -> !p.equals(baseDir))
                .filter(p -> !p.getFileName().toString().equals("session.lock"))
                .sorted()) {
            var list = stream.toList();
            current.setTotal(list.size());
            for (Path file : list) {
                ensureNotCancelled();
                writeTarEntry(baseDir, file, os);
                current.onEntry(file);
            }
            // End of archive: two 512-byte zero blocks
            os.write(new byte[1024]);
            os.flush();
        }
    }

    private static void writeTarEntry(Path baseDir, Path file, OutputStream os) {
        try {
            String entryName = baseDir.relativize(file).toString().replace("\\", "/");
            boolean isDir = Files.isDirectory(file);
            long size = isDir ? 0 : Files.size(file);

            byte[] nameBytes = entryName.getBytes(StandardCharsets.UTF_8);

            // For paths > 100 bytes, write a PAX extended header (POSIX.1-2001)
            // This modern TAR extension supports arbitrarily long filenames
            if (nameBytes.length > 100) {
                writePaxPathHeader(entryName, isDir, os);
                // The actual file entry uses just the filename, since PAX header carries the full path
                String shortName = file.getFileName().toString();
                nameBytes = shortName.getBytes(StandardCharsets.UTF_8);
                if (nameBytes.length > 100) {
                    nameBytes = Arrays.copyOf(nameBytes, 100);
                }
            }

            byte[] header = new byte[512];

            // File name (100 bytes)
            System.arraycopy(nameBytes, 0, header, 0, nameBytes.length);

            // Mode (8 bytes)
            String mode = isDir ? "040755" : "0100644";
            System.arraycopy(mode.getBytes(StandardCharsets.US_ASCII), 0, header, 100, mode.length());

            // Size (12 bytes) - octal with leading zeros, trailing space
            String sizeStr = String.format("%011o", size);
            System.arraycopy(sizeStr.getBytes(StandardCharsets.US_ASCII), 0, header, 124, 11);
            header[135] = ' ';

            // MTime (12 bytes)
            String mtimeStr = String.format("%011o", System.currentTimeMillis() / 1000);
            System.arraycopy(mtimeStr.getBytes(StandardCharsets.US_ASCII), 0, header, 136, 11);
            header[147] = ' ';

            // Type flag: '5' = directory, '0' = regular file
            header[156] = isDir ? (byte) '5' : (byte) '0';

            // USTAR magic + version
            System.arraycopy("ustar\0".getBytes(StandardCharsets.US_ASCII), 0, header, 257, 6);
            System.arraycopy("00".getBytes(StandardCharsets.US_ASCII), 0, header, 263, 2);

            // Checksum: sum all bytes with checksum field treated as spaces
            Arrays.fill(header, 148, 156, (byte) ' ');
            int sum = 0;
            for (byte b : header) {
                sum += b & 0xFF;
            }
            String chksumStr = String.format("%06o", sum);
            System.arraycopy(chksumStr.getBytes(StandardCharsets.US_ASCII), 0, header, 148, 6);
            header[154] = ' ';
            header[155] = 0;

            os.write(header);

            // Write file content
            if (!isDir) {
                try (InputStream is = Files.newInputStream(file)) {
                    byte[] buffer = new byte[8192];
                    int len;
                    while ((len = is.read(buffer)) != -1) {
                        ensureNotCancelled();
                        os.write(buffer, 0, len);
                    }
                }
                // Pad to 512-byte boundary
                int padding = (int) ((512 - (size % 512)) % 512);
                if (padding > 0) {
                    os.write(new byte[padding]);
                }
            }
        } catch (IOException e) {
            Youer.LOGGER.warn(I18n.as("worldbackupcmd.notice.skippedLockedFile", file.getFileName()), e);
        }
    }

    /** Writes a PAX extended header (type 'x') carrying the full entry path. */
    private static void writePaxPathHeader(String entryName, boolean isDir, OutputStream os) throws IOException {
        // PAX header record format: "<length> path=<value>\n"
        // where length includes the digits, the space, and the value itself.
        // Solve for the correct length iteratively.
        String paxValue = "path=" + entryName + "\n";
        int dataLen = paxValue.length();
        int totalLen = dataLen + 2; // minimum: 1 digit + 1 space
        while (String.valueOf(totalLen).length() + 1 != totalLen - dataLen) {
            totalLen++;
        }
        String record = totalLen + " " + paxValue;

        byte[] data = record.getBytes(StandardCharsets.UTF_8);

        byte[] header = new byte[512];

        // Name: the parent directory path + "/PaxHeaders" (convention for locating the header)
        String parent = "";
        int idx = entryName.lastIndexOf('/');
        if (idx >= 0) {
            parent = entryName.substring(0, idx);
        }
        String paxName = parent.isEmpty() ? "PaxHeaders" : parent + "/PaxHeaders";
        byte[] paxNameBytes = paxName.getBytes(StandardCharsets.UTF_8);
        if (paxNameBytes.length > 100) {
            paxNameBytes = Arrays.copyOf(paxNameBytes, 100);
        }
        System.arraycopy(paxNameBytes, 0, header, 0, paxNameBytes.length);

        // Mode (0644)
        String mode = "000644\0";
        System.arraycopy(mode.getBytes(StandardCharsets.US_ASCII), 0, header, 100, mode.length());

        // Size (12 bytes)
        String sizeStr = String.format("%011o", data.length);
        System.arraycopy(sizeStr.getBytes(StandardCharsets.US_ASCII), 0, header, 124, 11);
        header[135] = ' ';

        // MTime (12 bytes)
        String mtimeStr = String.format("%011o", System.currentTimeMillis() / 1000);
        System.arraycopy(mtimeStr.getBytes(StandardCharsets.US_ASCII), 0, header, 136, 11);
        header[147] = ' ';

        // Type flag: 'x' = PAX extended header
        header[156] = (byte) 'x';

        // USTAR magic + version
        System.arraycopy("ustar\0".getBytes(StandardCharsets.US_ASCII), 0, header, 257, 6);
        System.arraycopy("00".getBytes(StandardCharsets.US_ASCII), 0, header, 263, 2);

        // Checksum
        Arrays.fill(header, 148, 156, (byte) ' ');
        int sum = 0;
        for (byte b : header) {
            sum += b & 0xFF;
        }
        String chksumStr = String.format("%06o", sum);
        System.arraycopy(chksumStr.getBytes(StandardCharsets.US_ASCII), 0, header, 148, 6);
        header[154] = ' ';
        header[155] = 0;

        os.write(header);
        os.write(data);

        // Pad to 512-byte boundary
        int padding = (int) ((512 - (data.length % 512)) % 512);
        if (padding > 0) {
            os.write(new byte[padding]);
        }
    }

    private static void cleanupOldBackups(File backupDir, String prefix) {
        int max = YouerConfig.backup_world_max_backups;
        if (max <= 0) return;

        File[] files = backupDir.listFiles((e, name) -> name.startsWith(prefix)
                && (name.endsWith(".zip") || name.endsWith(".tar.zst") || name.endsWith(".zst")));
        if (files == null || files.length <= max) return;

        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        int toDelete = files.length - max;
        for (int i = 0; i < toDelete; i++) {
            if (files[i].delete()) {
                Youer.LOGGER.info(I18n.as("worldbackupcmd.notice.deletedOldBackup", files[i].getName()));
            }
        }
    }

    private static final class Progress {
        private final Path sourceDir;
        private final Path targetFile;
        private final long startNanos = System.nanoTime();
        private volatile int total;
        private volatile int done;
        private volatile String currentEntry = "";
        private volatile boolean finished;

        private Progress(Path sourceDir, Path targetFile) {
            this.sourceDir = sourceDir;
            this.targetFile = targetFile;
        }

        private void setTotal(int total) {
            this.total = total;
        }

        private void onEntry(Path file) {
            this.done++;
            this.currentEntry = sourceDir.relativize(file).toString();
        }

        private void finish() {
            this.finished = true;
        }

        private String describe() {
            long elapsed = (System.nanoTime() - this.startNanos) / 1_000_000_000L;
            if (finished) {
                return I18n.as("worldbackupcmd.notice.progressDone", targetFile.getFileName().toString(), elapsed);
            }
            if (total <= 0) {
                return I18n.as("worldbackupcmd.notice.progressScanning", targetFile.getFileName().toString(), elapsed);
            }
            int pct = (int) Math.min(100L, done * 100L / total);
            return I18n.as("worldbackupcmd.notice.progress", targetFile.getFileName().toString(), done, total, pct, elapsed)
                    + (currentEntry.isEmpty() ? "" : " " + I18n.as("worldbackupcmd.notice.progressEntry", currentEntry));
        }
    }
}
