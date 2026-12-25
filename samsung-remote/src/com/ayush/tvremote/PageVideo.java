package com.ayush.tvremote;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a link into video addresses. A direct video link is returned as it is; a web page is searched for
 * the video files it names. Pages that build their player with scripts or protect it will give nothing.
 */
class PageVideo {
    static List<String> find(String address) throws IOException { return find(address, new HashMap<String, String>()); }

    /** Fills headers with what the site expects when a video found on its page is asked for. */
    static List<String> find(String address, Map<String, String> headers) throws IOException {
        return find(address, headers, new HashMap<String, String>());
    }

    /** Also puts the page's "title" and "image" into about, where the page gives them. */
    static List<String> find(String address, Map<String, String> headers, Map<String, String> about) throws IOException {
        List<String> found = new ArrayList<String>();
        read(address, found, headers, about, 1);
        sort(found);
        return found;
    }

    /** Short preview clips go last; otherwise the best quality comes first. */
    static void sort(List<String> found) {
        Collections.sort(found, new Comparator<String>() {
            public int compare(String a, String b) { return rank(b) - rank(a); }
        });
    }

    private static int rank(String address) {
        String path = address.split("[?#]")[0].toLowerCase(Locale.ROOT);
        String q = quality(address);
        int height = q.length() > 0 ? Integer.parseInt(q.substring(0, q.length() - 1)) : 1;
        // Many TVs cannot play AV1, so the same video in another format goes first.
        if (path.contains(".av1.")) height -= 5000;
        return path.matches(".*(_fb\\.mp4|\\.t\\.mp4|\\.t\\.av1\\.mp4|preview|thumb|trailer|teaser).*") ? height - 10000 : height;
    }

    private static void read(String address, List<String> found, Map<String, String> headers, Map<String, String> about, int depth)
            throws IOException {
        HttpURLConnection c = CastServer.connect(address, null, headers);
        try {
            if (c.getResponseCode() / 100 != 2) throw new IOException("The link replied " + c.getResponseCode() + ". It may have expired.");
            String type = String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);
            if (!type.contains("html")) {
                found.add(address);
                return;
            }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while (out.size() < 2000000 && (n = in.read(buffer)) >= 0) out.write(buffer, 0, n);
            String html = out.toString("UTF-8");
            String base = c.getURL().toString();
            headers.put("Referer", base);
            StringBuilder cookies = new StringBuilder();
            for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet())
                if ("Set-Cookie".equalsIgnoreCase(h.getKey()))
                    for (String v : h.getValue()) cookies.append(cookies.length() > 0 ? "; " : "").append(v.split(";")[0]);
            if (cookies.length() > 0) {
                headers.put("Cookie", cookies.toString());
                headers.put("Cookie-Host", c.getURL().getHost());
            }
            for (String v : extract(html, base)) if (!found.contains(v)) found.add(v);
            // Only the outer page describes itself, not the frames inside it.
            if (depth > 0) describe(html, base, about);
            // Players are often inside a frame.
            if (found.isEmpty() && depth > 0) {
                Matcher m = Pattern.compile("(?is)<iframe[^>]+?\\ssrc\\s*=\\s*[\"']([^\"']+)[\"']").matcher(html);
                for (int i = 0; i < 3 && m.find(); i++) {
                    try { read(new URL(new URL(base), m.group(1).replace("&amp;", "&")).toString(), found, headers, about, depth - 1); }
                    catch (IOException ignored) {}
                }
            }
        } finally { c.disconnect(); }
    }

    /** The quality a link names, such as "720p", or "" if it names none. */
    static String quality(String address) {
        Matcher m = Pattern.compile("(?i)(?<![0-9])(2160|1440|1080|720|480|360|240|144)p?(?![0-9a-z])").matcher(address.split("[?#]")[0]);
        return m.find() ? m.group(1) + "p" : "";
    }

    static String label(String address) {
        String q = quality(address);
        return (q.length() > 0 ? q + "  " : "") + title(address);
    }

    /** The qualities listed by an HLS master playlist as {label, address}, best first. Empty for other playlists. */
    static List<String[]> variants(String playlist, String base) {
        List<String[]> out = new ArrayList<String[]>();
        final Map<String[], Long> rate = new IdentityHashMap<String[], Long>();
        String info = null;
        for (String line : playlist.split("\\r?\\n")) {
            line = line.trim();
            if (line.startsWith("#EXT-X-STREAM-INF:")) info = line;
            else if (info != null && line.length() > 0 && !line.startsWith("#")) {
                Matcher size = Pattern.compile("RESOLUTION=\\d+x(\\d+)").matcher(info);
                Matcher band = Pattern.compile("[:,]BANDWIDTH=(\\d+)").matcher(info);
                long bits = band.find() ? Long.parseLong(band.group(1)) : 0;
                String label = size.find() ? size.group(1) + "p" : bits / 1000 + " kbps";
                try {
                    String[] v = {label, new URL(new URL(base), line).toString()};
                    rate.put(v, bits);
                    out.add(v);
                } catch (MalformedURLException ignored) {}
                info = null;
            }
        }
        Collections.sort(out, new Comparator<String[]>() {
            public int compare(String[] a, String[] b) { return rate.get(b).compareTo(rate.get(a)); }
        });
        return out;
    }

    static byte[] download(String address, Map<String, String> headers, int limit) throws IOException {
        HttpURLConnection c = CastServer.connect(address, null, headers);
        try {
            if (c.getResponseCode() / 100 != 2) throw new IOException("The link replied " + c.getResponseCode() + ".");
            return read(c.getInputStream(), limit);
        } finally { c.disconnect(); }
    }

    static byte[] read(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) >= 0) {
            out.write(buffer, 0, n);
            if (out.size() > limit) throw new IOException("The file is too large.");
        }
        return out.toByteArray();
    }

    static void describe(String html, String base, Map<String, String> about) {
        String title = meta(html, "og:title");
        if (title.length() == 0) {
            Matcher m = Pattern.compile("(?is)<title[^>]*>(.*?)</title>").matcher(html);
            if (m.find()) title = m.group(1);
        }
        title = title.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replaceAll("\\s+", " ").trim();
        if (title.length() > 0) about.put("title", title);
        String image = meta(html, "og:image");
        if (image.length() > 0) try { about.put("image", new URL(new URL(base), image.replace("&amp;", "&")).toString()); }
        catch (MalformedURLException ignored) {}
    }

    private static String meta(String html, String property) {
        Matcher tag = Pattern.compile("(?is)<meta\\s[^>]*>").matcher(html);
        while (tag.find()) {
            if (!Pattern.compile("(?i)(property|name)\\s*=\\s*[\"']" + property + "[\"']").matcher(tag.group()).find()) continue;
            Matcher content = Pattern.compile("(?is)content\\s*=\\s*([\"'])(.*?)\\1").matcher(tag.group());
            if (content.find()) return content.group(2);
        }
        return "";
    }

    /** Video addresses named anywhere in a page. */
    static List<String> extract(String html, String base) {
        String text = html.replace("\\/", "/").replace("\\u0026", "&");
        String[] patterns = {
                "(?is)<(?:video|source)\\b[^>]*?\\ssrc\\s*=\\s*[\"']([^\"']+)[\"']",
                "(?is)<meta[^>]+?(?:property|name)\\s*=\\s*[\"']og:video(?::url|:secure_url)?[\"'][^>]*?content\\s*=\\s*[\"']([^\"']+)[\"']",
                "(?i)[\"']([^\"'<>\\s]+\\.(?:mp4|m4v|mkv|webm|mov|m3u8)(?:\\?[^\"'<>\\s]*)?)[\"']"};
        Set<String> out = new LinkedHashSet<String>();
        for (String pattern : patterns) {
            Matcher m = Pattern.compile(pattern).matcher(text);
            while (m.find() && out.size() < 20) {
                String v = m.group(1).replace("&amp;", "&");
                // og:video can point at another web page holding a player.
                // _TPL_ marks an address the page's player has yet to fill in.
                if (v.startsWith("blob:") || v.startsWith("data:") || v.contains("/embed/") || v.contains("_TPL_")) continue;
                try {
                    URL u = new URL(new URL(base), v);
                    if (u.getProtocol().startsWith("http")) out.add(u.toString());
                } catch (MalformedURLException ignored) {}
            }
        }
        return new ArrayList<String>(out);
    }

    /** The video ID if this is a YouTube link, which is played in the TV's YouTube app instead; otherwise null. */
    static String youtubeId(String address) {
        Matcher m = Pattern.compile("(?i)^https?://(?:(?:www\\.|m\\.)?youtube\\.com/(?:watch\\?(?:[^#]*&)?v=|shorts/|live/)|youtu\\.be/)([A-Za-z0-9_-]{11})")
                .matcher(address.trim());
        return m.find() ? m.group(1) : null;
    }

    /** A short name for a link: its file name. */
    static String title(String address) {
        String path = address.split("[?#]")[0];
        while (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        String name = path.substring(path.lastIndexOf('/') + 1);
        try { name = URLDecoder.decode(name.replace("+", "%2B"), "UTF-8"); }
        catch (Exception ignored) {}
        return name.length() > 0 ? name : address;
    }
}
