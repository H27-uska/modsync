package com.modsync.ui;

import com.modsync.core.AgentPack;
import com.modsync.core.Diff;
import com.modsync.core.Entry;
import com.modsync.core.Hash;
import com.modsync.core.Layout;
import com.modsync.core.Manifest;
import com.modsync.core.NetInfo;
import com.modsync.core.Pending;
import com.modsync.core.SyncClient;
import com.modsync.core.SyncServer;
import com.modsync.core.Wire;
import com.modsync.mod.ForgeManifest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

public final class ModSyncScreen extends Screen {

    private static final int DEFAULT_PORT = 4455;

    private final Screen parent;
    private Layout layout;
    private Diff diff;
    private Manifest hostManifest;
    private static SyncServer server;
    private static String hostAddress = "";
    private static String hostCode = "";
    private static String lastAddr = "";
    private static String lastCode = "";

    private String checkedHost = "";
    private int checkedPort = DEFAULT_PORT;
    private String checkedCode = "";
    private String addrText = "";
    private String codeText = "";
    private EditBox addrBox;
    private EditBox codeBox;
    private Button alignButton;
    private boolean confirmArmed;

    private volatile String status = "先点“开启共享”，或填对方地址后点“检查差异”。";
    private boolean busy;

    private final List<String> infoLines = new ArrayList<>();
    private final List<String> diffLines = new ArrayList<>();

    public ModSyncScreen(Screen parent) {
        super(Component.literal("模组同步"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        if (this.layout == null) {
            this.layout = Layout.of(FMLPaths.GAMEDIR.get());
            try {
                this.layout.ensureDirs();
                this.layout.ensureKeep();
            } catch (IOException e) {
                this.status = "初始化失败：" + e.getMessage();
            }
        }
        if (this.addrText.isEmpty()) {
            this.addrText = lastAddr;
        }
        if (this.codeText.isEmpty()) {
            this.codeText = lastCode;
        }
        this.refreshInfo();
        this.buildWidgets();
    }

    private void buildWidgets() {
        this.clearWidgets();
        int cx = this.width / 2;

        this.addRenderableWidget(Button.builder(Component.literal("开启共享"), b -> this.startHost())
                .bounds(cx - 152, 82, 96, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("停止共享"), b -> this.stopHost())
                .bounds(cx - 50, 82, 96, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("复制地址"), b -> this.copyAddress())
                .bounds(cx + 52, 82, 96, 20).build());

        this.addrBox = new EditBox(this.font, cx - 152, 108, 150, 20,
                Component.literal("房主地址，如 169.254.1.2:4455"));
        this.addrBox.setMaxLength(120);
        this.addrBox.setValue(this.addrText);
        this.addRenderableWidget(this.addrBox);

        this.codeBox = new EditBox(this.font, cx + 2, 108, 56, 20, Component.literal("配对码"));
        this.codeBox.setMaxLength(6);
        this.codeBox.setValue(this.codeText);
        this.addRenderableWidget(this.codeBox);

        this.addRenderableWidget(Button.builder(Component.literal("检查差异"), b -> this.check())
                .bounds(cx + 62, 108, 88, 20).build());

        int bottom = this.height - 28;
        this.alignButton = Button.builder(
                        Component.literal(this.confirmArmed ? "确认对齐" : "一键对齐"), b -> this.align())
                .bounds(cx - 150, bottom, 96, 20).build();
        this.addRenderableWidget(this.alignButton);
        this.addRenderableWidget(Button.builder(Component.literal("打开日志"), b -> this.openLog())
                .bounds(cx - 48, bottom, 96, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("关闭"), b -> this.onClose())
                .bounds(cx + 54, bottom, 96, 20).build());
    }

    private void refreshInfo() {
        this.infoLines.clear();
        if (this.layout == null) {
            return;
        }
        int jars = countJars(this.layout.modsDir);
        this.infoLines.add("本机启用 " + jars + " 个 mod（.disabled 不计）");

        if (server != null && server.isRunning()) {
            this.infoLines.add("共享中：" + hostAddress + "   配对码 " + hostCode);
        } else {
            this.infoLines.add("共享：未开启");
        }

        int pending = Pending.load(this.layout.pendingFile).size();
        this.infoLines.add("待应用：" + pending + " 项" + (pending > 0 ? "（退出游戏后自动替换）" : ""));

        List<String> ips = NetInfo.ipv4();
        if (ips.isEmpty()) {
            this.infoLines.add("本机地址：没找到可用 IPv4");
        } else {
            int n = Math.min(2, ips.size());
            this.infoLines.add("本机地址：" + String.join(" / ", ips.subList(0, n)));
        }

        try {
            if (Files.isRegularFile(this.layout.resultFile)) {
                String last = Files.readString(this.layout.resultFile, StandardCharsets.UTF_8).trim();
                if (!last.isEmpty()) {
                    this.infoLines.add(last);
                }
            }
        } catch (IOException ignored) {
        }
        while (this.infoLines.size() > 5) {
            this.infoLines.remove(this.infoLines.size() - 1);
        }
    }

    private static int countJars(Path modsDir) {
        if (!Files.isDirectory(modsDir)) {
            return 0;
        }
        try (Stream<Path> s = Files.walk(modsDir, 3)) {
            return (int) s.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .count();
        } catch (IOException e) {
            return 0;
        }
    }

    private void startHost() {
        if (this.busy) {
            return;
        }
        if (server != null && server.isRunning()) {
            this.status = "已经在共享了，端口 " + server.port();
            return;
        }
        this.busy = true;
        this.status = "正在生成清单并计算每个 jar 的 SHA-256…";
        Layout l = this.layout;
        Thread worker = new Thread(() -> {
            try {
                Manifest m = ForgeManifest.buildManifest(l);
                String code = String.format("%06d", ThreadLocalRandom.current().nextInt(0, 1_000_000));
                SyncServer s = new SyncServer(m, l.modsDir, code);
                int port = s.start(DEFAULT_PORT);
                String ip = NetInfo.preferred();
                String address = (ip == null ? "本机IP" : ip) + ":" + port;
                Minecraft.getInstance().execute(() -> {
                    server = s;
                    hostAddress = address;
                    hostCode = code;
                    this.hostManifest = m;
                    this.busy = false;
                    this.status = "共享已开启，把地址和配对码发给对方。";
                    if (ip != null) {
                        this.minecraft.keyboardHandler.setClipboard(address);
                        this.status += "地址已复制。";
                    }
                    this.refreshInfo();
                    this.buildWidgets();
                });
            } catch (Throwable t) {
                Minecraft.getInstance().execute(() -> {
                    this.busy = false;
                    this.status = "开启共享失败：" + shortError(t);
                });
            }
        }, "modsync-host");
        worker.setDaemon(true);
        worker.start();
    }

    private void stopHost() {
        if (server != null) {
            server.close();
            server = null;
            hostAddress = "";
            hostCode = "";
            this.status = "共享已停止。";
            this.refreshInfo();
            this.buildWidgets();
        }
    }

    private void copyAddress() {
        if (server == null || !server.isRunning()) {
            this.status = "还没开启共享。";
            return;
        }
        this.minecraft.keyboardHandler.setClipboard(hostAddress);
        this.status = "已复制地址：" + hostAddress + "（配对码 " + hostCode + "）";
    }

    private void check() {
        if (this.busy || this.layout == null) {
            return;
        }
        this.addrText = this.addrBox == null ? this.addrText : this.addrBox.getValue();
        this.codeText = this.codeBox == null ? this.codeText : this.codeBox.getValue();
        lastAddr = this.addrText;
        lastCode = this.codeText;
        String addr = this.addrText.trim();
        String code = this.codeText.trim();
        if (addr.isEmpty()) {
            this.status = "先填房主地址，例如 169.254.1.2:4455";
            return;
        }
        if (code.length() != 6) {
            this.status = "配对码是 6 位数字，房主面板上会显示。";
            return;
        }
        String host;
        int port;
        try {
            host = Wire.host(addr);
            port = Wire.port(addr, DEFAULT_PORT);
        } catch (IllegalArgumentException e) {
            this.status = e.getMessage();
            return;
        }

        this.busy = true;
        this.status = "正在读取对方清单…";
        Layout l = this.layout;
        Thread worker = new Thread(() -> {
            try {
                List<Entry> local = ForgeManifest.buildLocal(l);
                Manifest remote = SyncClient.fetch(host, port, code, 30000);
                Diff d = Diff.compare(remote, local);
                writeReport(l, remote, d);
                Minecraft.getInstance().execute(() -> {
                    this.hostManifest = remote;
                    this.diff = d;
                    this.checkedHost = host;
                    this.checkedPort = port;
                    this.checkedCode = code;
                    this.confirmArmed = false;
                    this.busy = false;
                    this.status = "比对完成：缺少 " + (d.download.size() - d.replace.size())
                            + "，不同 " + d.replace.size() + "，多余 " + d.extra.size() + "。";
                    this.buildDiffLines();
                    this.buildWidgets();
                });
            } catch (Throwable t) {
                Minecraft.getInstance().execute(() -> {
                    this.busy = false;
                    this.status = "检查失败：" + shortError(t);
                });
            }
        }, "modsync-check");
        worker.setDaemon(true);
        worker.start();
    }

    private void buildDiffLines() {
        this.diffLines.clear();
        if (this.diff == null) {
            return;
        }
        int missing = this.diff.download.size() - this.diff.replace.size();
        this.diffLines.add("缺少 " + missing + "｜内容不同 " + this.diff.replace.size()
                + "｜多余 " + this.diff.extra.size() + "｜一致 " + this.diff.same.size());
        for (Entry e : this.diff.download) {
            if (this.diff.replace.contains(e)) {
                continue;
            }
            this.diffLines.add("缺少：" + e.path);
            if (this.diffLines.size() >= 4) {
                return;
            }
        }
        for (Entry e : this.diff.replace) {
            this.diffLines.add("不同：" + e.path);
            if (this.diffLines.size() >= 4) {
                return;
            }
        }
        for (String p : this.diff.extra) {
            this.diffLines.add("多余：" + p);
            if (this.diffLines.size() >= 4) {
                return;
            }
        }
        if (this.diffLines.isEmpty()) {
            this.diffLines.add("两边启用中的 mod 已经一致，可以直接开房。");
        } else {
            int total = this.diff.download.size() + this.diff.extra.size();
            if (total > 3) {
                this.diffLines.add("……共 " + total + " 项，完整列表见 config/modsync/last-diff.txt");
            }
        }
    }

    private static void writeReport(Layout l, Manifest remote, Diff d) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("对方 MC ").append(remote.mc).append(" / Forge ").append(remote.forge)
                    .append("，清单文件 ").append(remote.files.size()).append(" 个\n");
            sb.append("本机启用 ").append(d.localCount).append(" 个\n");
            sb.append("\n[需要下载]\n");
            for (Entry e : d.download) {
                sb.append(d.replace.contains(e) ? "替换 " : "新增 ").append(e.path).append('\n');
            }
            sb.append("\n[需要移出]\n");
            for (String p : d.extra) {
                sb.append("多出 ").append(p).append('\n');
            }
            sb.append("\n[一致]\n");
            for (String p : d.same) {
                sb.append("一致 ").append(p).append('\n');
            }
            sb.append("\n[跳过/客户端专属]\n");
            for (String p : d.skipped) {
                sb.append("跳过 ").append(p).append('\n');
            }
            Files.writeString(l.configDir.resolve("last-diff.txt"), sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private void align() {
        if (this.busy || this.diff == null || this.layout == null) {
            this.status = "先点“检查差异”。";
            return;
        }
        this.addrText = this.addrBox == null ? this.addrText : this.addrBox.getValue();
        this.codeText = this.codeBox == null ? this.codeText : this.codeBox.getValue();
        lastAddr = this.addrText;
        lastCode = this.codeText;
        if (this.diff.clean()) {
            this.status = "两边已经一致，不需要对齐。";
            return;
        }
        if (!this.confirmArmed) {
            this.confirmArmed = true;
            int missing = this.diff.download.size() - this.diff.replace.size();
            this.status = "再点一次“确认对齐”：将下载 " + missing + " 个、替换 " + this.diff.replace.size()
                    + " 个、移出 " + this.diff.extra.size() + " 个。移出的只备份，不删除。";
            if (this.alignButton != null) {
                this.alignButton.setMessage(Component.literal("确认对齐"));
            }
            return;
        }
        this.confirmArmed = false;
        if (this.alignButton != null) {
            this.alignButton.setMessage(Component.literal("一键对齐"));
        }
        String code = this.codeText.trim();
        String host = this.checkedHost;
        int port = this.checkedPort;
        if (host.isEmpty() || this.checkedCode.length() != 6) {
            this.status = "地址或配对码不完整，请先点“检查差异”。";
            return;
        }
        if (!this.checkedCode.equals(code)) {
            this.status = "配对码改了，请重新点“检查差异”。";
            return;
        }

        this.busy = true;
        Layout l = this.layout;
        Diff d = this.diff;
        Thread worker = new Thread(() -> {
            try {
                int total = d.download.size();
                int done = 0;
                for (Entry e : d.download) {
                    done++;
                    this.status = "下载 " + done + "/" + total + "：" + e.fileName();
                    String stage = Wire.stagingName(e);
                    Path dest = l.stagingDir.resolve(stage);
                    if (Files.isRegularFile(dest) && Files.size(dest) == e.size
                            && Hash.sha256(dest).equalsIgnoreCase(e.sha256)) {
                        continue;
                    }
                    SyncClient.download(this.checkedHost, this.checkedPort, this.checkedCode, e, dest);
                }

                Pending pending = new Pending();
                for (String p : d.extra) {
                    pending.addOut(p);
                }
                for (Entry e : d.replace) {
                    pending.addOut(d.replaceLocal.getOrDefault(Diff.key(e.path), e.path));
                }
                for (Entry e : d.download) {
                    pending.addIn(Wire.stagingName(e), e.path, e.sha256);
                }
                pending.save(l.pendingFile);
                boolean started = startApply(l);

                Minecraft.getInstance().execute(() -> {
                    this.busy = false;
                    this.status = "已下载 " + d.download.size() + " 个，待应用 " + pending.size()
                            + " 项。退出游戏后会自动替换，再启动即可。"
                            + (started ? "" : "（自动器没起来，见 config/modsync/manual-apply.txt）");
                    this.refreshInfo();
                    this.buildWidgets();
                });
            } catch (Throwable t) {
                Minecraft.getInstance().execute(() -> {
                    this.busy = false;
                    this.status = "对齐失败：" + shortError(t);
                });
            }
        }, "modsync-align");
        worker.setDaemon(true);
        worker.start();
    }

    private boolean startApply(Layout l) {
        if (!Files.isRegularFile(l.pendingFile)) {
            return true;
        }
        try {
            if (Files.isRegularFile(l.watcherPidFile)) {
                String s = Files.readString(l.watcherPidFile, StandardCharsets.UTF_8).trim();
                long pid = Long.parseLong(s);
                if (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) {
                    return true;
                }
            }
            String java = javaExe();
            String cp;
            try {
                cp = AgentPack.extract(l.configDir);
            } catch (IOException e) {
                cp = selfClasspath();
            }
            List<String> cmd = new ArrayList<>();
            cmd.add(java);
            cmd.add("-cp");
            cmd.add(cp);
            cmd.add("com.modsync.agent.ApplyAgent");
            cmd.add("--root");
            cmd.add(l.gameDir.toString());
            cmd.add("--pending");
            cmd.add(l.pendingFile.toString());
            cmd.add("--pid");
            cmd.add(Long.toString(ProcessHandle.current().pid()));
            cmd.add("--log");
            cmd.add(l.logFile.toString());
            cmd.add("--pidfile");
            cmd.add(l.watcherPidFile.toString());

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(l.gameDir.toFile());
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(l.logFile.toFile()));
            Process p = pb.start();
            Files.writeString(l.watcherPidFile, Long.toString(p.pid()), StandardCharsets.UTF_8);
            return true;
        } catch (Throwable t) {
            try {
                String java = javaExe();
                String cp = selfClasspath();
                String manual = "退出游戏后手动执行：\n"
                        + "\"" + java + "\" -cp \"" + cp + "\" com.modsync.agent.ApplyAgent"
                        + " --root \"" + l.gameDir + "\" --pending \"" + l.pendingFile + "\"\n";
                Files.writeString(l.configDir.resolve("manual-apply.txt"), manual, StandardCharsets.UTF_8);
            } catch (IOException ignored) {
            }
            return false;
        }
    }

    private static String javaExe() {
        try {
            Optional<String> c = ProcessHandle.current().info().command();
            if (c.isPresent()) {
                Path p = Path.of(c.get());
                if (Files.isRegularFile(p)) {
                    return p.toString();
                }
            }
        } catch (Throwable ignored) {
        }
        String home = System.getProperty("java.home", "");
        for (String n : new String[]{"javaw.exe", "java.exe", "java"}) {
            Path p = Path.of(home, "bin", n);
            if (Files.isRegularFile(p)) {
                return p.toString();
            }
        }
        return "java";
    }

    private static String selfClasspath() {
        try {
            Optional<? extends net.minecraftforge.fml.ModContainer> container =
                    ModList.get().getModContainerById("modsync");
            if (container.isPresent()) {
                Path p = container.get().getModInfo().getOwningFile().getFile().getFilePath();
                if (Files.exists(p)) {
                    return p.toAbsolutePath().toString();
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            return Path.of(ModSyncScreen.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        } catch (Throwable ignored) {
        }
        return System.getProperty("java.class.path", "");
    }

    private void openLog() {
        try {
            Files.createDirectories(this.layout.configDir);
            if (!Files.isRegularFile(this.layout.logFile)) {
                Files.writeString(this.layout.logFile, "", StandardCharsets.UTF_8);
            }
            Util.getPlatform().openFile(this.layout.logFile.toFile());
        } catch (Throwable t) {
            this.status = "打开日志失败：" + shortError(t);
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        int cx = this.width / 2;
        graphics.drawCenteredString(this.font, this.title, cx, 14, 0xFFFFFF);

        int y = 28;
        for (String line : this.infoLines) {
            graphics.drawString(this.font, this.font.plainSubstrByWidth(line, 320), cx - 152, y, 0xD8DEE9);
            y += 12;
        }

        graphics.drawString(this.font, "对方清单 vs 本机（以房主为准）", cx - 152, 134, 0x8FA6C0);
        y = 146;
        for (String line : this.diffLines) {
            graphics.drawString(this.font, this.font.plainSubstrByWidth(line, 320), cx - 152, y, 0xB9C7DA);
            y += 11;
        }

        int sy = this.height - 42;
        graphics.drawString(this.font, this.font.plainSubstrByWidth(this.status, 320), cx - 152, sy,
                this.busy ? 0xFFD479 : 0x9FE2A0);
    }

    private static String shortError(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.isBlank()) {
            m = t.getClass().getSimpleName();
        }
        return m.length() > 90 ? m.substring(0, 90) + "…" : m;
    }
}
