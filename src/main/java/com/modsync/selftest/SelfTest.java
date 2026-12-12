package com.modsync.selftest;

import com.modsync.core.AgentPack;
import com.modsync.core.Diff;
import com.modsync.core.Entry;
import com.modsync.core.FolderScan;
import com.modsync.core.Hash;
import com.modsync.core.Manifest;
import com.modsync.core.Pending;
import com.modsync.core.SyncClient;
import com.modsync.core.SyncServer;
import com.modsync.core.Wire;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** 不启动游戏，直接验证核心链路：清单 -> 比对 -> 下载 -> 退出后替换。 */
public final class SelfTest {

    private static int checks;

    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory("modsync-selftest-");
        Path hostMods = base.resolve("host").resolve("mods");
        Path clientMods = base.resolve("client").resolve("mods");
        Path staging = base.resolve("client").resolve("modsync-staging");
        Path disabled = base.resolve("client").resolve("mods-disabled-by-modsync");
        Path config = base.resolve("client").resolve("config").resolve("modsync");
        Files.createDirectories(hostMods);
        Files.createDirectories(clientMods);
        Files.createDirectories(staging);
        Files.createDirectories(config);

        Files.writeString(hostMods.resolve("a.jar"), "AAAA-content", StandardCharsets.UTF_8);
        Files.writeString(hostMods.resolve("b.jar"), "BBBB-content-0123456789", StandardCharsets.UTF_8);
        Files.writeString(clientMods.resolve("a.jar"), "AAAA-content", StandardCharsets.UTF_8);
        Files.writeString(clientMods.resolve("c.jar"), "CCCC-extra", StandardCharsets.UTF_8);

        List<Entry> hostEntries = FolderScan.build(hostMods);
        check("房主清单 2 个文件", hostEntries.size() == 2);

        Manifest manifest = new Manifest();
        manifest.files = hostEntries;
        SyncServer server = new SyncServer(manifest, hostMods, "123456");
        int port = server.start(0);
        try {
            Manifest remote = SyncClient.fetch("127.0.0.1", port, "123456", 5000);
            check("客机读到清单 2 个文件", remote.files.size() == 2);
            check("清单能往返编码", remote.files.get(0).path.equals("a.jar"));
        } catch (Exception e) {
            throw new AssertionError("清单读取失败：" + e, e);
        }

        List<Entry> clientEntries = FolderScan.build(clientMods);
        Diff diff = Diff.compare(manifest, clientEntries);
        check("a.jar 判定一致", diff.same.size() == 1 && diff.same.get(0).equals("a.jar"));
        check("b.jar 判定缺少", diff.download.size() == 1 && diff.download.get(0).path.equals("b.jar"));
        check("c.jar 判定多余", diff.extra.size() == 1 && diff.extra.get(0).equals("c.jar"));
        check("没有误判替换", diff.replace.isEmpty());

        String h1 = Hash.sha256("case-old".getBytes(StandardCharsets.UTF_8));
        String h2 = Hash.sha256("case-new".getBytes(StandardCharsets.UTF_8));
        Manifest caseHost = new Manifest();
        caseHost.files = List.of(new Entry("case.jar", 8, h2, false, ""));
        Entry caseLocal = new Entry("CASE.jar", 8, h1, false, "");
        Diff caseDiff = Diff.compare(caseHost, List.of(caseLocal));
        check("大小写路径不同也能定位本机旧文件",
                "CASE.jar".equals(caseDiff.replaceLocal.get("case.jar")) && caseDiff.replace.size() == 1);

        Manifest optionalHost = new Manifest();
        optionalHost.files = List.of(new Entry("clientonly.jar", 4, h1, true, ""));
        check("对方标为客户端专属的文件不下发", Diff.compare(optionalHost, List.of()).download.isEmpty());

        Manifest emptyHost = new Manifest();
        Entry localOptional = new Entry("myclientmod.jar", 4, h1, true, "");
        check("本机标为客户端专属的文件不会被移出", Diff.compare(emptyHost, List.of(localOptional)).extra.isEmpty());

        Entry b = diff.download.get(0);
        Path stageFile = staging.resolve(Wire.stagingName(b));        SyncClient.download("127.0.0.1", port, "123456", b, stageFile);
        check("下载内容一致", Files.readString(stageFile, StandardCharsets.UTF_8).equals("BBBB-content-0123456789"));
        check("下载 SHA-256 一致", Hash.sha256(stageFile).equalsIgnoreCase(b.sha256));
        server.close();

        Pending pending = new Pending();
        pending.addOut("c.jar");
        pending.addIn(Wire.stagingName(b), "b.jar", b.sha256);
        Path pendingFile = config.resolve("pending.tsv");
        pending.save(pendingFile);
        check("待应用队列 2 项", pending.size() == 2 && Files.isRegularFile(pendingFile));

        String java = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();
        String cp = Path.of(SelfTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        String agentCp = AgentPack.extract(config);
        check("应用器类已抽到 config 下", Files.isRegularFile(
                Path.of(agentCp, "com", "modsync", "agent", "ApplyAgent.class")));
        Path log = config.resolve("apply.log");

        Process sleeper = new ProcessBuilder(java, "-cp", cp, "com.modsync.selftest.Sleeper", "2200").start();
        Process agent = new ProcessBuilder(java, "-cp", agentCp, "com.modsync.agent.ApplyAgent",
                "--root", base.resolve("client").toString(),
                "--pending", pendingFile.toString(),
                "--pid", Long.toString(sleeper.pid()),
                "--log", log.toString(),
                "--pidfile", config.resolve("watcher.pid").toString())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()))
                .start();

        check("应用器在游戏退出前不提前动手", agent.isAlive() || sleeper.isAlive());
        boolean done = agent.waitFor(20, TimeUnit.SECONDS);
        sleeper.waitFor(20, TimeUnit.SECONDS);
        check("应用器按时退出", done);
        check("b.jar 已进入 mods", Files.isRegularFile(clientMods.resolve("b.jar"))
                && Files.readString(clientMods.resolve("b.jar"), StandardCharsets.UTF_8).equals("BBBB-content-0123456789"));
        check("c.jar 已移出 mods", !Files.exists(clientMods.resolve("c.jar")));
        check("c.jar 在禁用目录", Files.isRegularFile(disabled.resolve("c.jar")));
        check("pending 已清空", !Files.exists(pendingFile));
        check("结果文件已写", Files.isRegularFile(config.resolve("apply-result.txt")));

        System.out.println("[PASS] " + checks + " 项检查全部通过");
        System.out.println("[证据目录] " + base);
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            throw new AssertionError("检查失败：" + name);
        }
        System.out.println("[ok] " + name);
    }
}
