package com.modsync.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 纯逻辑差异比较：以房主清单为准，计算要下载什么、要移走什么。 */
public final class Diff {

    /** 需要下载的文件；其中已存在同名但内容不同的，也在 replace 里。 */
    public final List<Entry> download = new ArrayList<>();
    public final List<Entry> replace = new ArrayList<>();
    /** host 清单里的 key -> 本机真实路径（处理大小写/分隔符差异，移出时用本机路径）。 */
    public final Map<String, String> replaceLocal = new HashMap<>();
    /** 本机有、房主没有，且不是客户端专属的，需要移到禁用目录。 */
    public final List<String> extra = new ArrayList<>();
    public final List<String> same = new ArrayList<>();
    /** 客户端专属/本机保留，双方都不动。 */
    public final List<String> skipped = new ArrayList<>();
    public int localCount;

    public static Diff compare(Manifest host, List<Entry> local) {
        Diff d = new Diff();
        d.localCount = local.size();

        Map<String, Entry> localMap = new HashMap<>();
        for (Entry e : local) {
            localMap.put(key(e.path), e);
        }

        Set<String> hostKeys = new HashSet<>();
        for (Entry h : host.files) {
            if (h.path == null || h.path.isEmpty()) {
                continue;
            }
            hostKeys.add(key(h.path));
            if (h.optional) {
                d.skipped.add(h.path);
                continue;
            }
            Entry l = localMap.get(key(h.path));
            if (l == null) {
                d.download.add(h);
            } else if (l.size == h.size && l.sha256.equalsIgnoreCase(h.sha256)) {
                d.same.add(h.path);
            } else {
                d.download.add(h);
                d.replace.add(h);
                d.replaceLocal.put(key(h.path), l.path);
            }
        }

        for (Entry l : local) {
            if (hostKeys.contains(key(l.path))) {
                continue;
            }
            if (l.optional) {
                d.skipped.add(l.path);
            } else {
                d.extra.add(l.path);
            }
        }
        return d;
    }

    public boolean clean() {
        return download.isEmpty() && extra.isEmpty();
    }

    public static String key(String path) {
        return path.replace('\\', '/').toLowerCase(Locale.ROOT);
    }
}
