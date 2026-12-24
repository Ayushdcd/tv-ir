package com.ayush.tvremote;

import java.io.*;
import java.net.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tells the TV's built-in media player (DLNA / UPnP AVTransport) to play a video address. */
class Dlna {
    private static final String SERVICE = "urn:schemas-upnp-org:service:AVTransport:1";

    private static String control, controlFor;

    private static synchronized String control(String tvIp) throws IOException {
        if (!tvIp.equals(controlFor)) {
            control = controlUrl(description(tvIp));
            controlFor = tvIp;
        }
        return control;
    }

    /** Forgets the TV's address for its player, after a failure. */
    private static synchronized void forget() { controlFor = null; }

    /** subtitleUrl may be null. */
    static void play(String tvIp, String videoUrl, String title, String mime, String subtitleUrl) throws Exception {
        forget();
        String control = control(tvIp);
        try { soap(control, "Stop", ""); } catch (IOException ignored) {}
        String didl = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" "
                + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\" xmlns:sec=\"http://www.sec.co.kr/\">"
                + "<item id=\"0\" parentID=\"-1\" restricted=\"1\"><dc:title>" + escape(title) + "</dc:title>"
                + "<upnp:class>object.item.videoItem</upnp:class>"
                + "<res protocolInfo=\"http-get:*:" + mime + ":DLNA.ORG_OP=01\">" + escape(videoUrl) + "</res>" + captions(subtitleUrl) + "</item></DIDL-Lite>";
        soap(control, "SetAVTransportURI",
                "<CurrentURI>" + escape(videoUrl) + "</CurrentURI><CurrentURIMetaData>" + escape(didl) + "</CurrentURIMetaData>");
        soap(control, "Play", "<Speed>1</Speed>");
    }

    private static String captions(String url) {
        if (url == null) return "";
        String u = escape(url);
        return "<sec:CaptionInfo sec:type=\"srt\">" + u + "</sec:CaptionInfo><sec:CaptionInfoEx sec:type=\"srt\">" + u
                + "</sec:CaptionInfoEx><res protocolInfo=\"http-get:*:text/srt:*\">" + u + "</res>";
    }

    static void stop(String tvIp) throws Exception { soap(control(tvIp), "Stop", ""); }

    static void pause(String tvIp) throws Exception { soap(control(tvIp), "Pause", ""); }

    static void resume(String tvIp) throws Exception { soap(control(tvIp), "Play", "<Speed>1</Speed>"); }

    static void seek(String tvIp, int seconds) throws Exception {
        soap(control(tvIp), "Seek", "<Unit>REL_TIME</Unit><Target>" + Subtitles.clock(seconds) + "</Target>");
    }

    /** {seconds played, length in seconds}; zeros where the TV does not know. */
    static int[] position(String tvIp) throws Exception {
        String xml = soap(control(tvIp), "GetPositionInfo", "");
        return new int[]{Subtitles.seconds(tag(xml, "RelTime")), Subtitles.seconds(tag(xml, "TrackDuration"))};
    }

    /** PLAYING, PAUSED_PLAYBACK, STOPPED, TRANSITIONING and so on. */
    static String state(String tvIp) throws Exception { return tag(soap(control(tvIp), "GetTransportInfo", ""), "CurrentTransportState"); }

    private static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + name + ">([^<]*)</" + name + ">").matcher(xml);
        return m.find() ? m.group(1) : "";
    }


    /** Where the TV describes its media player. Asks the TV, then falls back to Samsung's usual address. */
    private static String description(String tvIp) throws IOException {
        SamsungWifi.checkLocal(tvIp);
        DatagramSocket s = new DatagramSocket();
        try {
            byte[] q = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\n"
                    + "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n").getBytes("UTF-8");
            s.send(new DatagramPacket(q, q.length, InetAddress.getByName(tvIp), 1900));
            s.send(new DatagramPacket(q, q.length, InetAddress.getByName("239.255.255.250"), 1900));
            long end = System.currentTimeMillis() + 2000;
            byte[] buffer = new byte[2048];
            while (System.currentTimeMillis() < end) {
                s.setSoTimeout((int) Math.max(1, end - System.currentTimeMillis()));
                DatagramPacket p = new DatagramPacket(buffer, buffer.length);
                s.receive(p);
                if (!p.getAddress().getHostAddress().equals(tvIp)) continue;
                Matcher m = Pattern.compile("(?im)^location:\\s*(\\S+)").matcher(new String(buffer, 0, p.getLength(), "UTF-8"));
                if (m.find()) return m.group(1);
            }
        } catch (IOException ignored) {
        } finally { s.close(); }
        return "http://" + tvIp + ":9197/dmr";
    }

    static String controlUrl(String description) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(description).openConnection();
        c.setConnectTimeout(4000);
        c.setReadTimeout(6000);
        String xml;
        try {
            if (c.getResponseCode() != 200) throw new IOException();
            xml = read(c.getInputStream());
        } catch (IOException e) {
            throw new IOException("The TV's media player did not answer. Check that the TV is on.");
        }
        for (String service : xml.split("<service>")) {
            Matcher m = Pattern.compile("<controlURL>\\s*([^<\\s]+)\\s*</controlURL>").matcher(service);
            if (service.contains("service:AVTransport") && m.find()) return new URL(new URL(description), m.group(1)).toString();
        }
        throw new IOException("This TV does not accept videos from a phone.");
    }

    private static String soap(String control, String action, String arguments) throws IOException {
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:" + action + " xmlns:u=\"" + SERVICE
                + "\"><InstanceID>0</InstanceID>" + arguments + "</u:" + action + "></s:Body></s:Envelope>";
        HttpURLConnection c = (HttpURLConnection) new URL(control).openConnection();
        c.setConnectTimeout(4000);
        c.setReadTimeout(15000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
        c.setRequestProperty("SOAPACTION", "\"" + SERVICE + "#" + action + "\"");
        c.getOutputStream().write(body.getBytes("UTF-8"));
        int code = c.getResponseCode();
        if (code / 100 == 2) return read(c.getInputStream());
        InputStream error = c.getErrorStream();
        Matcher m = Pattern.compile("<errorDescription>([^<]*)</errorDescription>").matcher(error == null ? "" : read(error));
        throw new IOException("TV refused to " + action + ": " + (m.find() ? m.group(1) : "error " + code));
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while (out.size() < 500000 && (n = in.read(buffer)) >= 0) out.write(buffer, 0, n);
        in.close();
        return out.toString("UTF-8");
    }

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
