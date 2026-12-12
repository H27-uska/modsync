package com.modsync.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * 房主侧的极小文件服务。不是 HTTP，只有两条指令：
 * MODSYNC1 &lt;配对码&gt; MANIFEST
 * MODSYNC1 &lt;配对码&gt; GET &lt;sha256&gt;
 */
public final class SyncServer implements AutoCloseable {

    private final Manifest manifest;
    private final Path modsDir;
    private final String code;
    private final Map<String, Entry> byHash = new HashMap<>();

    private ServerSocket socket;
    private Thread thread;
    private volatile boolean running;
    private int port;

    public SyncServer(Manifest manifest, Path modsDir, String code) {
        this.manifest = manifest;
        this.modsDir = modsDir.toAbsolutePath().normalize();
        this.code = code;
        for (Entry e : manifest.files) {
            byHash.put(e.sha256.toLowerCase(), e);
        }
    }

    public int start(int preferredPort) throws IOException {
        IOException last = null;
        for (int i = 0; i < 10; i++) {
            int candidate = preferredPort + i;
            try {
                ServerSocket s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress("0.0.0.0", candidate), 20);
                this.socket = s;
                this.port = s.getLocalPort();
                break;
            } catch (IOException e) {
                last = e;
            }
        }
        if (this.socket == null) {
            throw last == null ? new IOException("没有可用端口") : last;
        }
        this.running = true;
        this.thread = new Thread(this::loop, "modsync-server");
        this.thread.setDaemon(true);
        this.thread.start();
        System.out.println("[modsync] 共享已开启，端口 " + this.port + "，配对码 " + this.code);
        return this.port;
    }

    public int port() {
        return port;
    }

    public String code() {
        return code;
    }

    public boolean isRunning() {
        return running;
    }

    private void loop() {
        while (running) {
            try (Socket s = socket.accept()) {
                handle(s);
            } catch (IOException e) {
                if (running) {
                    System.out.println("[modsync] 连接异常：" + e.getMessage());
                }
            }
        }
    }

    private void handle(Socket s) throws IOException {
        s.setSoTimeout(20000);
        s.setTcpNoDelay(true);
        InputStream in = s.getInputStream();
        OutputStream out = s.getOutputStream();

        String line = Wire.readLine(in, 300);
        if (line == null) {
            return;
        }
        String[] p = line.trim().split(" ");
        if (p.length < 3 || !"MODSYNC1".equals(p[0])) {
            err(out, "BADREQ");
            return;
        }
        if (!code.equals(p[1])) {
            err(out, "BADCODE");
            return;
        }
        if (p.length >= 3 && "MANIFEST".equals(p[2])) {
            byte[] body = manifest.toText().getBytes(StandardCharsets.UTF_8);
            out.write(("OK " + body.length + "\n").getBytes(StandardCharsets.US_ASCII));
            out.write(body);
            out.flush();
            return;
        }
        if (p.length >= 4 && "GET".equals(p[2])) {
            Entry e = byHash.get(p[3].toLowerCase());
            if (e == null) {
                err(out, "NOFILE");
                return;
            }
            Path file = modsDir.resolve(e.path).normalize();
            if (!file.startsWith(modsDir) || !Files.isRegularFile(file)) {
                err(out, "NOFILE");
                return;
            }
            out.write(("OK " + e.size + " " + e.sha256 + "\n").getBytes(StandardCharsets.US_ASCII));
            Files.copy(file, out);
            out.flush();
            return;
        }
        err(out, "BADREQ");
    }

    private static void err(OutputStream out, String code) throws IOException {
        out.write(("ERR " + code + "\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    @Override
    public void close() {
        running = false;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
        if (thread != null) {
            thread.interrupt();
        }
        System.out.println("[modsync] 共享已停止");
    }
}
