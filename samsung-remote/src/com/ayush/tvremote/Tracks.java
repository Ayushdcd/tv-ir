package com.ayush.tvremote;

import java.io.*;
import java.util.*;

/**
 * Lets one audio language of an MKV or MP4 file be chosen. The TV cannot be told which track to play, so
 * the phone blanks out the headers of the others as it passes the file on. Nothing changes length, so
 * seeking still works, and the file itself is left alone.
 */
class Tracks {
    /** Bytes to write over the file from `offset`. */
    static class Patch {
        final long offset;
        final byte[] bytes;
        Patch(long offset, byte[] bytes) { this.offset = offset; this.bytes = bytes; }
    }

    static class Audio {
        String language = "", name = "", codec = "";
        /** Hides this track. */
        Patch hide;

        String label(int number) {
            String l = languageName(language);
            String text = l.length() > 0 ? l : "Track " + number;
            if (name.length() > 0 && !name.equalsIgnoreCase(text)) text += "  \u00B7  " + name;
            return codec.length() > 0 ? text + "  (" + codec + ")" : text;
        }
    }

    static class Found {
        final List<Audio> audio = new ArrayList<Audio>();
        /** Needed with any choice: a checksum that would no longer match. */
        Patch checksum;

        /** The changes that leave only track number `chosen`. */
        List<Patch> only(int chosen) {
            List<Patch> out = new ArrayList<Patch>();
            if (checksum != null) out.add(checksum);
            for (int i = 0; i < audio.size(); i++) if (i != chosen) out.add(audio.get(i).hide);
            return out;
        }
    }

    private static final long SEGMENT = 0x18538067L, TRACKS = 0x1654AE6BL, CLUSTER = 0x1F43B675L;

    static Found scan(CastServer.Item file) throws IOException {
        byte[] start = read(file, 0, 16);
        Found found = new Found();
        if (start.length >= 4 && number(start, 0, 4) == 0x1A45DFA3L) matroska(file, found);
        else if (start.length >= 8 && new String(start, 4, 4, "ISO-8859-1").equals("ftyp")) mp4(file, found);
        return found;
    }

    private static byte[] read(CastServer.Item file, long offset, int length) throws IOException {
        CastServer.Part p = file.open(offset, offset + length - 1);
        try {
            byte[] out = new byte[length];
            int got = 0, n;
            while (got < length && (n = p.in.read(out, got, length - got)) >= 0) got += n;
            return got == length ? out : Arrays.copyOf(out, got);
        } finally { p.in.close(); }
    }

    private static long number(byte[] b, int at, int length) {
        long v = 0;
        for (int i = 0; i < length; i++) v = v << 8 | (b[at + i] & 0xFF);
        return v;
    }

    /** One EBML element header: {id, size of contents (-1 if not given), length of the header}. */
    private static long[] element(byte[] b, int at) throws IOException {
        if (at >= b.length) throw new EOFException();
        int idLength = Integer.numberOfLeadingZeros(b[at] & 0xFF) - 23;
        if (idLength > 4 || at + idLength >= b.length) throw new IOException("Not a readable video file.");
        long id = number(b, at, idLength);
        int first = b[at + idLength] & 0xFF, sizeLength = Integer.numberOfLeadingZeros(first) - 23;
        if (sizeLength > 8 || at + idLength + sizeLength > b.length) throw new IOException("Not a readable video file.");
        long mask = (1L << (7 * sizeLength)) - 1;
        long size = number(b, at + idLength, sizeLength) & mask;
        return new long[]{id, size == mask ? -1 : size, idLength + sizeLength};
    }

    /** Turns an element of `total` bytes into padding that players skip. */
    private static byte[] padding(long total) {
        if (total < 9) return new byte[]{(byte) 0xEC, (byte) (0x80 | (total - 2))};
        byte[] out = new byte[9];
        out[0] = (byte) 0xEC;
        out[1] = 1;
        long rest = total - 9;
        for (int i = 8; i > 1; i--, rest >>= 8) out[i] = (byte) rest;
        return out;
    }

    private static void matroska(CastServer.Item file, Found found) throws IOException {
        long[] header = element(read(file, 0, 16), 0);
        long at = header[2] + header[1];
        long[] segment = element(read(file, at, 16), 0);
        if (segment[0] != SEGMENT) return;
        at += segment[2];
        for (int i = 0; i < 100; i++) {
            long[] e = element(read(file, at, 16), 0);
            if (e[0] == CLUSTER || e[1] < 0) return;
            if (e[0] == TRACKS) {
                if (e[1] > 1000000) return;
                tracks(read(file, at + e[2], (int) e[1]), at + e[2], found);
                return;
            }
            at += e[2] + e[1];
        }
    }

    private static void tracks(byte[] b, long offset, Found found) throws IOException {
        for (int at = 0; at < b.length; ) {
            long[] e = element(b, at);
            int body = at + (int) e[2], end = body + (int) e[1];
            if (e[1] < 0 || end > b.length) return;
            if (e[0] == 0xBF) found.checksum = new Patch(offset + at, padding(end - at));
            if (e[0] == 0xAE) {
                Audio a = new Audio();
                long type = 0;
                // Matroska takes the language to be English when none is written.
                a.language = "eng";
                String full = "";
                for (int in = body; in < end; ) {
                    long[] c = element(b, in);
                    int from = in + (int) c[2], length = (int) c[1];
                    if (length < 0 || from + length > end) break;
                    String text = new String(b, from, length, "UTF-8").replace("\0", "");
                    if (c[0] == 0x83) type = number(b, from, length);
                    else if (c[0] == 0x22B59C) a.language = text;
                    else if (c[0] == 0x22B59D) full = text;
                    else if (c[0] == 0x536E) a.name = text;
                    else if (c[0] == 0x86) a.codec = text.replaceFirst("^A_", "").replaceFirst("/.*", "");
                    in = from + length;
                }
                if (full.length() > 0) a.language = full.split("-")[0];
                a.hide = new Patch(offset + at, padding(end - at));
                if (type == 2) found.audio.add(a);
            }
            at = end;
        }
    }

    private static void mp4(CastServer.Item file, Found found) throws IOException {
        long at = 0;
        for (int i = 0; i < 100; i++) {
            byte[] h = read(file, at, 16);
            if (h.length < 8) return;
            long size = number(h, 0, 4);
            int header = 8;
            if (size == 1 && h.length == 16) { size = number(h, 8, 8); header = 16; }
            if (new String(h, 4, 4, "ISO-8859-1").equals("moov")) {
                if (size < header || size > 40000000) return;
                byte[] moov = read(file, at + header, (int) size - header);
                for (int[] box : boxes(moov, 0, moov.length, "trak")) track(moov, box, at + header, found);
                return;
            }
            if (size < 8) return;
            at += size;
        }
    }

    /** The boxes of one type directly inside b[from..to], as {start of box, start of contents, end}. */
    private static List<int[]> boxes(byte[] b, int from, int to, String type) throws IOException {
        List<int[]> out = new ArrayList<int[]>();
        for (int at = from; at + 8 <= to; ) {
            long size = number(b, at, 4);
            if (size < 8 || at + size > to) break;
            if (new String(b, at + 4, 4, "ISO-8859-1").equals(type)) out.add(new int[]{at, at + 8, at + (int) size});
            at += (int) size;
        }
        return out;
    }

    private static int[] box(byte[] b, int[] parent, String... path) throws IOException {
        for (String type : path) {
            if (parent == null) return null;
            List<int[]> found = boxes(b, parent[1], parent[2], type);
            parent = found.isEmpty() ? null : found.get(0);
        }
        return parent;
    }

    private static void track(byte[] b, int[] trak, long offset, Found found) throws IOException {
        int[] handler = box(b, trak, "mdia", "hdlr"), header = box(b, trak, "mdia", "mdhd");
        if (handler == null || handler[1] + 12 > handler[2] || !new String(b, handler[1] + 8, 4, "ISO-8859-1").equals("soun")) return;
        Audio a = new Audio();
        if (header != null) {
            // Three letters packed five bits each, after times that are longer in version 1.
            int at = header[1] + (b[header[1]] == 1 ? 32 : 20);
            if (at + 2 <= header[2]) {
                int packed = (int) number(b, at, 2);
                a.language = "" + (char) (((packed >> 10) & 31) + 96) + (char) (((packed >> 5) & 31) + 96) + (char) ((packed & 31) + 96);
            }
        }
        int[] sample = box(b, trak, "mdia", "minf", "stbl", "stsd");
        if (sample != null && sample[1] + 16 <= sample[2]) {
            String kind = new String(b, sample[1] + 12, 4, "ISO-8859-1").trim();
            a.codec = kind.equals("mp4a") ? "AAC" : kind.equals("ac-3") ? "AC3" : kind.equals("ec-3") ? "EAC3" : kind;
        }
        a.hide = new Patch(offset + trak[0] + 4, new byte[]{'f', 'r', 'e', 'e'});
        found.audio.add(a);
    }

    static String languageName(String code) {
        String[][] known = {{"tam", "ta", "Tamil"}, {"mal", "ml", "Malayalam"}, {"tel", "te", "Telugu"}, {"hin", "hi", "Hindi"},
                {"kan", "kn", "Kannada"}, {"eng", "en", "English"}, {"ben", "bn", "Bengali"}, {"mar", "mr", "Marathi"},
                {"kor", "ko", "Korean"}, {"jpn", "ja", "Japanese"}, {"chi", "zho", "zh", "Chinese"}, {"fre", "fra", "fr", "French"},
                {"ger", "deu", "de", "German"}, {"spa", "es", "Spanish"}};
        for (String[] k : known)
            for (int i = 0; i < k.length - 1; i++) if (k[i].equalsIgnoreCase(code)) return k[k.length - 1];
        return code.equals("und") ? "" : code;
    }

    /** The same video with the patches written over it. */
    static CastServer.Item patched(final CastServer.Item file, final List<Patch> patches) {
        return new CastServer.Item() {
            public CastServer.Part open(long from, long to) throws IOException {
                CastServer.Part p = file.open(from, to);
                final long start = p.start;
                p.in = new FilterInputStream(p.in) {
                    private long at = start;

                    @Override
                    public int read(byte[] b, int off, int len) throws IOException {
                        int n = super.read(b, off, len);
                        if (n <= 0) return n;
                        for (Patch patch : patches) {
                            long first = Math.max(at, patch.offset), end = Math.min(at + n, patch.offset + patch.bytes.length);
                            for (long i = first; i < end; i++) b[off + (int) (i - at)] = patch.bytes[(int) (i - patch.offset)];
                        }
                        at += n;
                        return n;
                    }
                };
                return p;
            }
        };
    }
}
