package com.modsync.mod;

import com.modsync.core.Entry;
import com.modsync.core.Hash;
import com.modsync.core.Layout;
import com.modsync.core.Manifest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;

/** 从 Forge 已加载的 mod 列表生成清单；只包含 mods 目录里的真实 jar。 */
public final class ForgeManifest {

    private static final String CLIENT_SIDE_ONLY_PROP = "__FORGE_clientSideOnly";

    private ForgeManifest() {
    }

    public static Manifest buildManifest(Layout layout) throws IOException {
        Manifest m = new Manifest();
        m.mc = versionOf("minecraft");
        m.forge = versionOf("forge");
        m.generated = System.currentTimeMillis();
        m.files = buildLocal(layout);
        return m;
    }

    public static List<Entry> buildLocal(Layout layout) throws IOException {
        Path modsDir = layout.modsDir.toAbsolutePath().normalize();
        Set<String> keep = loadKeep(layout);

        Map<Path, List<IModInfo>> byFile = new LinkedHashMap<>();
        for (IModInfo info : ModList.get().getMods()) {
            if ("modsync".equals(info.getModId())) {
                continue;
            }
            Path file;
            try {
                file = info.getOwningFile().getFile().getFilePath().toAbsolutePath().normalize();
            } catch (Throwable t) {
                continue;
            }
            if (!file.startsWith(modsDir) || !Files.isRegularFile(file)) {
                continue;
            }
            if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                continue;
            }
            byFile.computeIfAbsent(file, k -> new ArrayList<>()).add(info);
        }

        List<Entry> out = new ArrayList<>();
        for (Map.Entry<Path, List<IModInfo>> en : byFile.entrySet()) {
            Path file = en.getKey();
            List<IModInfo> infos = en.getValue();
            Entry e = new Entry();
            e.path = modsDir.relativize(file).toString().replace('\\', '/');
            e.size = Files.size(file);
            e.sha256 = Hash.sha256(file);

            boolean fileClientOnly = false;
            try {
                Map<String, Object> props = infos.get(0).getOwningFile().getFileProperties();
                fileClientOnly = props != null && Boolean.TRUE.equals(props.get(CLIENT_SIDE_ONLY_PROP));
            } catch (Throwable ignored) {
            }

            List<String> names = new ArrayList<>();
            boolean allOptional = true;
            for (IModInfo info : infos) {
                boolean clientOnly = fileClientOnly || displayIgnore(info);
                e.modRefs.add(new Entry.ModRef(info.getModId(), info.getVersion().toString(), clientOnly));
                names.add(info.getModId() + "@" + info.getVersion());
                if (!clientOnly) {
                    allOptional = false;
                }
            }
            if (e.modRefs.isEmpty()) {
                continue;
            }
            e.mods = String.join(", ", names);
            e.optional = allOptional || inKeep(keep, e);
            out.add(e);
        }

        out.sort(Comparator.comparing(x -> x.path.toLowerCase(Locale.ROOT)));
        return out;
    }

    private static Set<String> loadKeep(Layout layout) {
        Set<String> keep = new LinkedHashSet<>();
        try {
            layout.ensureKeep();
            for (String line : Files.readAllLines(layout.keepFile, StandardCharsets.UTF_8)) {
                String v = line.trim();
                if (!v.isEmpty() && !v.startsWith("#")) {
                    keep.add(v.toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException ignored) {
        }
        return keep;
    }

    private static boolean inKeep(Set<String> keep, Entry e) {
        if (keep.isEmpty()) {
            return false;
        }
        if (keep.contains(e.fileName().toLowerCase(Locale.ROOT))) {
            return true;
        }
        for (Entry.ModRef r : e.modRefs) {
            if (keep.contains(r.id.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /** mods.toml 里明确声明完全忽略的，才当作客户端专属；IGNORE_SERVER_VERSION 只是不校验版本，不算。 */
    private static boolean displayIgnore(IModInfo info) {
        try {
            Optional<String> value = info.getConfig().getConfigElement("displayTest");
            String v = value.orElse("").trim().toUpperCase(Locale.ROOT);
            return "IGNORE_ALL".equals(v) || "NONE".equals(v);
        } catch (Throwable t) {
            return false;
        }
    }

    private static String versionOf(String modId) {
        try {
            Optional<? extends net.minecraftforge.fml.ModContainer> c = ModList.get().getModContainerById(modId);
            if (c.isPresent()) {
                return c.get().getModInfo().getVersion().toString();
            }
        } catch (Throwable ignored) {
        }
        return "?";
    }
}
