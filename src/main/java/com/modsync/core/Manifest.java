package com.modsync.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 纯文本清单协议，避免依赖 JSON 库，方便脱离游戏做自测。
 *
 * MODSYNC-MANIFEST 1
 * MC &lt;base64&gt;
 * FORGE &lt;base64&gt;
 * GEN &lt;millis&gt;
 * F &lt;base64(path)&gt; &lt;size&gt; &lt;sha256&gt; &lt;0|1&gt; &lt;base64(mods)&gt;
 * END
 */
public final class Manifest {

    public int protocol = 1;
    public String mc = "?";
    public String forge = "?";
    public long generated;
    public List<Entry> files = new ArrayList<>();

    public String toText() {
        StringBuilder sb = new StringBuilder(256 + files.size() * 96);
        sb.append("MODSYNC-MANIFEST ").append(protocol).append('\n');
        sb.append("MC ").append(b64(mc)).append('\n');
        sb.append("FORGE ").append(b64(forge)).append('\n');
        sb.append("GEN ").append(generated).append('\n');
        for (Entry e : files) {
            sb.append("F ")
                    .append(b64(e.path)).append(' ')
                    .append(e.size).append(' ')
                    .append(e.sha256).append(' ')
                    .append(e.optional ? '1' : '0').append(' ')
                    .append(b64(e.mods)).append('\n');
        }
        sb.append("END\n");
        return sb.toString();
    }

    public static Manifest parse(String text) throws IOException {
        String[] lines = text.split("\n", -1);
        if (lines.length == 0 || !lines[0].startsWith("MODSYNC-MANIFEST ")) {
            throw new IOException("不是 modsync 清单");
        }
        Manifest m = new Manifest();
        m.protocol = Integer.parseInt(lines[0].substring("MODSYNC-MANIFEST ".length()).trim());
        boolean ended = false;
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) {
                continue;
            }
            if (line.equals("END")) {
                ended = true;
                break;
            }
            if (line.startsWith("MC ")) {
                m.mc = b64d(line.substring(3));
            } else if (line.startsWith("FORGE ")) {
                m.forge = b64d(line.substring(6));
            } else if (line.startsWith("GEN ")) {
                m.generated = Long.parseLong(line.substring(4).trim());
            } else if (line.startsWith("F ")) {
                String[] p = line.split(" ");
                if (p.length < 6) {
                    throw new IOException("清单行格式错误：" + line);
                }
                Entry e = new Entry();
                e.path = b64d(p[1]);
                e.size = Long.parseLong(p[2]);
                e.sha256 = p[3];
                e.optional = "1".equals(p[4]) || "true".equalsIgnoreCase(p[4]);
                e.mods = b64d(p[5]);
                m.files.add(e);
            }
        }
        if (!ended) {
            throw new IOException("清单不完整（缺少 END）");
        }
        return m;
    }

    public static String b64(String s) {
        if (s == null || s.isEmpty()) {
            return "-";
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    public static String b64d(String s) {
        if (s == null || s.isEmpty() || s.equals("-")) {
            return "";
        }
        return new String(Base64.getUrlDecoder().decode(s), StandardCharsets.UTF_8);
    }
}
