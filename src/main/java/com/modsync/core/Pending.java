package com.modsync.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 退出游戏后要执行的文件操作队列。格式为 TSV，纯文本，方便排查：
 * OUT &lt;mods 内相对路径&gt;
 * IN  &lt;暂存文件名&gt; &lt;mods 内相对路径&gt; &lt;sha256&gt;
 */
public final class Pending {

    public static final String HEADER = "#modsync-pending-v1";

    public final List<Op> ops = new ArrayList<>();

    public static final class Op {
        public String type = "";
        public String a = "";
        public String b = "";
        public String sha = "";

        public Op() {
        }

        public Op(String type, String a, String b, String sha) {
            this.type = type;
            this.a = a;
            this.b = b;
            this.sha = sha;
        }
    }

    public boolean isEmpty() {
        return ops.isEmpty();
    }

    public int size() {
        return ops.size();
    }

    public void addOut(String modsRelativePath) {
        add(new Op("OUT", clean(modsRelativePath), "", ""));
    }

    public void addIn(String stagingFileName, String modsRelativePath, String sha256) {
        add(new Op("IN", clean(stagingFileName), clean(modsRelativePath), sha256 == null ? "" : sha256));
    }

    private void add(Op op) {
        for (Op existing : ops) {
            if (existing.type.equals(op.type) && existing.a.equals(op.a) && existing.b.equals(op.b)) {
                if (!op.sha.isEmpty()) {
                    existing.sha = op.sha;
                }
                return;
            }
        }
        ops.add(op);
    }

    private static String clean(String s) {
        String v = s == null ? "" : s.replace('\\', '/');
        if (v.contains("\t") || v.contains("\n") || v.contains("\r")) {
            throw new IllegalArgumentException("路径里不能有制表符或换行：" + v);
        }
        return v;
    }

    public static Pending load(Path file) {
        Pending p = new Pending();
        if (!Files.isRegularFile(file)) {
            return p;
        }
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (String line : lines) {
                if (line == null || line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] f = line.split("\t", -1);
                if (f.length >= 2 && ("OUT".equals(f[0]) || "IN".equals(f[0]))) {
                    Op op = new Op(f[0], f[1], f.length > 2 ? f[2] : "", f.length > 3 ? f[3] : "");
                    p.ops.add(op);
                }
            }
        } catch (IOException ignored) {
            // 读不出来按空队列处理，下一次重新生成
        }
        return p;
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        if (ops.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(HEADER).append('\n');
        for (Op op : ops) {
            sb.append(op.type).append('\t').append(op.a).append('\t').append(op.b);
            if (!op.sha.isEmpty()) {
                sb.append('\t').append(op.sha);
            }
            sb.append('\n');
        }
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }

    /** 仅用于去重检查：同一目标是否已有操作。 */
    public boolean hasPath(String modsRelativePath) {
        String key = clean(modsRelativePath);
        for (Op op : ops) {
            if (op.a.equals(key) || op.b.equals(key)) {
                return true;
            }
        }
        return false;
    }

    public Set<String> outPaths() {
        Set<String> out = new LinkedHashSet<>();
        for (Op op : ops) {
            if ("OUT".equals(op.type)) {
                out.add(op.a);
            }
        }
        return out;
    }
}
