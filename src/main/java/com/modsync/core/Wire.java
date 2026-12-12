package com.modsync.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public final class Wire {

    private Wire() {
    }

    /** 逐字节读一行，避免和后面的二进制数据抢缓冲区。 */
    public static String readLine(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                break;
            }
            if (c != '\r') {
                out.write(c);
            }
            if (out.size() > maxBytes) {
                throw new IOException("协议行过长");
            }
        }
        if (c == -1 && out.size() == 0) {
            return null;
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    public static int port(String text, int defaultPort) {
        if (text == null || text.isBlank() || !text.contains(":")) {
            return defaultPort;
        }
        String p = text.substring(text.lastIndexOf(':') + 1).trim();
        try {
            int port = Integer.parseInt(p);
            if (port < 1 || port > 65535) {
                throw new IllegalArgumentException("端口超出范围：" + port);
            }
            return port;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("端口不是数字：" + p);
        }
    }

    public static String host(String text) {
        if (text == null) {
            return "";
        }
        String s = text.trim();
        int idx = s.lastIndexOf(':');
        if (idx > 0 && !s.startsWith("[")) {
            s = s.substring(0, idx);
        }
        if (s.startsWith("[") && s.endsWith("]")) {
            s = s.substring(1, s.length() - 1);
        }
        return s.trim();
    }

    public static String safeFileName(String name) {
        String s = name == null ? "mod.jar" : name;
        s = s.replaceAll("[\\\\/:*?\"<>|\\s]", "_");
        if (s.length() > 100) {
            s = s.substring(0, 100);
        }
        return s.isEmpty() ? "mod.jar" : s;
    }

    public static String stagingName(Entry e) {
        String base = safeFileName(Path.of(e.path).getFileName().toString());
        String prefix = e.sha256.length() >= 12 ? e.sha256.substring(0, 12) : e.sha256;
        return prefix + "-" + base;
    }
}
