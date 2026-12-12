package com.modsync.agent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 独立小进程：等游戏退出后，把暂存区的新 jar 换进 mods，把多余的旧 jar 移到
 * mods-disabled-by-modsync。只用 JDK，不加载任何 Forge 类，所以游戏退出后还能跑。
 */
public final class ApplyAgent {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ApplyAgent() {
    }

    public static void main(String[] args) {
        Map<String, String> a = parse(args);
        Path root = Path.of(a.getOrDefault("--root", ".")).toAbsolutePath().normalize();
        Path pending = Path.of(a.getOrDefault("--pending", root.resolve("config/modsync/pending.tsv").toString()));
        Path log = Path.of(a.getOrDefault("--log", root.resolve("config/modsync/apply.log").toString()));
        Path pidfile = a.containsKey("--pidfile") ? Path.of(a.get("--pidfile")) : null;
        long pid = parseLong(a.getOrDefault("--pid", "0"), 0);

        Path lock = pending.resolveSibling("apply.lock");
        try {
            claimLock(lock);
        } catch (IOException e) {
            log(log, "另一个应用进程还在，退出");
            return;
        }

        try {
            log(log, "启动：等待游戏进程 " + pid + " 退出");
            waitForExit(pid);
            log(log, "游戏已退出，开始应用");
            Result r = apply(root, pending, log);
            writeResult(pending, r);
            if (r.errors == 0) {
                Files.deleteIfExists(pending);
            }
            log(log, "结束：成功 " + r.ok + " 项，失败 " + r.errors + " 项");
        } catch (Throwable t) {
            log(log, "应用失败：" + t);
        } finally {
            try {
                Files.deleteIfExists(lock);
            } catch (IOException ignored) {
            }
            if (pidfile != null) {
                try {
                    Files.deleteIfExists(pidfile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void waitForExit(long pid) throws InterruptedException {
        if (pid <= 0) {
            return;
        }
        long deadline = System.currentTimeMillis() + 12L * 60 * 60 * 1000;
        while (System.currentTimeMillis() < deadline) {
            Optional<ProcessHandle> h = ProcessHandle.of(pid);
            if (h.isEmpty() || !h.get().isAlive()) {
                return;
            }
            Thread.sleep(500);
        }
    }

    private static Result apply(Path root, Path pending, Path log) throws IOException {
        Path mods = root.resolve("mods");
        Path staging = root.resolve("modsync-staging");
        Path disabled = root.resolve("mods-disabled-by-modsync");
        Files.createDirectories(disabled);

        Result r = new Result();
        List<String> lines = Files.readAllLines(pending, StandardCharsets.UTF_8);
        for (String line : lines) {
            if (line == null || line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t", -1);
            if (f.length < 3) {
                log(log, "跳过坏行：" + line);
                r.errors++;
                continue;
            }
            try {
                if ("OUT".equals(f[0])) {
                    Path src = safe(mods, f[1]);
                    if (!Files.isRegularFile(src)) {
                        log(log, "移出跳过（不存在）：" + f[1]);
                        continue;
                    }
                    Path dst = unique(disabled, Path.of(f[1]).getFileName().toString());
                    moveRetry(src, dst);
                    log(log, "移出：" + f[1] + " -> " + dst.getFileName());
                    r.ok++;
                } else if ("IN".equals(f[0])) {
                    Path src = safe(staging, f[1]);
                    Path dst = safe(mods, f[2]);
                    if (!Files.isRegularFile(src)) {
                        throw new IOException("暂存文件不存在：" + f[1]);
                    }
                    if (f.length > 3 && !f[3].isEmpty()) {
                        String actual = com.modsync.core.Hash.sha256(src);
                        if (!actual.equalsIgnoreCase(f[3])) {
                            throw new IOException("暂存文件 SHA-256 不一致：" + f[1]);
                        }
                    }
                    if (Files.exists(dst)) {
                        Path old = unique(disabled, dst.getFileName() + ".pre-" + System.currentTimeMillis());
                        moveRetry(dst, old);
                        log(log, "旧文件先移出：" + f[2] + " -> " + old.getFileName());
                    }
                    moveRetry(src, dst);
                    log(log, "移入：" + f[2]);
                    r.ok++;
                } else {
                    log(log, "未知操作：" + f[0]);
                    r.errors++;
                }
            } catch (Throwable t) {
                log(log, "失败 " + f[0] + " " + f[1] + "：" + t.getMessage());
                r.errors++;
            }
        }
        return r;
    }

    private static void writeResult(Path pending, Result r) {
        try {
            Path out = pending.resolveSibling("apply-result.txt");
            String text = LocalDateTime.now().format(TS) + " 应用完成：成功 " + r.ok + " 项，失败 " + r.errors + " 项\n";
            Files.writeString(out, text, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private static void claimLock(Path lock) throws IOException {
        Files.createDirectories(lock.getParent());
        if (Files.exists(lock)) {
            long other = parseLong(readString(lock), -1);
            boolean alive = other > 0 && ProcessHandle.of(other).map(ProcessHandle::isAlive).orElse(false);
            if (alive && other != ProcessHandle.current().pid()) {
                throw new IOException("lock held");
            }
            Files.deleteIfExists(lock);
        }
        Files.writeString(lock, Long.toString(ProcessHandle.current().pid()), StandardCharsets.UTF_8);
    }

    private static String readString(Path p) {
        try {
            return Files.readString(p, StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return "";
        }
    }

    private static Path safe(Path base, String rel) throws IOException {
        String r = rel == null ? "" : rel.replace('\\', '/');
        if (r.isEmpty() || r.startsWith("/") || r.contains("..") || r.contains(":")) {
            throw new IOException("非法路径：" + rel);
        }
        Path p = base.resolve(r).normalize();
        if (!p.startsWith(base)) {
            throw new IOException("路径越界：" + rel);
        }
        return p;
    }

    private static Path unique(Path dir, String name) throws IOException {
        Files.createDirectories(dir);
        String safeName = name == null || name.isBlank() ? "file" : name.replace('\\', '_').replace('/', '_');
        Path p = dir.resolve(safeName);
        int i = 1;
        while (Files.exists(p)) {
            p = dir.resolve(safeName + "." + i++);
        }
        return p;
    }

    private static void moveRetry(Path src, Path dst) throws IOException {
        IOException last = null;
        for (int i = 0; i < 12; i++) {
            try {
                Files.createDirectories(dst.getParent());
                Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                last = e;
                try {
                    Thread.sleep(700);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
        throw last == null ? new IOException("移动失败") : last;
    }

    private static void log(Path log, String text) {
        String line = LocalDateTime.now().format(TS) + " " + text + System.lineSeparator();
        System.out.print("[modsync-agent] " + line);
        try {
            Files.createDirectories(log.getParent());
            Files.writeString(log, line, StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }

    private static Map<String, String> parse(String[] args) {
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) {
            if (args[i].startsWith("--")) {
                out.put(args[i], args[i + 1]);
            }
        }
        return out;
    }

    private static long parseLong(String s, long def) {
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static final class Result {
        int ok;
        int errors;
    }
}
