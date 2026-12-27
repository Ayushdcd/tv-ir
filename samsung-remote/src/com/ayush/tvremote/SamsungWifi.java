package com.ayush.tvremote;

import android.content.SharedPreferences;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

/** Samsung Tizen remote over the local network (wss, port 8002). */
class SamsungWifi {
    private final SharedPreferences prefs;
    private SSLSocket socket;
    private DataInputStream in;
    private OutputStream out;
    private volatile boolean open;
    /** When the TV was last heard from, and when the oldest unanswered check was sent. */
    private volatile long heard, asked;
    private volatile boolean answersChecks;
    private final BlockingQueue<JSONObject> apps = new LinkedBlockingQueue<JSONObject>();
    static final String YOUTUBE = "111299001912";

    SamsungWifi(SharedPreferences prefs) { this.prefs = prefs; }

    String host() { return prefs.getString("ip", ""); }

    /** The permission the TV gave is kept unless this is a different TV, so it is not asked for again. */
    void setHost(String ip) {
        close();
        String id = "";
        try { checkLocal(ip); id = info(ip, 1500).getJSONObject("device").optString("id"); }
        catch (Exception ignored) {}
        String old = prefs.getString("id", "");
        boolean same = old.length() > 0 && id.length() > 0 ? old.equals(id) : ip.equals(host());
        SharedPreferences.Editor e = prefs.edit().putString("ip", ip);
        if (!same) e.remove("token").remove("pin").remove("id");
        e.apply();
    }

    /** For setup: connects, and pairs afresh only if the saved permission no longer works. */
    void pair() throws Exception {
        try { connect(); }
        catch (SSLException e) {
            prefs.edit().remove("token").remove("pin").apply();
            connect();
        }
    }

    /** Routers hand out new addresses. Finds the paired TV again by its ID; true if its address changed. */
    boolean relocate() {
        String id = prefs.getString("id", "");
        if (id.length() == 0 || reachable(1500)) return false;
        try {
            for (String[] found : find()) {
                if (!id.equals(info(found[0], 1500).getJSONObject("device").optString("id"))) continue;
                close();
                prefs.edit().putString("ip", found[0]).apply();
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    /** Keeps an idle connection open, and notices when it has dropped. */
    void ping() {
        if (!open) return;
        long now = System.currentTimeMillis();
        // Writing to a dead connection seems to work, so silence is the only sign.
        if (answersChecks && asked > heard && now - asked > 8000) { close(); return; }
        if (asked <= heard) asked = now;
        try { frame(9, new byte[0]); }
        catch (IOException e) { close(); }
    }

    /** Asks the TV for a sign of life, and drops the connection if none comes. For after the phone has slept. */
    boolean stillThere() {
        if (!open) return false;
        long sent = System.currentTimeMillis();
        try {
            frame(9, new byte[0]);
            while (open && heard < sent && System.currentTimeMillis() - sent < 1500) Thread.sleep(50);
        } catch (Exception e) { close(); }
        if (heard < sent) close();
        return open;
    }

    static void checkLocal(String ip) throws IOException {
        if (!ip.matches("\\d{1,3}(\\.\\d{1,3}){3}") || !InetAddress.getByName(ip).isSiteLocalAddress())
            throw new IOException("Enter the TV's home network IP, like 192.168.1.20");
    }

    synchronized void connect() throws Exception { connect(4000, 30000); }

    /** Short limits are for key presses that can fall back to IR; long ones leave time to press Allow. */
    synchronized void connect(int connectMillis, int replyMillis) throws Exception {
        if (open) return;
        close();
        String ip = host();
        checkLocal(ip);
        // The TV uses a self-signed certificate: remember it on first use and require the same one later.
        X509TrustManager tm = new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] c, String a) {}
            public void checkServerTrusted(X509Certificate[] c, String a) throws CertificateException {
                try {
                    String fp = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(c[0].getEncoded()), Base64.NO_WRAP);
                    String pin = prefs.getString("pin", null);
                    if (pin == null) prefs.edit().putString("pin", fp).apply();
                    else if (!pin.equals(fp)) throw new CertificateException("TV certificate changed. Use Set up TV again.");
                } catch (NoSuchAlgorithmException e) { throw new CertificateException(e); }
            }
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[]{tm}, null);
        Socket plain = new Socket();
        plain.connect(new InetSocketAddress(ip, 8002), connectMillis);
        socket = (SSLSocket) ctx.getSocketFactory().createSocket(plain, ip, 8002, true);
        socket.setSoTimeout(replyMillis);
        socket.startHandshake();
        in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        out = socket.getOutputStream();

        byte[] nonce = new byte[16];
        new SecureRandom().nextBytes(nonce);
        String name = Base64.encodeToString("Sam TV Remote".getBytes("UTF-8"), Base64.NO_WRAP);
        String path = "/api/v2/channels/samsung.remote.control?name=" + URLEncoder.encode(name, "UTF-8");
        String token = prefs.getString("token", null);
        if (token != null) path += "&token=" + URLEncoder.encode(token, "UTF-8");
        out.write(("GET " + path + " HTTP/1.1\r\nHost: " + ip + ":8002\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + Base64.encodeToString(nonce, Base64.NO_WRAP)
                + "\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes("UTF-8"));
        out.flush();
        String status = line();
        if (!status.contains(" 101")) throw new IOException("TV refused the connection: " + status);
        while (line().length() > 0) {}

        while (true) {
            String msg = readText();
            JSONObject o = new JSONObject(msg);
            String event = o.optString("event");
            if (event.equals("ms.channel.connect")) {
                JSONObject data = o.optJSONObject("data");
                if (data != null && data.has("token")) prefs.edit().putString("token", data.getString("token")).apply();
                break;
            }
            if (event.equals("ms.channel.unauthorized")) {
                // A token the TV has forgotten is useless; the next try asks for permission again.
                prefs.edit().remove("token").apply();
                throw new IOException("The TV denied access. Allow this app in the TV's device settings.");
            }
            if (event.equals("ms.channel.timeOut")) throw new IOException("No one pressed Allow on the TV.");
        }
        socket.setSoTimeout(0);
        heard = System.currentTimeMillis();
        asked = 0;
        answersChecks = false;
        open = true;
        final DataInputStream stream = in;
        final SSLSocket current = socket;
        Thread reader = new Thread() {
            public void run() {
                try {
                    while (true) {
                        String m = readText();
                        if (m.contains("ed.installedApp.get")) try { apps.offer(new JSONObject(m)); } catch (Exception ignored) {}
                    }
                } catch (Exception e) {
                    if (current == socket) open = false;
                    try { current.close(); } catch (IOException ignored) {}
                }
            }
        };
        reader.setDaemon(true);
        reader.start();
        fetchInfo(ip);
    }

    boolean isOpen() { return open; }

    /** True once the TV has given this phone a pairing token or certificate. */
    boolean paired() { return prefs.getString("pin", null) != null; }

    void sendKey(String key) throws Exception {
        boolean reused = open;
        connect();
        JSONObject p = new JSONObject();
        p.put("Cmd", "Click").put("DataOfCmd", key).put("Option", "false").put("TypeOfRemote", "SendRemoteKey");
        try { send(p); }
        catch (IOException e) {
            // The old connection had died: a new one gets the same press through.
            if (!reused) throw e;
            connect(1500, 5000);
            send(p);
        }
    }

    /** Puts text into the input box that is open on the TV. */
    void sendText(String text) throws Exception {
        connect();
        JSONObject p = new JSONObject();
        p.put("Cmd", Base64.encodeToString(text.getBytes("UTF-8"), Base64.NO_WRAP))
                .put("DataOfCmd", "base64").put("TypeOfRemote", "SendInputString");
        send(p);
    }

    /** Pointer movement, for the TV's browser. */
    void movePointer(int dx, int dy) throws Exception {
        connect();
        JSONObject position = new JSONObject().put("x", dx).put("y", dy).put("Time", String.valueOf(System.currentTimeMillis()));
        send(new JSONObject().put("Cmd", "Move").put("Position", position).put("TypeOfRemote", "ProcessMouseDevice"));
    }

    void clickPointer() throws Exception {
        connect();
        send(new JSONObject().put("Cmd", "LeftClick").put("TypeOfRemote", "ProcessMouseDevice"));
    }

    private void send(JSONObject p) throws Exception {
        String msg = new JSONObject().put("method", "ms.remote.control").put("params", p).toString();
        try {
            frame(1, msg.getBytes("UTF-8"));
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    /** IDs used when the TV does not share its app list. Some apps have more than one. */
    private static final String[][] KNOWN = {
            {"youtube", YOUTUBE}, {"netflix", "3201907018807", "11101200001"},
            {"primevideo", "3201910019365", "3201512006785"},
            {"hotstar", "3202006021121"}, {"jiohotstar", "3202006021121"}, {"spotify", "3201606009684"}, {"browser", "org.tizen.browser"}};

    /** The TV's own list of installed apps as {id, name}; empty if this TV does not share it. */
    List<String[]> installedApps() throws Exception {
        connect();
        apps.clear();
        emit("ed.installedApp.get", null);
        List<String[]> out = new ArrayList<String[]>();
        JSONObject reply = apps.poll(5, TimeUnit.SECONDS);
        if (reply != null) {
            org.json.JSONArray list = reply.getJSONObject("data").getJSONArray("data");
            for (int i = 0; i < list.length(); i++) {
                JSONObject a = list.getJSONObject(i);
                out.add(new String[]{a.getString("appId"), a.optString("name")});
            }
        }
        return out;
    }

    private static String plain(String name) { return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    /** Possible IDs for a spoken app name. */
    private List<String> appIds(String spoken) throws Exception {
        String wanted = plain(spoken);
        if (wanted.equals("amazonprime") || wanted.equals("prime") || wanted.equals("amazonprimevideo")) wanted = "primevideo";
        List<String> ids = new ArrayList<String>();
        if (wanted.length() > 0) {
            List<String[]> installed = installedApps();
            // An exact name first, so that "YouTube" does not pick "YouTube Kids".
            for (String[] a : installed) if (plain(a[1]).equals(wanted)) ids.add(a[0]);
            for (String[] a : installed) if (plain(a[1]).contains(wanted) && !ids.contains(a[0])) ids.add(a[0]);
            for (String[] k : KNOWN)
                if (k[0].equals(wanted)) for (int i = 1; i < k.length; i++) if (!ids.contains(k[i])) ids.add(k[i]);
        }
        if (ids.isEmpty()) throw new IOException("Could not find " + spoken + " on the TV.");
        return ids;
    }

    void openNamed(String spoken) throws Exception {
        IOException last = null;
        List<String> ids = appIds(spoken);
        for (String id : ids) {
            try { openApp(id); return; } catch (IOException e) { last = e; }
        }
        // The TV refused over HTTP, so ask over the remote connection as well. It gives no clear answer.
        try {
            connect();
            emit("ed.apps.launch", new JSONObject().put("appId", ids.get(0)).put("action_type", "DEEP_LINK"));
        } catch (Exception e) { throw last; }
    }

    void openApp(String id) throws Exception {
        int code = http("POST", 8001, "/api/v2/applications/" + id, null);
        if (code / 100 != 2) throw new IOException("TV would not open the app (" + code + ")");
    }

    void closeNamed(String spoken) throws Exception {
        for (String id : appIds(spoken))
            if (http("DELETE", 8001, "/api/v2/applications/" + id, null) / 100 == 2) return;
        throw new IOException("TV would not close " + spoken + ".");
    }

    /** Closes whichever app is on screen. False if it could not be identified. */
    boolean closeVisible() throws Exception {
        List<String> ids = new ArrayList<String>();
        for (String[] a : installedApps()) ids.add(a[0]);
        if (ids.isEmpty()) for (String[] k : KNOWN) for (int i = 1; i < k.length; i++) ids.add(k[i]);
        for (String id : ids) {
            checkLocal(host());
            HttpURLConnection c = (HttpURLConnection) new URL("http://" + host() + ":8001/api/v2/applications/" + id).openConnection();
            c.setConnectTimeout(1500);
            c.setReadTimeout(2000);
            try {
                if (c.getResponseCode() != 200) continue;
                BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder s = new StringBuilder();
                String l;
                while ((l = r.readLine()) != null && s.length() < 10000) s.append(l);
                if (new JSONObject(s.toString()).optBoolean("visible"))
                    return http("DELETE", 8001, "/api/v2/applications/" + id, null) / 100 == 2;
            } catch (IOException ignored) {
            } finally { c.disconnect(); }
        }
        return false;
    }

    /** Finishes text entry on the TV's own keyboard (Done / Go). */
    void endText() throws Exception {
        connect();
        send(new JSONObject().put("TypeOfRemote", "SendInputEnd"));
    }

    /** Opens the TV's web browser, at url if one is given. */
    void openBrowser(String url) throws Exception {
        try { http("DELETE", 8001, "/api/v2/applications/org.tizen.browser", null); Thread.sleep(1500); }
        catch (IOException ignored) {}
        connect();
        JSONObject data = new JSONObject().put("appId", "org.tizen.browser").put("action_type", "NATIVE_LAUNCH");
        if (url != null) data.put("metaTag", url);
        emit("ed.apps.launch", data);
    }

    private void emit(String event, JSONObject data) throws Exception {
        JSONObject p = new JSONObject().put("event", event).put("to", "host");
        if (data != null) p.put("data", data);
        frame(1, new JSONObject().put("method", "ms.channel.emit").put("params", p).toString().getBytes("UTF-8"));
    }

    private int http(String method, int port, String path, String body) throws Exception {
        checkLocal(host());
        HttpURLConnection c = (HttpURLConnection) new URL("http://" + host() + ":" + port + path).openConnection();
        c.setConnectTimeout(4000);
        c.setReadTimeout(6000);
        c.setRequestMethod(method);
        try {
            if (port == 8080) c.setRequestProperty("Origin", "https://www.youtube.com");
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
                c.getOutputStream().write(body.getBytes("UTF-8"));
            }
            return c.getResponseCode();
        } finally { c.disconnect(); }
    }

    /** YouTube results as {videoId, title, channel, date}. */
    static List<String[]> searchYouTube(String apiKey, String query) throws Exception {
        URL u = new URL("https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=8&regionCode=IN&q="
                + URLEncoder.encode(query, "UTF-8") + "&key=" + URLEncoder.encode(apiKey, "UTF-8"));
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("YouTube search failed (" + code + "). Check your API key.");
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder s = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) s.append(l);
            org.json.JSONArray items = new JSONObject(s.toString()).getJSONArray("items");
            List<String[]> out = new ArrayList<String[]>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject v = items.getJSONObject(i), n = v.getJSONObject("snippet");
                String date = n.optString("publishedAt");
                out.add(new String[]{v.getJSONObject("id").getString("videoId"), n.getString("title"),
                        n.optString("channelTitle"), date.length() >= 10 ? date.substring(0, 10) : date});
            }
            if (out.isEmpty()) throw new IOException("No video found");
            return out;
        } finally { c.disconnect(); }
    }

    void close() {
        open = false;
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
    }

    private String line() throws IOException {
        StringBuilder s = new StringBuilder();
        int c;
        while ((c = in.read()) != '\n') {
            if (c < 0 || s.length() > 4096) throw new IOException("Connection closed");
            if (c != '\r') s.append((char) c);
        }
        return s.toString();
    }

    private String readText() throws IOException {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        while (true) {
            int b0 = in.readUnsignedByte(), b1 = in.readUnsignedByte();
            long len = b1 & 0x7F;
            if (len == 126) len = in.readUnsignedShort();
            else if (len == 127) len = in.readLong();
            if (len < 0 || len > 1 << 20) throw new IOException("Bad message");
            byte[] data = new byte[(int) len];
            in.readFully(data);
            int op = b0 & 0x0F;
            if (op == 8) throw new IOException("TV closed the connection");
            if (op == 9) { frame(10, data); continue; }
            heard = System.currentTimeMillis();
            if (op == 10) { answersChecks = true; continue; }
            text.write(data);
            if ((b0 & 0x80) != 0) return text.toString("UTF-8");
        }
    }

    private void frame(int opcode, byte[] data) throws IOException {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x80 | opcode);
        if (data.length < 126) f.write(0x80 | data.length);
        else { f.write(0x80 | 126); f.write(data.length >> 8); f.write(data.length & 0xFF); }
        byte[] mask = new byte[4];
        new SecureRandom().nextBytes(mask);
        f.write(mask);
        for (int i = 0; i < data.length; i++) f.write(data[i] ^ mask[i % 4]);
        OutputStream o = out;
        synchronized (o) { o.write(f.toByteArray()); o.flush(); }
    }

    private static JSONObject info(String ip, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://" + ip + ":8001/api/v2/").openConnection();
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout * 2);
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder s = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null && s.length() < 100000) s.append(l);
            return new JSONObject(s.toString());
        } finally { c.disconnect(); }
    }

    private static String label(JSONObject info) {
        JSONObject d = info.optJSONObject("device");
        if (d == null) return info.optString("name", "Samsung TV");
        return d.optString("name", "Samsung TV") + " " + d.optString("modelName");
    }

    /** Remembers the TV's MAC address, model and ID. */
    private void fetchInfo(String ip) {
        try {
            JSONObject d = info(ip, 1500).getJSONObject("device");
            SharedPreferences.Editor e = prefs.edit();
            if (d.optString("wifiMac").length() > 0) e.putString("mac", d.optString("wifiMac"));
            e.putString("model", d.optString("modelName")).putString("id", d.optString("id")).apply();
        } catch (Exception ignored) {}
    }

    /** True if the TV answers on the network. */
    boolean reachable(int timeout) {
        try { checkLocal(host()); info(host(), timeout); return true; }
        catch (Exception e) { return false; }
    }

    static byte[] magicPacket(String mac) {
        String[] parts = mac.trim().split("[:-]");
        if (parts.length != 6) return null;
        byte[] packet = new byte[102];
        for (int i = 0; i < 6; i++) packet[i] = (byte) 0xFF;
        try {
            for (int i = 6; i < 102; i++) packet[i] = (byte) Integer.parseInt(parts[i % 6], 16);
        } catch (NumberFormatException e) { return null; }
        return packet;
    }

    /** Wake-on-LAN to the Wi-Fi and wired addresses, three times. False if no address is known. */
    boolean wake() throws Exception {
        List<byte[]> packets = new ArrayList<byte[]>();
        for (String key : new String[]{"mac", "wiredMac"}) {
            byte[] p = magicPacket(prefs.getString(key, ""));
            if (p != null) packets.add(p);
        }
        if (packets.isEmpty()) return false;
        List<InetAddress> targets = new ArrayList<InetAddress>();
        targets.add(InetAddress.getByName("255.255.255.255"));
        String ip = host();
        // The subnet's broadcast address, assuming a home /24 network.
        if (ip.lastIndexOf('.') > 0) targets.add(InetAddress.getByName(ip.substring(0, ip.lastIndexOf('.') + 1) + "255"));
        DatagramSocket s = new DatagramSocket();
        try {
            s.setBroadcast(true);
            for (int round = 0; round < 3; round++) {
                for (byte[] packet : packets)
                    for (InetAddress to : targets)
                        for (int port : new int[]{9, 7})
                            try { s.send(new DatagramPacket(packet, packet.length, to, port)); }
                            catch (IOException ignored) {}
                if (round < 2) Thread.sleep(300);
            }
        } finally { s.close(); }
        return true;
    }

    /** Looks for Samsung TVs: SSDP first, then every address on the subnet. Returns {ip, name} pairs. */
    static List<String[]> find() throws Exception {
        List<String[]> quick = new ArrayList<String[]>();
        try {
            for (String ip : Ssdp.search(3000)) {
                try { quick.add(new String[]{ip, label(info(ip, 1500))}); } catch (Exception ignored) {}
            }
        } catch (IOException ignored) {}
        if (!quick.isEmpty()) return quick;
        String own = null;
        for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!n.getName().startsWith("wlan")) continue;
            for (InetAddress a : Collections.list(n.getInetAddresses()))
                if (a instanceof Inet4Address && a.isSiteLocalAddress()) own = a.getHostAddress();
        }
        if (own == null) throw new IOException("Connect the phone to Wi-Fi first.");
        final String base = own.substring(0, own.lastIndexOf('.') + 1);
        final List<String[]> found = Collections.synchronizedList(new ArrayList<String[]>());
        ExecutorService pool = Executors.newFixedThreadPool(48);
        for (int i = 1; i < 255; i++) {
            final String ip = base + i;
            pool.execute(new Runnable() {
                public void run() {
                    try { found.add(new String[]{ip, label(info(ip, 800))}); }
                    catch (Exception ignored) {}
                }
            });
        }
        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.SECONDS);
        return new ArrayList<String[]>(found);
    }
}
