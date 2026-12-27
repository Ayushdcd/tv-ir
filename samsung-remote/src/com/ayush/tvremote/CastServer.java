package com.ayush.tvremote;

import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A small web server on the phone that the TV plays from. It passes on a video that is on the internet, or
 * serves a file stored on the phone, so the TV only has to speak plain HTTP to a device on its own network.
 */
class CastServer {
    /** Part of a video, starting at byte `start` of `total` (-1 if the size is unknown). */
    static class Part {
        InputStream in;
        long start, total = -1;
    }

    interface Item {
        /** `to` is the last byte wanted, or -1 for the rest of the video. */
        Part open(long from, long to) throws IOException;
    }

    private static CastServer shared;
    private final ServerSocket socket;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final Map<String, Item> items = new ConcurrentHashMap<String, Item>();
    private final Map<String, String> types = new ConcurrentHashMap<String, String>();
    private final Map<String, String> subtitles = new ConcurrentHashMap<String, String>();
    private volatile String allowed = "";

    static synchronized CastServer get() throws IOException {
        if (shared == null) shared = new CastServer();
        return shared;
    }

    static synchronized void shutdown() {
        if (shared == null) return;
        try { shared.socket.close(); } catch (IOException ignored) {}
        shared.pool.shutdownNow();
        shared = null;
    }

    CastServer() throws IOException {
        socket = new ServerSocket(0);
        pool.execute(new Runnable() {
            public void run() {
                while (!socket.isClosed()) {
                    try {
                        final Socket client = socket.accept();
                        pool.execute(new Runnable() { public void run() { serve(client); } });
                    } catch (Exception e) { return; }
                }
            }
        });
    }

    int port() { return socket.getLocalPort(); }

    /** Makes a video available to the TV at tvIp and returns its path. The path cannot be guessed. */
    String add(String tvIp, String extension, Item item) {
        allowed = tvIp;
        byte[] random = new byte[12];
        new SecureRandom().nextBytes(random);
        StringBuilder path = new StringBuilder("/");
        for (byte b : random) path.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
        path.append("/video.").append(extension);
        items.put(path.toString(), item);
        types.put(path.toString(), mime(extension));
        return path.toString();
    }

    /** Tells the TV where the subtitles of a video are, the way Samsung TVs expect. */
    void subtitle(String videoPath, String url) { subtitles.put(videoPath, url); }

    static Item bytes(final byte[] data) {
        return new Item() {
            public Part open(long from, long to) throws IOException {
                Part p = new Part();
                p.in = new ByteArrayInputStream(data);
                skip(p.in, from);
                p.start = from;
                p.total = data.length;
                return p;
            }
        };
    }

    static String mime(String extension) {
        if (extension.equals("srt")) return "text/srt";
        if (extension.equals("mkv")) return "video/x-mkv";
        if (extension.equals("webm")) return "video/webm";
        if (extension.equals("avi")) return "video/x-msvideo";
        if (extension.equals("mov")) return "video/quicktime";
        if (extension.equals("ts")) return "video/mp2t";
        if (extension.equals("m3u8")) return "application/vnd.apple.mpegurl";
        return "video/mp4";
    }

    /** The file type from a name or address, ignoring anything after '?'. mp4 if it is not recognised. */
    static String extension(String name) {
        Matcher m = Pattern.compile("\\.(mp4|m4v|mkv|webm|avi|mov|ts|m3u8)$").matcher(name.split("[?#]")[0].toLowerCase(Locale.ROOT));
        return m.find() ? m.group(1) : "mp4";
    }

    static Item remote(String address) { return remote(address, null); }

    /** headers are sent to the website, for sites that only serve their own visitors. */
    static Item remote(final String address, final Map<String, String> headers) {
        return new Item() {
            public Part open(long from, long to) throws IOException {
                HttpURLConnection c = connect(address, "bytes=" + from + "-" + (to < 0 ? "" : String.valueOf(to)), headers);
                int code = c.getResponseCode();
                if (code != 200 && code != 206) throw new IOException("The video link replied " + code);
                Part p = new Part();
                p.in = c.getInputStream();
                p.start = from;
                if (code == 206) {
                    String range = c.getHeaderField("Content-Range");
                    if (range != null && range.matches(".*/\\d+")) p.total = Long.parseLong(range.substring(range.indexOf('/') + 1));
                } else {
                    // This server ignores ranges, so read up to the place that was asked for.
                    String length = c.getHeaderField("Content-Length");
                    if (length != null) p.total = Long.parseLong(length);
                    skip(p.in, from);
                }
                return p;
            }
        };
    }

    /** Opens a web address, following redirects, including ones between http and https. */
    static HttpURLConnection connect(String address, String range) throws IOException { return connect(address, range, null); }

    static HttpURLConnection connect(String address, String range, Map<String, String> headers) throws IOException {
        for (int i = 0; i < 6; i++) {
            URL url = new URL(address);
            if (!url.getProtocol().equals("http") && !url.getProtocol().equals("https"))
                throw new IOException("Only http and https links can be played.");
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) SamTVRemote");
            c.setRequestProperty("Accept-Encoding", "identity");
            if (headers != null)
                for (Map.Entry<String, String> h : headers.entrySet()) {
                    // A site's cookie is only ever sent back to that site.
                    if (h.getKey().equals("Cookie-Host")) continue;
                    if (h.getKey().equals("Cookie") && !url.getHost().equals(headers.get("Cookie-Host"))) continue;
                    c.setRequestProperty(h.getKey(), h.getValue());
                }
            if (range != null) c.setRequestProperty("Range", range);
            int code = c.getResponseCode();
            if (code < 300 || code >= 400 || c.getHeaderField("Location") == null) return c;
            address = new URL(url, c.getHeaderField("Location")).toString();
            c.disconnect();
        }
        throw new IOException("The link redirects too many times.");
    }

    static void skip(InputStream in, long count) throws IOException {
        byte[] buffer = new byte[65536];
        while (count > 0) {
            int n = in.read(buffer, 0, (int) Math.min(buffer.length, count));
            if (n < 0) throw new EOFException();
            count -= n;
        }
    }

    private void serve(Socket client) {
        Part part = null;
        try {
            client.setSoTimeout(15000);
            InetAddress from = client.getInetAddress();
            if (!from.isLoopbackAddress() && !from.getHostAddress().equals(allowed)) return;
            BufferedReader r = new BufferedReader(new InputStreamReader(client.getInputStream(), "ISO-8859-1"));
            String request = r.readLine();
            if (request == null) return;
            long start = 0, end = -1;
            boolean ranged = false;
            String line;
            while ((line = r.readLine()) != null && line.length() > 0) {
                Matcher m = Pattern.compile("(?i)range:\\s*bytes=(\\d+)-(\\d*).*").matcher(line);
                if (!m.matches()) continue;
                ranged = true;
                start = Long.parseLong(m.group(1));
                if (m.group(2).length() > 0) end = Long.parseLong(m.group(2));
            }
            String[] words = request.split(" ");
            OutputStream out = client.getOutputStream();
            Item item = words.length > 1 ? items.get(words[1]) : null;
            if (item == null) { out.write("HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n".getBytes("ISO-8859-1")); return; }
            boolean head = words[0].equals("HEAD");
            try { part = item.open(start, head ? start : end); }
            catch (IOException e) { out.write("HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".getBytes("ISO-8859-1")); return; }
            long last = end >= 0 ? end : part.total - 1;
            if (part.total >= 0) last = Math.min(last, part.total - 1);
            long length = last >= 0 ? last - start + 1 : -1;
            StringBuilder h = new StringBuilder();
            boolean partial = ranged && part.total >= 0;
            h.append(partial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
            h.append("Content-Type: ").append(types.get(words[1])).append("\r\nAccept-Ranges: bytes\r\n");
            if (partial) h.append("Content-Range: bytes ").append(start).append('-').append(last).append('/').append(part.total).append("\r\n");
            if (length >= 0) h.append("Content-Length: ").append(length).append("\r\n");
            if (subtitles.containsKey(words[1])) h.append("CaptionInfo.sec: ").append(subtitles.get(words[1])).append("\r\n");
            h.append("transferMode.dlna.org: Streaming\r\n")
                    .append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                    .append("Connection: close\r\n\r\n");
            out.write(h.toString().getBytes("ISO-8859-1"));
            if (head) return;
            byte[] buffer = new byte[65536];
            long left = length < 0 ? Long.MAX_VALUE : length;
            long sent = 0;
            int retries = 0;
            while (left > 0) {
                int n;
                try { n = part.in.read(buffer, 0, (int) Math.min(buffer.length, left)); }
                catch (IOException e) { n = -2; }
                if (n >= 0) {
                    out.write(buffer, 0, n);
                    left -= n;
                    sent += n;
                    retries = 0;
                    continue;
                }
                // A website drops a connection the TV has not read from for a while: carry on from the same place.
                if (length < 0 || ++retries > 4) break;
                try { part.in.close(); } catch (IOException ignored) {}
                try { part = item.open(start + sent, end); }
                catch (IOException e) { Thread.sleep(1000); }
            }
        } catch (Exception ignored) {
            // The TV drops the connection whenever it jumps to another place in the video.
        } finally {
            if (part != null) try { part.in.close(); } catch (IOException ignored) {}
            try { client.close(); } catch (IOException ignored) {}
        }
    }
}
