package com.ayush.tvremote;

import android.content.SharedPreferences;
import java.io.IOException;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Segment times from sponsor.ajay.app, and the viewer's choices. */
class SponsorBlock {
    static void load(SharedPreferences prefs) {
        AdSkipper.skipAds = prefs.getBoolean("sb_skip", true);
        AdSkipper.muteAds = prefs.getBoolean("sb_mute", true);
        AdSkipper.categories = prefs.getString("sb_categories", "sponsor");
    }

    static List<double[]> segments(String videoId) throws Exception {
        // Only the start of a hash of the ID is sent, so the service is not told which video it is.
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(videoId.getBytes("UTF-8"));
        String prefix = String.format(Locale.US, "%02x%02x", hash[0] & 255, hash[1] & 255);
        StringBuilder wanted = new StringBuilder("[");
        for (String c : AdSkipper.categories.split(","))
            wanted.append(wanted.length() > 1 ? "," : "").append('"').append(c).append('"');
        String url = "https://sponsor.ajay.app/api/skipSegments/" + prefix + "?service=YouTube&categories="
                + URLEncoder.encode(wanted + "]", "UTF-8") + "&actionTypes=" + URLEncoder.encode("[\"skip\"]", "UTF-8");
        try {
            return parse(new String(PageVideo.download(url, null, 2000000), "UTF-8"), videoId);
        } catch (IOException e) {
            // 404 means nobody has marked anything.
            if (String.valueOf(e.getMessage()).contains("404")) return new ArrayList<double[]>();
            throw e;
        }
    }

    static List<double[]> parse(String reply, String videoId) throws Exception {
        List<double[]> found = new ArrayList<double[]>();
        JSONArray videos = new JSONArray(reply);
        for (int i = 0; i < videos.length(); i++) {
            JSONObject video = videos.getJSONObject(i);
            if (!video.getString("videoID").equals(videoId)) continue;
            JSONArray list = video.getJSONArray("segments");
            for (int j = 0; j < list.length(); j++) {
                JSONArray at = list.getJSONObject(j).getJSONArray("segment");
                if (at.getDouble(1) > at.getDouble(0)) found.add(new double[]{at.getDouble(0), at.getDouble(1)});
            }
        }
        return found;
    }
}
