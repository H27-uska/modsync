package com.modsync.core;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class SyncClient {

    private SyncClient() {
    }

    public static Manifest fetch(String host, int port, String code, int timeoutMs) throws IOException {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 8000);
            s.setSoTimeout(timeoutMs);
            s.setTcpNoDelay(true);
            OutputStream out = s.getOutputStream();
            out.write(("MODSYNC1 " + code + " MANIFEST\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();

            InputStream in = s.getInputStream();
            String line = Wire.readLine(in, 300);
            if (line == null) {
                throw new IOException("对方没有响应");
            }
            if (line.startsWith("ERR ")) {
                throw new IOException(errText(line.substring(4).trim()));
            }
            String[] p = line.split(" ");
            if (p.length < 2 || !"OK".equals(p[0])) {
                throw new IOException("清单响应格式错误：" + line);
            }
            int len = Integer.parseInt(p[1]);
            if (len < 0 || len > 16 * 1024 * 1024) {
                throw new IOException("清单过大：" + len);
            }
            byte[] body = in.readNBytes(len);
            if (body.length != len) {
                throw new IOException("清单没读完");
            }
            return Manifest.parse(new String(body, StandardCharsets.UTF_8));
        }
    }

    public static void download(String host, int port, String code, Entry entry, Path dest) throws IOException {
        Files.createDirectories(dest.getParent());
        Path tmp = dest.resolveSibling(dest.getFileName() + ".part");
        Files.deleteIfExists(tmp);

        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 8000);
            s.setSoTimeout(20000);
            s.setTcpNoDelay(true);
            OutputStream out = s.getOutputStream();
            out.write(("MODSYNC1 " + code + " GET " + entry.sha256 + "\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();

            InputStream in = s.getInputStream();
            String line = Wire.readLine(in, 300);
            if (line == null) {
                throw new IOException("对方没有响应");
            }
            if (line.startsWith("ERR ")) {
                throw new IOException(errText(line.substring(4).trim()));
            }
            String[] p = line.split(" ");
            if (p.length < 3 || !"OK".equals(p[0])) {
                throw new IOException("文件响应格式错误：" + line);
            }
            long size = Long.parseLong(p[1]);
            String sha = p[2];
            if (size != entry.size) {
                throw new IOException("文件大小对不上：清单 " + entry.size + "，对方 " + size);
            }
            s.setSoTimeout(120000);
            try (OutputStream fo = new BufferedOutputStream(Files.newOutputStream(tmp), 64 * 1024)) {
                byte[] buf = new byte[32 * 1024];
                long left = size;
                while (left > 0) {
                    int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                    if (n < 0) {
                        throw new IOException("下载中断，还剩 " + left + " 字节");
                    }
                    fo.write(buf, 0, n);
                    left -= n;
                }
            }
            if (Files.size(tmp) != size) {
                throw new IOException("下载后大小不对");
            }
            if (!Hash.sha256(tmp).equalsIgnoreCase(sha)) {
                throw new IOException("SHA-256 校验失败，文件可能损坏");
            }
            try {
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailed) {
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static String errText(String code) {
        switch (code) {
            case "BADCODE":
                return "配对码不对";
            case "NOFILE":
                return "对方没有这个文件";
            case "BADREQ":
                return "请求被对方拒绝";
            default:
                return code;
        }
    }
}
