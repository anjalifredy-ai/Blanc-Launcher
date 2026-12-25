package com.blanc.mod.net;

import tech.kwik.core.QuicClientConnection;
import tech.kwik.core.QuicStream;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One relay session: ask the broker for the best relay, open a QUIC connection (ALPN "quiclime"),
 * request a domain on the control stream, then bridge every stream the relay opens to the local server.
 * Reconnects by itself when the relay link drops.
 */
public final class Tunnel implements Runnable {
    private static final String BROKER = "https://broker.e4mc.link/getBestRelay";
    private static final Pattern STR = Pattern.compile("\"(\\w+)\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern NUM = Pattern.compile("\"port\"\\s*:\\s*(\\d+)");

    private final int localPort;
    private final Logger log;
    private final java.util.function.Consumer<String> onDomain;
    private volatile boolean running = true;
    private volatile QuicClientConnection connection;
    private Thread thread;

    public Tunnel(int localPort, Logger log, java.util.function.Consumer<String> onDomain) {
        this.localPort = localPort;
        this.log = log;
        this.onDomain = onDomain;
    }

    public void start() {
        thread = new Thread(this, "blanc-tunnel");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        QuicClientConnection c = connection;
        if (c != null) {
            try { c.close(); } catch (Throwable ignored) { }
        }
        if (thread != null) thread.interrupt();
    }

    @Override
    public void run() {
        int failures = 0;
        while (running) {
            try {
                session();
                failures = 0;
            } catch (Throwable t) {
                failures++;
                log.warning("relay connection failed: " + t);
            }
            if (!running) break;
            long wait = Math.min(30_000L, 2_000L * Math.max(1, failures));
            log.info("reconnecting in " + (wait / 1000) + "s");
            try { Thread.sleep(wait); } catch (InterruptedException e) { return; }
        }
    }

    private void session() throws Exception {
        String body = http(BROKER);
        String host = null;
        for (Matcher m = STR.matcher(body); m.find(); ) {
            if (m.group(1).equals("host")) host = m.group(2);
        }
        Matcher pm = NUM.matcher(body);
        if (host == null || !pm.find()) throw new IOException("unexpected broker answer");
        int port = Integer.parseInt(pm.group(1));
        log.info("using relay " + host + ":" + port);

        QuicClientConnection conn = QuicClientConnection.newBuilder()
                .uri(URI.create("https://" + host + ":" + port))
                .applicationProtocol("quiclime")
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        connection = conn;
        conn.setPeerInitiatedStreamCallback(this::bridge);
        conn.connect();

        QuicStream control = conn.createStream(true);
        OutputStream out = control.getOutputStream();
        sendControl(out, "probe_capabilities");
        sendControl(out, "request_domain_assignment");

        // Keep-alive: the relay drops idle links, so probe every 10 s on the control stream.
        Thread keep = new Thread(() -> {
            try {
                while (running) {
                    Thread.sleep(10_000);
                    sendControl(out, "probe_capabilities");
                }
            } catch (Throwable ignored) { }
        }, "blanc-tunnel-keepalive");
        keep.setDaemon(true);
        keep.start();

        try {
            readControl(control.getInputStream());
        } finally {
            keep.interrupt();
            try { conn.close(); } catch (Throwable ignored) { }
            connection = null;
        }
        throw new IOException("relay closed the connection");
    }

    private void readControl(InputStream in) throws IOException {
        while (running) {
            int size = 0, shift = 0, b;
            do {
                b = in.read();
                if (b < 0) return;
                size |= (b & 0x7F) << shift;
                shift += 7;
                if (shift > 35) throw new IOException("bad frame");
            } while ((b & 0x80) != 0);
            if (size < 0 || size > 65536) throw new IOException("frame too large");
            byte[] buf = new byte[size];
            int off = 0;
            while (off < size) {
                int n = in.read(buf, off, size - off);
                if (n < 0) return;
                off += n;
            }
            String json = new String(buf, StandardCharsets.UTF_8);
            String kind = null, domain = null, message = null;
            for (Matcher m = STR.matcher(json); m.find(); ) {
                switch (m.group(1)) {
                    case "kind": kind = m.group(2); break;
                    case "domain": domain = m.group(2); break;
                    case "message": message = m.group(2); break;
                    default: break;
                }
            }
            if ("domain_assignment_complete".equals(kind) && domain != null) {
                log.info("address: " + domain);
                try { onDomain.accept(domain); } catch (Throwable ignored) { }
            } else if ("request_message_broadcast".equals(kind) && message != null) {
                log.info("relay says: " + message);
            }
        }
    }

    private static void sendControl(OutputStream out, String kind) throws IOException {
        byte[] json = ("{\"kind\":\"" + kind + "\"}").getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream frame = new ByteArrayOutputStream();
        int v = json.length;
        while ((v & 0xFFFFFF80) != 0) {
            frame.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        frame.write(v);
        frame.write(json);
        synchronized (out) {
            out.write(frame.toByteArray());
            out.flush();
        }
    }

    /** A player connected through the relay: this stream carries their raw Minecraft traffic. */
    private void bridge(QuicStream stream) {
        Thread t = new Thread(() -> {
            Socket local = new Socket();
            try {
                local.setTcpNoDelay(true);
                local.connect(new InetSocketAddress("127.0.0.1", localPort), 3000);
                Thread up = new Thread(() -> pump(stream.getInputStream(), local), "blanc-tunnel-up");
                up.setDaemon(true);
                up.start();
                byte[] buf = new byte[16384];
                InputStream in = local.getInputStream();
                OutputStream out = stream.getOutputStream();
                int n;
                while ((n = in.read(buf)) >= 0) {
                    out.write(buf, 0, n);
                    out.flush();
                }
                out.close();
            } catch (IOException ignored) {
            } finally {
                try { local.close(); } catch (IOException ignored) { }
                try { stream.abortReading(0); } catch (Throwable ignored) { }
            }
        }, "blanc-tunnel-down");
        t.setDaemon(true);
        t.start();
    }

    private static void pump(InputStream in, Socket to) {
        byte[] buf = new byte[16384];
        try {
            OutputStream out = to.getOutputStream();
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (IOException ignored) {
        } finally {
            try { to.shutdownOutput(); } catch (IOException ignored) { }
        }
    }

    private static String http(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "BlancLauncher-Tunnel/1.0");
        if (c.getResponseCode() != 200) throw new IOException("broker HTTP " + c.getResponseCode());
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[2048];
            int n;
            while ((n = in.read(b)) >= 0 && bo.size() < 16384) bo.write(b, 0, n);
            return bo.toString("UTF-8");
        }
    }
}
