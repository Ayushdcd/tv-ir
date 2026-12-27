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
        check(PageVideo.quality("https://a.example/v/film_720p.mp4?x=1080").equals("720p"), "quality");
        check(PageVideo.quality("https://a.example/1080/index.m3u8").equals("1080p"), "quality folder");
        check(PageVideo.quality(link).equals(""), "no quality");
        List<String[]> v = PageVideo.variants("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360\nlow.m3u8\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080\nhi/index.m3u8\n", "https://e.example/m/master.m3u8");
        check(v.size() == 2 && v.get(0)[0].equals("1080p") && v.get(1)[1].equals("https://e.example/m/low.m3u8"), "variants");
        String srt = new String(Subtitles.toSrt("WEBVTT\n\n00:01.000 --> 00:02.500 line:80%\n<i>\u0D28\u0D2E</i>\n".getBytes("UTF-8")), "UTF-8");
        check(srt.startsWith("\uFEFF1\r\n00:00:01,000 --> 00:00:02,500\r\n\u0D28\u0D2E\r\n"), srt);
        check(Subtitles.clock(3725).equals("1:02:05") && Subtitles.seconds("01:02:05.000") == 3725 && Subtitles.seconds("NOT_IMPLEMENTED") == 0, "clock");
        // A stream is joined from its pieces; protected and live ones are refused.
        String list = "#EXTM3U\n#EXTINF:4,\n" + path.substring(1) + "\n#EXTINF:4,\n" + path.substring(1) + "\n#EXT-X-ENDLIST\n";
        String stream = server.add("192.168.1.9", "m3u8", CastServer.bytes(list.getBytes("UTF-8")));
        String master = server.add("192.168.1.9", "m3u8", CastServer.bytes(
                ("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=2x2\n" + base + stream + "\n").getBytes("UTF-8")));
        check(Download.pieces(list, base + "/x.m3u8").size() == 2, "pieces");
        File folder = new File("build/tests/videos");
        String relative = list.replace(path.substring(1), base + path);
        String full = server.add("192.168.1.9", "m3u8", CastServer.bytes(relative.getBytes("UTF-8")));
        File saved = Download.save(base + full, null, folder, "a/b?.m3u8", new Download.Progress() {
            public boolean update(int percent, long bytes) { return true; }
        });
        check(saved.length() == 2L * video.length && saved.getName().endsWith(".ts") && saved.getName().startsWith("a_b_"), saved.getName());
        for (String bad : new String[]{"#EXT-X-KEY:METHOD=AES-128,URI=\"k\"\na.ts\n#EXT-X-ENDLIST", "a.ts\n"}) {
            try { Download.pieces(bad, base + "/x"); throw new AssertionError("accepted " + bad); }
            catch (IOException expected) {}
        }
        saved.delete();
        List<String> order = new java.util.ArrayList<String>(java.util.Arrays.asList(
                "https://e.example/360P_1_fb.mp4", "https://e.example/240p.mp4", "https://e.example/1080/master.m3u8"));
        PageVideo.sort(order);
        check(order.get(0).contains("1080") && order.get(2).contains("_fb"), "order " + order);
        java.util.Map<String, String> about = new java.util.HashMap<String, String>();
        PageVideo.describe("<title>x</title><meta content='A &amp; B' property='og:title'><meta property=\"og:image\" content=\"/i.jpg\">",
                "https://e.example/p/q", about);
        check("A & B".equals(about.get("title")) && "https://e.example/i.jpg".equals(about.get("image")), "about " + about);
        check(Zones.at(0, 0, 100) == Zones.OK && Zones.at(0, -70, 100) == Zones.UP && Zones.at(0, 70, 100) == Zones.DOWN
                && Zones.at(-70, 5, 100) == Zones.LEFT && Zones.at(70, -5, 100) == Zones.RIGHT && Zones.at(90, 90, 100) == Zones.NONE, "zones");
        // Patches land at the right place however the stream is cut up.
        CastServer.Item changed = Tracks.patched(CastServer.bytes(video),
                java.util.Collections.singletonList(new Tracks.Patch(70000, new byte[]{1, 2, 3, 4})));
        CastServer.Part part = changed.open(70002, -1);
        check(part.in.read(new byte[1]) == 1, "read");
        byte[] next = new byte[2];
        new DataInputStream(part.in).readFully(next);
        check(next[0] == 4 && next[1] == video[70004], "patched");
        check(Tracks.languageName("mal").equals("Malayalam") && Tracks.languageName("ta").equals("Tamil"), "language");
        // An ad is muted, skipped once the TV allows it, and the sound comes back as it was.
        AdSkipper a = new AdSkipper();
        a.event("onVolumeChanged", "\"volume\":\"40\",\"muted\":\"false\"", 1000);
        a.event("onVolumeChanged", "\"volume\":\"0\",\"muted\":\"false\"", 1500);
        check(a.event("onAdStateChange", "\"adState\":\"1\",\"isSkipEnabled\":\"false\"", 1600).toString()
                .equals("[setVolume&req0_volume=40&req0_muted=true]"), "mute");
        check(a.event("adPlaying", "\"isSkipEnabled\":\"true\"", 7000).toString()
                .equals("[skipAd, setVolume&req0_volume=40&req0_muted=false]"), "skip");
        check(a.event("onStateChange", "\"state\":\"1\",\"currentTime\":\"0\"", 8000).isEmpty(), "quiet after");
        // A sponsor part is jumped over when playback reaches it, but not while paused.
        AdSkipper b = new AdSkipper();
        b.event("nowPlaying", "\"videoId\":\"abc\",\"state\":\"1\",\"currentTime\":\"5\"", 1000);
        check(b.wanted().equals("abc") && b.wanted().length() == 0, "look up once");
        b.segments("abc", java.util.Collections.singletonList(new double[]{10, 40.5}));
        check(b.tick(3000).isEmpty(), "before the part");
        check(b.tick(6500).toString().equals("[seekTo&req0_newTime=40.5]"), "jump");
        b.event("onStateChange", "\"state\":\"2\",\"currentTime\":\"15\"", 20000);
        check(b.tick(21000).isEmpty(), "paused");
        // A website that drops the connection half way does not cut the TV off.
        final int[] opens = {0};
        final CastServer.Item whole = CastServer.bytes(video);
        String flaky = CastServer.get().add("127.0.0.1", "mp4", new CastServer.Item() {
            public CastServer.Part open(long from, long to) throws java.io.IOException {
                CastServer.Part p = whole.open(from, to);
                if (opens[0]++ == 0) p.in = new java.io.ByteArrayInputStream(java.util.Arrays.copyOfRange(video, (int) from, (int) from + 1000));
                return p;
            }
        });
        java.net.HttpURLConnection fc = (java.net.HttpURLConnection) new java.net.URL("http://127.0.0.1:" + CastServer.get().port() + flaky).openConnection();
        byte[] all = new byte[video.length];
        new DataInputStream(fc.getInputStream()).readFully(all);
        check(java.util.Arrays.equals(all, video) && opens[0] == 2, "resumed");
        CastServer.shutdown();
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
