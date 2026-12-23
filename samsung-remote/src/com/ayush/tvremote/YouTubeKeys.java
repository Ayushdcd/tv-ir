package com.ayush.tvremote;

import java.util.ArrayList;
import java.util.List;

/** Arrow/OK presses that spell text on the YouTube TV keyboard. */
class YouTubeKeys {
    private static final String[] ROWS = {"abcdefg", "hijklmn", "opqrstu", "vwxyz-'"};
    static final int UP = 0xE0E006F9, DOWN = 0xE0E08679, LEFT = 0xE0E0A659, RIGHT = 0xE0E046B9, OK = 0xE0E016E9;

    /**
     * start is the highlighted letter, or 0 if unknown. When unknown, go to A first and CLEAR the box.
     * Only relies on UP stopping at the top row and RIGHT stopping at the right edge.
     */
    static List<Integer> plan(String text, boolean search, char start) {
        List<Integer> keys = new ArrayList<Integer>();
        int[] at = find(Character.toLowerCase(start));
        if (at == null) {
            home(keys);
            // CLEAR is below Y. Coming back up can land on any of X, Y, Z, so go to A again.
            move(keys, new int[]{0, 0}, 3, 3);
            keys.add(DOWN); keys.add(OK); keys.add(UP);
            home(keys);
            at = new int[]{0, 0};
        }
        for (char ch : text.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            if (ch == ' ') {
                // SPACE is below V and W. Coming back up can land on either, so find the top right again.
                move(keys, at, 3, 0);
                keys.add(DOWN); keys.add(OK); keys.add(UP);
                for (int i = 0; i < 3; i++) keys.add(UP);
                for (int i = 0; i < 7; i++) keys.add(RIGHT);
                at[0] = 0; at[1] = 7;
                continue;
            }
            int[] to = find(ch);
            if (to == null) continue;
            move(keys, at, to[0], to[1]);
            keys.add(OK);
        }
        if (search) {
            // SEARCH is below - and '
            move(keys, at, 3, 5);
            keys.add(DOWN); keys.add(OK);
        } else {
            move(keys, at, 0, 0);
        }
        return keys;
    }

    private static int[] find(char ch) {
        for (int r = 0; r < ROWS.length; r++) {
            int c = ROWS[r].indexOf(ch);
            if (c >= 0) return new int[]{r, c};
        }
        return null;
    }

    /** From any key on the keyboard to A. */
    private static void home(List<Integer> keys) {
        for (int i = 0; i < 4; i++) keys.add(UP);
        for (int i = 0; i < 7; i++) keys.add(RIGHT);
        for (int i = 0; i < 7; i++) keys.add(LEFT);
    }

    /** Moves the highlight and updates at = {row, column}. */
    private static void move(List<Integer> keys, int[] at, int toRow, int toCol) {
        // The last column (delete, symbols) has no key in the bottom letter row, so leave it first.
        if (at[1] == 7) for (; at[1] > toCol; at[1]--) keys.add(LEFT);
        for (; at[0] < toRow; at[0]++) keys.add(DOWN);
        for (; at[0] > toRow; at[0]--) keys.add(UP);
        for (; at[1] < toCol; at[1]++) keys.add(RIGHT);
        for (; at[1] > toCol; at[1]--) keys.add(LEFT);
    }
}
