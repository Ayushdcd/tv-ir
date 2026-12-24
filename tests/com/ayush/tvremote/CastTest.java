package com.ayush.tvremote;

import java.io.*;
import java.net.*;
import java.util.List;

public class CastTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) throws Exception {
        final byte[] video = new byte[300000];
        for (int i = 0; i < video.length; i++) video[i] = (byte) (i * 7);
        CastServer server = new CastServer();
        String path = server.add("192.168.1.9", "mp4", new CastServer.Item() {
            public CastServer.Part open(long from, long to) throws IOException {
                CastServer.Part p = new CastServer.Part();
                p.in = new ByteArrayInputStream(video);
                CastServer.skip(p.in, from);
                p.start = from;
                p.total = video.length;
                return p;
            }
        });
        String base = "http://127.0.0.1:" + server.port();
        fetch(base + path, null, 200, video, 0, video.length);
        fetch(base + path, "bytes=1000-1999", 206, video, 1000, 1000);
        fetch(base + path, "bytes=299000-", 206, video, 299000, 1000);
        check(CastServer.connect(base + "/wrong", null).getResponseCode() == 404, "unknown path");

        // Passing on a remote video: the first server acts as the internet.
        String second = server.add("192.168.1.9", "mp4", CastServer.remote(base + path));
        fetch(base + second, "bytes=5000-5099", 206, video, 5000, 100);
        fetch(base + second, null, 200, video, 0, video.length);
        check(PageVideo.find(base + second).equals(java.util.Collections.singletonList(base + second)), "direct link");

        List<String> found = PageVideo.extract("<video controls><source src='/a/movie.mp4?k=1&amp;e=2'></video>"
                + "<script>var f=\"https:\\/\\/cdn.example.com\\/b.m3u8\";</script><a href=\"notes.txt\">x</a>", "https://example.com/p/page");
        check(found.size() == 2 && found.get(0).equals("https://example.com/a/movie.mp4?k=1&e=2")
                && found.get(1).equals("https://cdn.example.com/b.m3u8"), "page: " + found);
        check("dQw4w9WgXcQ".equals(PageVideo.youtubeId("https://youtu.be/dQw4w9WgXcQ")), "youtu.be");
        check("dQw4w9WgXcQ".equals(PageVideo.youtubeId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3")), "watch");
        check(PageVideo.youtubeId("https://example.com/watch?v=dQw4w9WgXcQ") == null, "not youtube");
        String link = "https://host.example/ff_get/1/My.Film.%5BX%5D.mp4?st=abc&e=1";
        check(PageVideo.title(link).equals("My.Film.[X].mp4") && CastServer.extension(link).equals("mp4"), "names");
        check(CastServer.extension("a.MKV").equals("mkv"), "mkv");
        System.out.println("casting ok");
        System.exit(0);
    }

    static void fetch(String url, String range, int code, byte[] all, int from, int length) throws IOException {
        HttpURLConnection c = CastServer.connect(url, range);
        check(c.getResponseCode() == code, range + " gave " + c.getResponseCode());
        DataInputStream in = new DataInputStream(c.getInputStream());
        byte[] got = new byte[length];
        in.readFully(got);
        check(in.read() < 0, "too long");
        for (int i = 0; i < length; i++) check(got[i] == all[from + i], "byte " + i);
    }
}
