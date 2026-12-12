package com.modsync.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** 纯 JDK 的目录扫描，用于自测和“不依赖 Forge 元数据”的兜底清单。 */
public final class FolderScan {

    private FolderScan() {
    }

    public static List<Entry> build(Path modsDir) throws IOException {
        List<Entry> out = new ArrayList<>();
        if (!Files.isDirectory(modsDir)) {
            return out;
        }
        try (Stream<Path> walk = Files.walk(modsDir, 3)) {
            List<Path> jars = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .toList();
            for (Path p : jars) {
                String rel = modsDir.relativize(p).toString().replace('\\', '/');
                out.add(new Entry(rel, Files.size(p), Hash.sha256(p), false, ""));
            }
        }
        out.sort(Comparator.comparing(e -> e.path.toLowerCase(Locale.ROOT)));
        return out;
    }
}
