package com.ayush.tvremote;

import java.io.IOException;
import java.net.*;
import java.util.*;

/** Finds Samsung TVs with an SSDP M-SEARCH. */
class Ssdp {
    static final String TARGET = "urn:samsung.com:device:RemoteControlReceiver:1";

    /** IP addresses of replies that are a Samsung remote receiver, or otherwise identify as Samsung. */
    static Set<String> search(int millis) throws IOException {
        Set<String> found = new LinkedHashSet<String>();
        DatagramSocket socket = new DatagramSocket();
        try {
            InetAddress group = InetAddress.getByName("239.255.255.250");
            for (String target : new String[]{TARGET, "ssdp:all"}) {
                byte[] q = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: "
                        + target + "\r\n\r\n").getBytes("UTF-8");
                socket.send(new DatagramPacket(q, q.length, group, 1900));
            }
            long end = System.currentTimeMillis() + millis;
            byte[] buffer = new byte[2048];
            while (true) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                socket.setSoTimeout((int) left);
                DatagramPacket p = new DatagramPacket(buffer, buffer.length);
                try { socket.receive(p); } catch (SocketTimeoutException e) { break; }
                if (isSamsung(new String(p.getData(), 0, p.getLength(), "UTF-8")) && p.getAddress().isSiteLocalAddress())
                    found.add(p.getAddress().getHostAddress());
            }
        } finally { socket.close(); }
        return found;
    }

    static boolean isSamsung(String reply) {
        String r = reply.toLowerCase(Locale.ROOT);
        return r.contains("samsung");
    }
}
