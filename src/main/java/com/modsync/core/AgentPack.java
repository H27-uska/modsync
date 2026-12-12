package com.modsync.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 把 ApplyAgent 和它依赖的 Hash 类从 mod jar 里复制到 config/modsync/agent-classes。
 * 这样即使游戏进程还占着 mod jar，应用器也能作为一个独立的小 classpath 启动。
 */
public final class AgentPack {

    private static final String[] RESOURCES = {
            "com/modsync/agent/ApplyAgent.class",
            "com/modsync/agent/ApplyAgent$Result.class",
            "com/modsync/core/Hash.class"
    };

    private AgentPack() {
    }

    public static String extract(Path configDir) throws IOException {
        Path dir = configDir.resolve("agent-classes");
        Files.createDirectories(dir);
        for (String r : RESOURCES) {
            Path out = dir.resolve(r);
            Files.createDirectories(out.getParent());
            try (InputStream in = AgentPack.class.getResourceAsStream("/" + r)) {
                if (in == null) {
                    throw new IOException("缺少内置类 " + r);
                }
                Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        return dir.toString();
    }
}
