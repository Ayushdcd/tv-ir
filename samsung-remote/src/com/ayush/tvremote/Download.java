package com.ayush.tvremote;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Saves a video on the phone. A stream (.m3u8) is a list of short pieces, which are joined into one file
 * the TV can play and seek in. Protected (encrypted) streams are refused.
 */
class Download {
    interface Progress {
        /** percent is -1 if the size is unknown. False cancels. */
        boolean update(int percent, long bytes);
    }

    /** Downloads into folder and returns the finished file. */
    static File save(String address, Map<String, String> headers, File folder, String name, Progress progress) throws IOException {
        List<String> pieces = new ArrayList<String>();
        String extension = CastServer.extension(address);
        if (extension.equals("m3u8")) {
            String list = text(address, headers);
            List<String[]> variants = PageVideo.variants(list, address);
            checkSound(list);
            if (!variants.isEmpty()) {
                address = variants.get(0)[1];
                list = text(address, headers);
            }
            pieces = pieces(list, address);
            extension = list.contains("#EXT-X-MAP:") ? "mp4" : "ts";
        } else pieces.add(address);

        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not make the download folder.");
        String clean = name.replaceAll("\\.(mp4|m4v|mkv|webm|mov|ts|m3u8)$", "").replaceAll("[^\\p{L}\\p{N} ._-]", "_");
        clean = clean.substring(0, Math.min(60, clean.length()));
        File done = new File(folder, clean + "-" + Integer.toHexString(address.hashCode()) + "." + extension);
        File part = new File(folder, done.getName() + ".part");
        boolean finished = false;
        OutputStream out = new FileOutputStream(part);
        try {
            long bytes = 0;
            byte[] buffer = new byte[65536];
            for (int i = 0; i < pieces.size(); i++) {
                HttpURLConnection c = CastServer.connect(pieces.get(i), null, headers);
                try {
                    if (c.getResponseCode() != 200 && c.getResponseCode() != 206)
                        throw new IOException("The website refused it (" + c.getResponseCode() + ").");
                    String length = c.getHeaderField("Content-Length");
                    long total = length == null ? -1 : Long.parseLong(length);
                    if (total > folder.getUsableSpace() && folder.getUsableSpace() > 0)
                        throw new IOException("Not enough free space on the phone.");
                    InputStream in = c.getInputStream();
                    long got = 0;
                    int n;
                    while ((n = in.read(buffer)) >= 0) {
                        out.write(buffer, 0, n);
                        got += n;
                        bytes += n;
                        int percent = pieces.size() > 1 ? i * 100 / pieces.size() : total > 0 ? (int) (got * 100 / total) : -1;
                        if (!progress.update(percent, bytes)) throw new IOException("Download cancelled.");
                    }
                    if (total >= 0 && got < total) throw new IOException("The download stopped part way. Try again.");
                } finally { c.disconnect(); }
            }
            out.close();
            if (!part.renameTo(done)) throw new IOException("Could not save the file.");
            finished = true;
            return done;
        } finally {
            if (!finished) {
                try { out.close(); } catch (IOException ignored) {}
                part.delete();
            }
        }
    }

    private static String text(String address, Map<String, String> headers) throws IOException {
        return new String(PageVideo.download(address, headers, 4000000), "UTF-8");
    }

    private static void checkSound(String master) throws IOException {
        if (Pattern.compile("(?m)^#EXT-X-MEDIA:(?=.*TYPE=AUDIO)(?=.*URI=)").matcher(master).find())
            throw new IOException("This stream keeps its sound separately, which is not supported.");
    }

    /** The addresses of a stream's pieces, in order. */
    static List<String> pieces(String playlist, String base) throws IOException {
        if (Pattern.compile("(?m)^#EXT-X-KEY:(?!.*METHOD=NONE)").matcher(playlist).find())
            throw new IOException("This stream is protected, so it cannot be downloaded.");
        if (playlist.contains("#EXT-X-BYTERANGE")) throw new IOException("This kind of stream is not supported.");
        if (!playlist.contains("#EXT-X-ENDLIST")) throw new IOException("This is a live stream, so it has no end to download.");
        List<String> out = new ArrayList<String>();
        for (String line : playlist.split("\\r?\\n")) {
            line = line.trim();
            Matcher map = Pattern.compile("^#EXT-X-MAP:.*URI=\"([^\"]+)\"").matcher(line);
            if (map.find()) out.add(new URL(new URL(base), map.group(1)).toString());
            else if (line.length() > 0 && !line.startsWith("#")) out.add(new URL(new URL(base), line).toString());
        }
        if (out.isEmpty()) throw new IOException("The stream list is empty.");
        return out;
    }
}
