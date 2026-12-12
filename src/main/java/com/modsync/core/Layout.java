package com.modsync.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 游戏目录下的固定路径，全部集中在 modsync 自己的目录里，不碰存档和已有配置。 */
public final class Layout {

    public final Path gameDir;
    public final Path modsDir;
    public final Path stagingDir;
    public final Path disabledDir;
    public final Path configDir;
    public final Path pendingFile;
    public final Path logFile;
    public final Path resultFile;
    public final Path keepFile;
    public final Path watcherPidFile;

    private Layout(Path gameDir) {
        this.gameDir = gameDir;
        this.modsDir = gameDir.resolve("mods");
        this.stagingDir = gameDir.resolve("modsync-staging");
        this.disabledDir = gameDir.resolve("mods-disabled-by-modsync");
        this.configDir = gameDir.resolve("config").resolve("modsync");
        this.pendingFile = configDir.resolve("pending.tsv");
        this.logFile = configDir.resolve("apply.log");
        this.resultFile = configDir.resolve("apply-result.txt");
        this.keepFile = configDir.resolve("keep.txt");
        this.watcherPidFile = configDir.resolve("watcher.pid");
    }

    public static Layout of(Path gameDir) {
        return new Layout(gameDir.toAbsolutePath().normalize());
    }

    public void ensureDirs() throws IOException {
        Files.createDirectories(stagingDir);
        Files.createDirectories(disabledDir);
        Files.createDirectories(configDir);
    }

    public void ensureKeep() throws IOException {
        if (Files.isRegularFile(keepFile)) {
            return;
        }
        String template = "# 一行一个 modid 或 jar 文件名；列在这里的模组即使对方没有，也不会被自动禁用。\n"
                + "# 例如：xaerominimap\n";
        Files.writeString(keepFile, template, StandardCharsets.UTF_8);
    }
}
