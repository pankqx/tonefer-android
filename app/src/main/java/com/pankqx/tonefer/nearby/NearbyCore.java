package com.pankqx.tonefer.nearby;

import com.pankqx.tonefer.crypto.SecretBox;
import com.pankqx.tonefer.crypto.X25519;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

/**
 * App to app: finds other Tonefer apps on the same Wi‑Fi or hotspot, connects to one after its
 * owner accepts, and sends notes and files straight to it. Both sides run this same class.
 *
 * <p>Plain Java with no Android in it, so two copies can be tested against each other on a
 * computer. {@link Nearby} is the Android side. The wire format is in docs/NEARBY.md.
 */
public final class NearbyCore {
    public static final int PORT = 8766;
    public static final int LAPTOP_PORT = 8765;
    public static final int BEACON_PORT = 8767;
    public static final int MAX_TEXT = 100_000;
    /** Both asked at the same moment: the other phone's question is the one that counts. */
    public static final String CROSSED = "crossed";
    private static final int MAX_PEERS = 60;
    static final int FRAME = 1024 * 1024;
    private static final int MAX_BODY = 1024 * 1024;
    private static final SecureRandom RANDOM = new SecureRandom();

    // ------------------------------------------------------------------ what the app sees

    /** Another Tonefer on this network right now. */
    public static final class Peer {
        public final String id;
        public volatile String name, kind, host;
        public volatile int port;
        volatile long last;

        Peer(String id) { this.id = id; }

        void touch() { last = System.currentTimeMillis(); }

        public boolean isLaptop() { return "laptop".equals(kind); }
    }

    /** One file to send. {@link #open} may be called again to resume. */
    public interface Source { InputStream open() throws IOException; }

    public static final class FileOut {
        final String name, mime, path;
        final long size;
        final Source source;

        /** @param path folder path including the name, or "" for a single file. @param size -1 if unknown. */
        public FileOut(String name, String mime, String path, long size, Source source) {
            this.name = name; this.mime = mime; this.path = path == null ? "" : path; this.size = size; this.source = source;
        }
    }

    /** Where a received file goes. Kept open across reconnects so a transfer resumes. */
    public interface Sink {
        OutputStream at(long offset) throws IOException;
        /** Makes the file visible and returns where it is. */
        String finish() throws IOException;
        void abort();
    }

    public interface Listener {
        void onPeers();
        /** Someone wants to connect. Answer with {@link #answer}. The same code shows on their screen. */
        void onRequest(String id, String name, String code);
        void onRequestGone(String id);
        /** Saves this person and the key shared with them. */
        void onContact(String id, String name, byte[] key);
        byte[] keyOf(String id);
        /** True if this message or batch is already in the history (a repeat). */
        boolean knows(String id, String messageId);
        void onText(String id, String messageId, String text);
        /** Returns false to refuse (not enough space). */
        boolean onBatch(String id, String batch, String label, int count, long total);
        Sink open(String id, String batch, int index, String name, String mime, String path, long size) throws IOException;
        void onProgress(String id, String batch, long bytes);
        void onFile(String id, String batch, int index, String name, String mime, long size, String where);
        void onBatchEnd(String id, String batch, boolean complete);
    }

    /** Makes sockets that use the right network (Android may prefer mobile data otherwise). */
    public interface Net {
        Socket socket(String host) throws IOException;
        void bind(DatagramSocket s, InetAddress local) throws IOException;
    }

    public static final class Refused extends IOException {
        public Refused(String m) { super(m); }
    }

    // ------------------------------------------------------------------ state

    private final String myId;
    private volatile String myName;
    private final Listener listener;
    private final Net net;
    private final int wantedPort, beaconPort;
    private volatile int port;
    private volatile boolean running, visible = true;
    private ServerSocket server;
    private DatagramSocket beacon;
    private ExecutorService pool;
    private final Map<String, Peer> peers = new ConcurrentHashMap<>();
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final Map<String, Long> muted = new ConcurrentHashMap<>();
    private final Map<String, Incoming> incoming = new ConcurrentHashMap<>();
    /** Guards the moment two phones ask each other at once. */
    private final Object meeting = new Object();
    private String askingId;
    private final Set<String> cancelled = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private static final class Pending {
        String id, name, code;
        byte[] commit, secret, pub, nonce, key;
        volatile String state = "wait";
        volatile long seen = System.currentTimeMillis();
    }

    private static final class Incoming {
        final String from, batch;
        final int count;
        final Map<Integer, Part> parts = new ConcurrentHashMap<>();
        final Set<Integer> done = Collections.newSetFromMap(new ConcurrentHashMap<>());
        volatile long finished;     // bytes of files already complete
        volatile long lastReport;
        volatile boolean over;
        volatile long touched = System.currentTimeMillis();

        Incoming(String from, String batch, int count) { this.from = from; this.batch = batch; this.count = count; }
    }

    private static final class Part {
        Sink sink;
        long have;
    }

    public NearbyCore(String id, String name, Listener listener, Net net) { this(id, name, listener, net, PORT, BEACON_PORT); }

    public NearbyCore(String id, String name, Listener listener, Net net, int port, int beaconPort) {
        this.myId = id; this.myName = name; this.listener = listener; this.net = net;
        this.wantedPort = port; this.beaconPort = beaconPort;
    }

    public void setName(String n) { myName = n; }

    public int port() { return port; }

    public boolean isRunning() { return running; }

    // ------------------------------------------------------------------ start and stop

    public synchronized void start() throws IOException {
        if (running) return;
        IOException last = null;
        for (int p = wantedPort; p < wantedPort + 8 && server == null; p++) {
            ServerSocket s = new ServerSocket();
            try {
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(p), 64);
                server = s;
                port = p;
            } catch (IOException e) { last = e; s.close(); }
        }
        if (server == null) throw last;
        running = true;
        pool = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "nearby"); t.setDaemon(true); return t; });
        final ServerSocket s = server;
        pool.execute(() -> accept(s));
        try {
            beacon = new DatagramSocket(null);
            beacon.setReuseAddress(true);
            beacon.setBroadcast(true);
            beacon.bind(new InetSocketAddress(beaconPort));
            final DatagramSocket b = beacon;
            pool.execute(() -> hear(b));
        } catch (IOException e) { beacon = null; }   // the network scan still finds people
        pool.execute(this::look);
    }

    public synchronized void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        if (beacon != null) beacon.close();
        server = null;
        beacon = null;
        if (pool != null) pool.shutdownNow();
        peers.clear();
        for (Incoming in : incoming.values()) end(in, false);
        listener.onPeers();
    }

    /** While false, this phone neither announces itself nor answers "who's there?". */
    public void setVisible(boolean v) { visible = v; }

    // ------------------------------------------------------------------ finding people

    public List<Peer> peers() {
        List<Peer> out = new ArrayList<>(peers.values());
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    public Peer peer(String id) { return peers.get(id); }

    private J me() {
        return new J().put("t", "tonefer").put("v", 1).put("id", myId).put("name", myName).put("kind", "phone").put("port", port);
    }

    private void saw(J o, String host) {
        String id = o.optString("id");
        if (!o.optString("t").equals("tonefer") || !id.matches("[0-9a-f]{8,32}") || id.equals(myId)) return;
        int p = o.optInt("port");
        if (p < 1 || p > 65535) return;
        String name = clean(o.optString("name"));
        if (peers.size() >= MAX_PEERS && !peers.containsKey(id)) return;   // someone is making up names
        boolean[] changed = {false};
        Peer peer = peers.computeIfAbsent(id, k -> { changed[0] = true; return new Peer(k); });
        if (!name.equals(peer.name)) changed[0] = true;
        peer.name = name;
        peer.kind = o.optString("kind", "phone");
        peer.host = host;
        peer.port = p;
        peer.last = System.currentTimeMillis();
        if (changed[0]) listener.onPeers();
    }

    static String clean(String name) {
        String n = name.replaceAll("[\\p{Cntrl}\\p{Cf}]", "").trim();
        if (n.isEmpty()) n = "Someone";
        return n.length() > 40 ? n.substring(0, 40) : n;
    }

    private void hear(DatagramSocket s) {
        byte[] buf = new byte[1024];
        while (running && !s.isClosed()) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                s.receive(p);
                saw(new J(new String(buf, 0, p.getLength(), StandardCharsets.UTF_8)), p.getAddress().getHostAddress());
            } catch (IOException e) {
                if (s.isClosed()) return;
                pause(200);
            } catch (RuntimeException ignored) { }   // not ours
        }
    }

    /** Announces this phone, checks who is still here, and scans when announcements don't get through. */
    private void look() {
        long nextScan = 0;
        while (running) {
            List<InterfaceAddress> nets = networks();
            if (visible) shout(nets);
            long now = System.currentTimeMillis();
            for (Peer p : peers.values()) {
                if (now - p.last > 14_000) { if (peers.remove(p.id) != null) listener.onPeers(); }
                else if (now - p.last > 4_000) pool.execute(() -> who(p.host, p.port, 2_500));
            }
            for (Pending q : pending.values()) {
                if (now - q.seen > 6_000 && pending.remove(q.id, q)) listener.onRequestGone(q.id);
            }
            for (Incoming in : incoming.values()) if (now - in.touched > 6 * 60_000) end(in, false);
            if (now >= nextScan) {
                // Some hotspots drop broadcasts between phones, so also knock on every address.
                scan(nets);
                nextScan = System.currentTimeMillis() + (peers.isEmpty() ? 6_000 : 30_000);
            }
            pause(2_000);
        }
    }

    private static List<InterfaceAddress> networks() {
        List<InterfaceAddress> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String name = n.getName();
                // Mobile data and VPNs aren't local networks.
                if (!n.isUp() || n.isLoopback() || n.isPointToPoint() || name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("tun")) continue;
                for (InterfaceAddress a : n.getInterfaceAddresses())
                    if (a.getAddress() instanceof Inet4Address && a.getNetworkPrefixLength() >= 8) out.add(a);
            }
        } catch (IOException | NullPointerException ignored) { }
        return out;
    }

    /** True if this phone is on some local network at all. */
    public static boolean hasNetwork() { return !networks().isEmpty(); }

    private void shout(List<InterfaceAddress> nets) {
        byte[] msg = me().toString().getBytes(StandardCharsets.UTF_8);
        for (InterfaceAddress a : nets) {
            if (a.getBroadcast() == null) continue;
            try (DatagramSocket s = new DatagramSocket(null)) {
                net.bind(s, a.getAddress());
                s.setBroadcast(true);
                s.send(new DatagramPacket(msg, msg.length, a.getBroadcast(), beaconPort));
            } catch (IOException | RuntimeException ignored) { }
        }
    }

    private void scan(List<InterfaceAddress> nets) {
        Set<String> targets = new LinkedHashSet<>(), own = new LinkedHashSet<>();
        for (InterfaceAddress a : nets) {
            byte[] b = a.getAddress().getAddress();
            own.add(a.getAddress().getHostAddress());
            for (int i = 1; i < 255; i++) targets.add((b[0] & 255) + "." + (b[1] & 255) + "." + (b[2] & 255) + "." + i);
        }
        targets.removeAll(own);
        Semaphore gate = new Semaphore(40);
        for (String h : targets) {
            if (!running) return;
            try { gate.acquire(); } catch (InterruptedException e) { return; }
            try {
                pool.execute(() -> {
                    try { if (!who(h, PORT, 500)) who(h, LAPTOP_PORT, 500); } finally { gate.release(); }
                });
            } catch (RuntimeException e) { return; }
        }
    }

    private boolean who(String host, int port, int timeout) {
        try {
            J m = visible ? me() : new J();
            saw(new J(new String(call(host, port, "/n/who", null, m.toString().getBytes(StandardCharsets.UTF_8), timeout), StandardCharsets.UTF_8)), host);
            return true;
        } catch (Exception e) { return false; }
    }

    // ------------------------------------------------------------------ connecting: this side asks

    public interface Asking {
        void onCode(String code);
        boolean stillWanted();
    }

    /**
     * Asks {@code p} to connect and waits for its owner. Both sides make a one-time key pair; this
     * side commits to its key before seeing the other, so someone in the middle can't steer the
     * four-digit code that both screens show.
     *
     * @return what the other side sent with its yes (a laptop includes its pairing key)
     */
    public J connect(Peer p, Asking asking) throws IOException {
        synchronized (meeting) {
            Pending theirs = pending.get(p.id);
            if (theirs != null && theirs.state.equals("wait")) throw new Refused(CROSSED);
            askingId = p.id;
        }
        try { return ask(p, asking); } finally { synchronized (meeting) { askingId = null; } }
    }

    private J ask(Peer p, Asking asking) throws IOException {
        byte[] secret = X25519.newSecret(), pub = X25519.publicKey(secret), nonce = random(16);
        J r = json(call(p.host, p.port, "/n/hello", null, bytes(new J()
            .put("id", myId).put("name", myName).put("commit", b64(sha512("tonefer-commit", pub, nonce)))), 5_000));
        byte[] theirPub = unb64(r.getString("pub")), theirNonce = unb64(r.getString("nonce"));
        byte[] key = agree(secret, theirPub, pub, theirPub);
        String code = code(pub, theirPub, nonce, theirNonce);
        call(p.host, p.port, "/n/reveal", null, bytes(new J().put("id", myId).put("pub", b64(pub)).put("nonce", b64(nonce))), 5_000);
        asking.onCode(code);
        long until = System.currentTimeMillis() + 90_000;
        int misses = 0;
        while (System.currentTimeMillis() < until) {
            if (!asking.stillWanted()) {
                try { call(p.host, p.port, "/n/drop", null, bytes(new J().put("id", myId)), 2_000); } catch (IOException ignored) { }
                throw new Refused("Cancelled");
            }
            pause(700);
            J a;
            try { a = json(call(p.host, p.port, "/n/answer", null, bytes(new J().put("id", myId)), 4_000)); misses = 0; }
            catch (Refused e) { throw e; }
            catch (IOException e) { if (++misses > 5) throw e; else continue; }
            String state = a.optString("state");
            if (state.equals("no")) throw new Refused(p.name + " declined");
            if (state.equals("yes")) {
                J yes = open(key, p.id, unb64(a.getString("box")));
                listener.onContact(p.id, clean(yes.optString("name", p.name)), key);
                return yes;
            }
        }
        throw new Refused(p.name + " didn't answer");
    }

    // ------------------------------------------------------------------ connecting: this side is asked

    public void answer(String id, boolean yes) {
        Pending q = pending.get(id);
        if (q == null || q.key == null) return;
        if (yes) listener.onContact(id, q.name, q.key);
        else muted.put(id, System.currentTimeMillis() + 60_000);
        q.state = yes ? "yes" : "no";
    }

    private J hello(J o) throws IOException {
        String id = o.getString("id");
        if (!id.matches("[0-9a-f]{8,32}") || id.equals(myId)) throw new Refused("Bad request");
        Long until = muted.get(id);
        if (!visible || until != null && until > System.currentTimeMillis()) throw new Refused("Not available right now");
        Pending old = pending.get(id);
        if (old == null && pending.size() >= 3) throw new Refused("Busy with someone else. Try again in a moment.");
        if (old != null) listener.onRequestGone(id);
        Pending q = new Pending();
        q.id = id;
        q.name = clean(o.optString("name"));
        q.commit = unb64(o.getString("commit"));
        q.secret = X25519.newSecret();
        q.pub = X25519.publicKey(q.secret);
        q.nonce = random(16);
        synchronized (meeting) {
            // Exactly one of two crossing questions survives, or each side would save a different key.
            if (id.equals(askingId) && myId.compareTo(id) < 0) throw new Refused(CROSSED);
            pending.put(id, q);
        }
        return new J().put("pub", b64(q.pub)).put("nonce", b64(q.nonce));
    }

    private J reveal(J o) throws IOException {
        Pending q = pending.get(o.getString("id"));
        if (q == null || q.key != null) throw new Refused("Start again");
        byte[] pub = unb64(o.getString("pub")), nonce = unb64(o.getString("nonce"));
        if (!MessageDigest.isEqual(q.commit, sha512("tonefer-commit", pub, nonce))) { pending.remove(q.id); throw new Refused("Start again"); }
        q.key = agree(q.secret, pub, pub, q.pub);
        q.code = code(pub, q.pub, nonce, q.nonce);
        q.seen = System.currentTimeMillis();
        listener.onRequest(q.id, q.name, q.code);
        return new J().put("ok", true);
    }

    private J answered(J o) throws IOException {
        Pending q = pending.get(o.getString("id"));
        if (q == null) throw new Refused("Start again");
        q.seen = System.currentTimeMillis();
        J r = new J().put("state", q.state);
        // Sealed with the new key: proves the yes came from the phone that showed the code.
        if (q.state.equals("yes")) r.put("box", b64(seal(q.key, myId, new J().put("name", myName))));
        if (!q.state.equals("wait")) pool.execute(() -> { pause(5_000); pending.remove(q.id, q); });
        return r;
    }

    // ------------------------------------------------------------------ sending

    /** Asks a saved person's phone if it still knows this one. False means they removed it. */
    public boolean check(String id) throws IOException {
        try { ask(id, "/n/ping", new J()); return true; } catch (Refused e) { return false; }
    }

    public void sendText(String id, String messageId, String text) throws IOException {
        ask(id, "/n/text", new J().put("mid", messageId).put("text", text));
    }

    public void cancel(String batch) {
        cancelled.add(batch);
        for (Incoming in : incoming.values()) if (in.batch.equals(batch)) end(in, false);
    }

    public interface Sending {
        void onProgress(long bytes);
        void onFile(int index, boolean ok);
    }

    /**
     * Sends files in order. If the connection drops it keeps trying for about five minutes and
     * carries on from the byte where it stopped. Returns how many arrived.
     */
    public int sendFiles(String id, String batch, String label, List<FileOut> files, Sending cb) throws IOException {
        long total = 0;
        for (FileOut f : files) total += Math.max(0, f.size);
        ask(id, "/n/offer", new J().put("batch", batch).put("label", label).put("count", files.size()).put("total", total));
        int ok = 0;
        long before = 0;
        boolean stopped = false;
        try {
            for (int i = 0; i < files.size(); i++) {
                long[] sent = {0};
                final long base = before;
                boolean good = sendOne(id, batch, i, files.get(i), n -> { sent[0] = n; cb.onProgress(base + n); });
                before += Math.max(sent[0], good ? Math.max(0, files.get(i).size) : 0);
                if (good) ok++;
                cb.onFile(i, good);
            }
            return ok;
        } catch (IOException e) {
            stopped = true;
            throw e;
        } finally {
            boolean complete = !stopped && ok == files.size();
            cancelled.remove(batch);
            for (int t = 0; t < 3; t++) {
                try { ask(id, "/n/end", new J().put("batch", batch).put("ok", complete)); break; }
                catch (Refused e) { break; } catch (IOException e) { if (stopped) break; pause(800); }
            }
        }
    }

    private interface Count { void at(long n); }

    /** One file. Returns false if this file can't be read here (the rest still go). */
    private boolean sendOne(String id, String batch, int index, FileOut f, Count count) throws IOException {
        long giveUp = System.currentTimeMillis() + 5 * 60_000, wait = 500, best = 0;
        while (true) {
            if (cancelled.contains(batch)) throw new Refused("Cancelled");
            try {
                J st = ask(id, "/n/have", new J().put("batch", batch).put("index", index));
                if (st.optBoolean("done")) return true;
                long from = st.optLong("have");
                if (from > best) { best = from; giveUp = System.currentTimeMillis() + 5 * 60_000; wait = 500; }
                InputStream in;
                try {
                    in = f.source.open();
                    if (in == null) return false;
                    skip(in, from);
                } catch (IOException | RuntimeException e) { return false; }
                try { stream(id, batch, index, f, in, from, count); return true; }
                finally { try { in.close(); } catch (IOException ignored) { } }
            } catch (Unreadable e) {
                return false;
            } catch (Refused e) {
                throw e;
            } catch (IOException e) {
                if (System.currentTimeMillis() > giveUp) throw e;
                pause(wait);
                wait = Math.min(wait * 2, 5_000);
            }
        }
    }

    private static final class Unreadable extends IOException { }

    private void stream(String id, String batch, int index, FileOut f, InputStream in, long from, Count count) throws IOException {
        byte[] key = key(id);
        Peer p = here(id);
        String q = hex(random(8));
        byte[] stream = random(16);
        try (Socket s = dial(p.host, p.port, 5_000, 45_000)) {
            s.setTcpNoDelay(true);
            s.setSendBufferSize(FRAME);
            OutputStream out = new BufferedOutputStream(s.getOutputStream(), 64 * 1024);
            // "Connection: close" and no length: the frames themselves say where the end is.
            out.write(("POST /n/file HTTP/1.1\r\nHost: " + p.host + "\r\nX-Tonefer-Id: " + myId + "\r\nContent-Type: application/octet-stream\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            frame(out, seal(key, myId, new J().put("q", q).put("batch", batch).put("index", index).put("name", f.name)
                .put("mime", f.mime).put("path", f.path).put("size", f.size).put("from", from).put("stream", hex(stream))));
            byte[] cur = new byte[21 + FRAME], next = new byte[21 + FRAME];
            byte[] sendKey = way(key, myId);
            int n = fill(in, cur, 21);
            long at = from;
            for (int i = 0; ; i++) {
                if (cancelled.contains(batch)) throw new Refused("Cancelled");
                int m = n == FRAME ? fill(in, next, 21) : 0;
                boolean last = m == 0;
                // Each frame carries its stream, place and "last" flag inside the seal, so frames
                // can't be dropped, swapped or mixed between files without being noticed.
                ByteBuffer.wrap(cur).put(stream).putInt(i).put((byte) (last ? 1 : 0));
                frame(out, SecretBox.seal(sendKey, n == FRAME ? cur : java.util.Arrays.copyOf(cur, 21 + n)));
                at += n;
                p.touch();
                count.at(at);
                if (last) break;
                byte[] t = cur; cur = next; next = t;
                n = m;
            }
            out.flush();
            checked(open(key, id, body(new BufferedInputStream(s.getInputStream()))), q);
        }
    }

    private static int fill(InputStream in, byte[] buf, int off) throws IOException {
        int n = 0;
        try {
            while (off + n < buf.length) {
                int r = in.read(buf, off + n, buf.length - off - n);
                if (r < 0) break;
                n += r;
            }
        } catch (IOException e) { throw new Unreadable(); }
        return n;
    }

    private static void skip(InputStream in, long n) throws IOException {
        byte[] junk = null;
        while (n > 0) {
            long s = in.skip(n);
            if (s <= 0) {
                if (junk == null) junk = new byte[64 * 1024];
                s = in.read(junk, 0, (int) Math.min(junk.length, n));
                if (s < 0) throw new EOFException();
            }
            n -= s;
        }
    }

    // ------------------------------------------------------------------ receiving

    private J handle(String path, String from, byte[] key, J o) throws IOException {
        switch (path) {
            case "/n/ping": return new J();
            case "/n/text": {
                String mid = id(o.getString("mid"));
                String text = o.getString("text");
                if (text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT);
                if (!listener.knows(from, mid)) listener.onText(from, mid, text);
                return new J();
            }
            case "/n/offer": {
                String batch = id(o.getString("batch")), k = from + "/" + batch;
                if (incoming.containsKey(k)) return new J();
                if (listener.knows(from, batch)) throw new Refused("Already finished");
                int count = o.getInt("count");
                if (count < 1 || count > 100_000) throw new Refused("Too many files");
                if (!listener.onBatch(from, batch, o.optString("label"), count, o.optLong("total"))) throw new Refused("Not enough space on the other phone");
                incoming.put(k, new Incoming(from, batch, count));
                return new J();
            }
            case "/n/have": {
                Incoming in = incoming(from, o);
                int i = o.getInt("index");
                Part part = in.parts.get(i);
                return new J().put("done", in.done.contains(i)).put("have", part == null ? 0 : part.have);
            }
            case "/n/end": {
                Incoming in = incoming.get(from + "/" + o.getString("batch"));
                if (in != null) end(in, o.optBoolean("ok") && in.done.size() == in.count);
                return new J();
            }
            default: throw new Refused("Unknown request");
        }
    }

    private Incoming incoming(String from, J o) throws IOException {
        Incoming in = incoming.get(from + "/" + o.getString("batch"));
        if (in == null || in.over) throw new Refused("Stopped on the other phone");
        in.touched = System.currentTimeMillis();
        return in;
    }

    private void end(Incoming in, boolean complete) {
        synchronized (in) {
            if (in.over) return;
            in.over = true;
            for (Part p : in.parts.values()) p.sink.abort();
            in.parts.clear();
        }
        incoming.remove(in.from + "/" + in.batch);
        listener.onBatchEnd(in.from, in.batch, complete);
    }

    private J receive(String from, byte[] key, InputStream in) throws IOException {
        J meta = open(key, from, frame(in));
        Incoming b = incoming(from, meta);
        int index = meta.getInt("index");
        String q = meta.getString("q"), name = safe(meta.getString("name")), mime = meta.optString("mime", "application/octet-stream");
        long offset = meta.getLong("from");
        byte[] stream = unhex(meta.getString("stream")), recvKey = way(key, from);
        if (index < 0 || index >= b.count) throw new Refused("Bad file number");
        if (b.done.contains(index)) return new J().put("q", q);
        Part part;
        synchronized (b) {
            part = b.parts.get(index);
            if (part == null) {
                part = new Part();
                try { part.sink = listener.open(from, b.batch, index, name, mime, path(meta.optString("path")), meta.optLong("size", -1)); }
                catch (IOException e) { throw new Refused("The other phone couldn't save " + name); }
                b.parts.put(index, part);
            }
        }
        synchronized (part) {
            // An older, stalled connection may have written more since the sender asked.
            if (offset != part.have) throw new IOException("Out of step");
            try (OutputStream out = part.sink.at(offset)) {
                for (int i = 0; ; i++) {
                    byte[] sealed = frame(in), plain;
                    try { plain = SecretBox.open(recvKey, sealed); } catch (GeneralSecurityException e) { throw new IOException("Damaged data"); }
                    ByteBuffer h = ByteBuffer.wrap(plain);
                    byte[] sid = new byte[16];
                    h.get(sid);
                    if (!MessageDigest.isEqual(sid, stream) || h.getInt() != i) throw new IOException("Out of order");
                    boolean last = h.get() == 1;
                    if (b.over) throw new Refused("Stopped on the other phone");
                    try { out.write(plain, 21, plain.length - 21); }
                    catch (IOException e) { throw new Refused("The other phone ran out of space"); }
                    part.have += plain.length - 21;
                    b.touched = System.currentTimeMillis();
                    if (b.touched - b.lastReport > 200 || last) { b.lastReport = b.touched; listener.onProgress(from, b.batch, b.finished + part.have); }
                    if (last) break;
                }
                out.flush();
            }
            synchronized (b) {
                if (b.over) throw new Refused("Stopped on the other phone");
                String where;
                try { where = part.sink.finish(); } catch (IOException e) { throw new Refused("The other phone couldn't save " + name); }
                b.parts.remove(index);
                b.done.add(index);
                b.finished += part.have;
                listener.onFile(from, b.batch, index, name, mime, part.have, where);
            }
        }
        return new J().put("q", q);
    }

    static String safe(String name) {
        String n = name.replace('\\', '/');
        // Invisible characters can disguise a file's real ending, so they go.
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("\\p{Cf}", "").replaceAll("[:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (n.startsWith(".")) n = n.substring(1);
        if (n.isEmpty()) n = "file";
        return n.length() > 180 ? n.substring(n.length() - 180) : n;
    }

    /** Folder part of a sent path, with anything that could climb out of it removed. */
    static String path(String p) {
        StringBuilder sb = new StringBuilder();
        String[] parts = p.replace('\\', '/').split("/");
        for (int i = 0; i < parts.length - 1 && i < 20; i++) {
            if (parts[i].isEmpty() || parts[i].equals(".") || parts[i].equals("..")) continue;
            if (sb.length() > 0) sb.append('/');
            sb.append(safe(parts[i]));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ server

    private void accept(ServerSocket s) {
        Semaphore room = new Semaphore(64);
        while (running && !s.isClosed()) {
            try {
                Socket c = s.accept();
                if (!room.tryAcquire()) { c.close(); continue; }
                pool.execute(() -> { try { serve(c); } finally { room.release(); } });
            } catch (IOException | RuntimeException e) { if (s.isClosed()) return; pause(100); }
        }
    }

    private void serve(Socket c) {
        try (Socket s = c) {
            s.setSoTimeout(30_000);
            s.setTcpNoDelay(true);
            InputStream in = new BufferedInputStream(s.getInputStream(), 64 * 1024);
            String[] req = line(in).split(" ");
            int len = 0;
            String from = "";
            int lines = 0;
            for (String h; !(h = line(in)).isEmpty(); ) {
                if (++lines > 40) return;
                int c1 = h.indexOf(':');
                if (c1 < 0) continue;
                String k = h.substring(0, c1).trim().toLowerCase(java.util.Locale.ROOT), v = h.substring(c1 + 1).trim();
                if (k.equals("content-length")) len = Integer.parseInt(v);
                if (k.equals("x-tonefer-id")) from = v;
                if (k.equals("origin") || k.equals("sec-fetch-site")) return;   // a web page, not a Tonefer app
            }
            String path = req.length > 1 ? req[1] : "";
            int status = 200;
            byte[] reply;
            try {
                if (len < 0 || len > MAX_BODY) throw new Refused("Too big");
                if (path.equals("/n/file")) {
                    byte[] key = known(from);
                    reply = seal(key, myId, receive(from, key, in));
                } else {
                    byte[] body = exactly(in, len);
                    J o;
                    switch (path) {
                        case "/n/who":
                            o = json(body);
                            if (o.has("id")) saw(o, s.getInetAddress().getHostAddress());
                            if (!visible) throw new Refused("Hidden");
                            reply = bytes(me());
                            break;
                        case "/n/hello": reply = bytes(hello(json(body))); break;
                        case "/n/reveal": reply = bytes(reveal(json(body))); break;
                        case "/n/answer": reply = bytes(answered(json(body))); break;
                        case "/n/drop": {
                            Pending p = pending.get(json(body).getString("id"));
                            if (p != null && p.state.equals("wait")) { pending.remove(p.id); listener.onRequestGone(p.id); }
                            reply = bytes(new J());
                            break;
                        }
                        default: {
                            byte[] key = known(from);
                            o = open(key, from, body);
                            // The question's number goes back inside the sealed reply, so an old reply can't be replayed.
                            reply = seal(key, myId, handle(path, from, key, o).put("q", o.getString("q")));
                        }
                    }
                }
            } catch (Refused e) {
                status = 403;
                reply = String.valueOf(e.getMessage()).getBytes(StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                status = 400;
                reply = "Bad request".getBytes(StandardCharsets.UTF_8);
            }
            OutputStream out = s.getOutputStream();
            out.write(("HTTP/1.1 " + status + (status == 200 ? " OK" : " No") + "\r\nContent-Length: " + reply.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(reply);
            out.flush();
            // Let a sender that is still writing read the refusal before the connection resets.
            if (status != 200) { s.shutdownOutput(); s.setSoTimeout(1_000); byte[] b = new byte[64 * 1024]; long t = System.currentTimeMillis() + 3_000; while (in.read(b) >= 0 && System.currentTimeMillis() < t) { } }
        } catch (IOException | RuntimeException ignored) { }
    }

    private byte[] known(String id) throws Refused {
        byte[] k = listener.keyOf(id);
        if (k == null) throw new Refused("Not connected any more");
        Peer p = peers.get(id);
        if (p != null && p.last > 0) p.touch();
        return k;
    }

    // ------------------------------------------------------------------ small HTTP client

    private Peer here(String id) throws IOException {
        Peer p = peers.get(id);
        if (p == null) throw new IOException("Not nearby");
        return p;
    }

    private byte[] key(String id) throws Refused { return known(id); }

    private J ask(String id, String path, J o) throws IOException {
        byte[] key = key(id);
        Peer p = here(id);
        String q = hex(random(8));
        return checked(open(key, id, call(p.host, p.port, path, myId, seal(key, myId, o.put("q", q)), 15_000)), q);
    }

    private static J checked(J r, String q) throws IOException {
        if (!q.equals(r.optString("q"))) throw new IOException("Unexpected reply");
        return r;
    }

    private Socket dial(String host, int port, int connect, int read) throws IOException {
        Socket s = net.socket(host);
        try {
            s.connect(new InetSocketAddress(host, port), connect);
            s.setSoTimeout(read);
            return s;
        } catch (IOException | RuntimeException e) { s.close(); throw e instanceof IOException ? (IOException) e : new IOException(e); }
    }

    private byte[] call(String host, int port, String path, String from, byte[] body, int timeout) throws IOException {
        try (Socket s = dial(host, port, Math.min(timeout, 4_000), Math.max(timeout, 1_500))) {
            OutputStream out = new BufferedOutputStream(s.getOutputStream());
            out.write(("POST " + path + " HTTP/1.1\r\nHost: " + host + ":" + port + "\r\nContent-Type: application/octet-stream\r\nContent-Length: " + body.length
                + (from == null ? "" : "\r\nX-Tonefer-Id: " + from) + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(body);
            out.flush();
            return body(new BufferedInputStream(s.getInputStream()));
        }
    }

    private static byte[] body(InputStream in) throws IOException {
        String[] st = line(in).split(" ");
        int code = st.length > 1 ? Integer.parseInt(st[1]) : 0, len = -1;
        for (String h; !(h = line(in)).isEmpty(); )
            if (h.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:")) len = Integer.parseInt(h.substring(15).trim());
        if (len < 0 || len > MAX_BODY) throw new IOException("Bad reply");
        byte[] b = exactly(in, len);
        if (code != 200) throw new Refused(new String(b, StandardCharsets.UTF_8));
        return b;
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) throw new EOFException();
            if (c != '\r') sb.append((char) c);
            if (sb.length() > 4096) throw new IOException("Line too long");
        }
        return sb.toString();
    }

    private static byte[] exactly(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        for (int at = 0; at < n; ) {
            int r = in.read(b, at, n - at);
            if (r < 0) throw new EOFException();
            at += r;
        }
        return b;
    }

    private static void frame(OutputStream out, byte[] sealed) throws IOException {
        out.write(ByteBuffer.allocate(4).putInt(sealed.length).array());
        out.write(sealed);
    }

    private static byte[] frame(InputStream in) throws IOException {
        int n = ByteBuffer.wrap(exactly(in, 4)).getInt();
        if (n < SecretBox.OVERHEAD || n > FRAME + 21 + SecretBox.OVERHEAD) throw new IOException("Bad frame");
        return exactly(in, n);
    }

    // ------------------------------------------------------------------ keys

    static byte[] agree(byte[] secret, byte[] theirs, byte[] askerPub, byte[] askedPub) throws IOException {
        if (theirs.length != 32) throw new Refused("Bad key");
        byte[] shared = X25519.scalarMult(secret, theirs);
        if (MessageDigest.isEqual(shared, new byte[32])) throw new Refused("Bad key");
        return java.util.Arrays.copyOf(sha512("tonefer-nearby", shared, askerPub, askedPub), 32);
    }

    static String code(byte[] askerPub, byte[] askedPub, byte[] askerNonce, byte[] askedNonce) {
        long n = ByteBuffer.wrap(sha512("tonefer-code", askerPub, askedPub, askerNonce, askedNonce)).getInt() & 0xffffffffL;
        return String.format(java.util.Locale.ROOT, "%04d", n % 10_000);
    }

    /** Each direction has its own key, so a message can't be bounced back to its sender. */
    private static byte[] way(byte[] key, String senderId) {
        return java.util.Arrays.copyOf(sha512("tonefer-way", key, senderId.getBytes(StandardCharsets.US_ASCII)), 32);
    }

    private static byte[] seal(byte[] key, String senderId, J o) { return SecretBox.seal(way(key, senderId), bytes(o)); }

    private static J open(byte[] key, String senderId, byte[] box) throws IOException {
        try { return json(SecretBox.open(way(key, senderId), box)); }
        catch (GeneralSecurityException e) { throw new Refused("Not connected any more"); }
    }

    static byte[] sha512(String label, byte[]... parts) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-512");
            md.update(label.getBytes(StandardCharsets.US_ASCII));
            for (byte[] p : parts) md.update(p);
            return md.digest();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    private static byte[] random(int n) { byte[] b = new byte[n]; RANDOM.nextBytes(b); return b; }

    public static String newId() { return hex(random(8)); }

    private static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }

    private static byte[] unhex(String s) { byte[] b = new byte[s.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return b; }

    private static String id(String s) throws Refused { if (!s.matches("[0-9a-f]{8,32}")) throw new Refused("Bad id"); return s; }

    static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }

    static byte[] unb64(String s) { return Base64.getDecoder().decode(s); }

    private static byte[] bytes(J o) { return o.toString().getBytes(StandardCharsets.UTF_8); }

    private static J json(byte[] b) { return new J(new String(b, StandardCharsets.UTF_8)); }

    private static void pause(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
}
