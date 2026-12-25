package com.ayush.tvremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Html;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Browsing and searching YouTube on the phone; a tap plays the video on the TV. */
public class BrowseActivity extends Activity {
    private static final String[] NAMES = {"Trending", "Music", "Gaming", "Sports", "Entertainment", "News"};
    private static final String[] CATEGORIES = {"", "10", "20", "17", "24", "25"};
    private static final String API = "https://www.googleapis.com/youtube/v3/";

    private static class Video {
        String id, title, channel, details, description, length;
    }

    /** One tab's results, kept so that swiping back costs nothing. */
    private static class Page {
        final List<Video> videos = new ArrayList<Video>();
        String next = "";
        boolean loading, loaded;
        String message = "";
    }

    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final Map<String, Page> pages = new HashMap<String, Page>();
    private final List<Button> tabs = new ArrayList<Button>();
    private SharedPreferences prefs;
    private SamsungWifi tv;
    private NowBar now;
    private EditText search;
    private TextView status;
    private ListView list;
    private BaseAdapter adapter;
    private HorizontalScrollView strip;
    private GestureDetector swipes;
    private String query = "";
    private int tab;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("tv", MODE_PRIVATE);
        tv = new SamsungWifi(prefs);
        now = new NowBar(this, tv);

        LinearLayout root = column();
        root.setBackgroundColor(0xFF121212);
        root.setFitsSystemWindows(true);
        now.addTo(root);
        search = new EditText(this);
        search.setHint("Search YouTube");
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(Color.GRAY);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, KeyEvent event) {
                search(search.getText().toString().trim());
                return true;
            }
        });
        root.addView(search, new LinearLayout.LayoutParams(-1, -2));
        strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < NAMES.length; i++) {
            final int index = i;
            Button t = new Button(this);
            t.setText(NAMES[i]);
            t.setAllCaps(false);
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { select(index); } });
            row.addView(t);
            tabs.add(t);
        }
        strip.addView(row);
        root.addView(strip, new LinearLayout.LayoutParams(-1, -2));
        status = new TextView(this);
        status.setTextColor(Color.LTGRAY);
        status.setPadding(dp(12), dp(4), dp(12), dp(4));
        root.addView(status);
        list = new ListView(this);
        adapter = new Rows();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int i, long id) { play(page().videos.get(i)); }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int i, long id) { details(page().videos.get(i)); return true; }
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int state) {}
            public void onScroll(AbsListView v, int first, int visible, int total) {
                if (total > 0 && first + visible >= total - 3 && page().next.length() > 0) load();
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        swipes = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent from, MotionEvent to, float vx, float vy) {
                if (from == null || to == null) return false;
                float x = to.getX() - from.getX(), y = to.getY() - from.getY();
                // Only a clearly sideways swipe over the list changes the category.
                int[] at = new int[2];
                list.getLocationOnScreen(at);
                if (from.getRawY() < at[1] || Math.abs(x) < dp(80) || Math.abs(x) < 2 * Math.abs(y)) return false;
                select(Math.max(0, Math.min(NAMES.length - 1, tab + (x < 0 ? 1 : -1))));
                return true;
            }
        });

        String start = getIntent().getStringExtra("query");
        if (start != null && start.length() > 0) {
            search.setText(start);
            search(start);
        } else select(0);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (swipes != null && swipes.onTouchEvent(e)) {
            // The swipe must not also count as a tap on a video.
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private String key() { return query.length() > 0 ? "?" + query : CATEGORIES[tab]; }

    private Page page() {
        Page p = pages.get(key());
        if (p == null) pages.put(key(), p = new Page());
        return p;
    }

    private void select(int index) {
        tab = index;
        query = "";
        strip.smoothScrollTo(Math.max(0, tabs.get(index).getLeft() - dp(100)), 0);
        show();
    }

    private void search(String text) {
        if (text.length() == 0) return;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
        query = text;
        show();
    }

    private void show() {
        for (int i = 0; i < tabs.size(); i++) tabs.get(i).setAlpha(query.length() == 0 && i == tab ? 1f : 0.45f);
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        status.setText(page().message);
        if (!page().loaded) load();
    }

    private void load() {
        final Page p = page();
        if (p.loading) return;
        final String apiKey = prefs.getString("ytkey", "");
        if (apiKey.length() == 0) { status.setText("Add your YouTube API key under Play setup first."); return; }
        p.loading = true;
        if (p.videos.isEmpty()) status.setText("Loading");
        final String wanted = query, category = CATEGORIES[tab], token = p.next;
        work.execute(new Runnable() {
            public void run() {
                final List<Video> found = new ArrayList<Video>();
                String next = "", problem = "";
                try {
                    String key = "&key=" + URLEncoder.encode(apiKey, "UTF-8");
                    String more = token.length() > 0 ? "&pageToken=" + token : "";
                    JSONObject reply;
                    if (wanted.length() > 0) {
                        // A search gives only IDs worth keeping; the details come from a second, cheap request.
                        reply = get(API + "search?part=id&type=video&maxResults=20&regionCode=IN&q="
                                + URLEncoder.encode(wanted, "UTF-8") + more + key);
                        StringBuilder ids = new StringBuilder();
                        JSONArray items = reply.getJSONArray("items");
                        for (int i = 0; i < items.length(); i++)
                            ids.append(i > 0 ? "," : "").append(items.getJSONObject(i).getJSONObject("id").getString("videoId"));
                        if (ids.length() > 0) read(get(API + "videos?part=snippet,contentDetails,statistics&id=" + ids + key), found);
                    } else {
                        reply = get(API + "videos?part=snippet,contentDetails,statistics&chart=mostPopular&maxResults=20&regionCode=IN"
                                + (category.length() > 0 ? "&videoCategoryId=" + category : "") + more + key);
                        read(reply, found);
                    }
                    next = reply.optString("nextPageToken");
                    if (found.isEmpty() && token.length() == 0) problem = "Nothing found.";
                } catch (Exception e) { problem = String.valueOf(e.getMessage()); }
                final String after = next, message = problem;
                runOnUiThread(new Runnable() {
                    public void run() {
                        p.loading = false;
                        // After a failure, choosing the tab again retries.
                        p.loaded = found.size() > 0 || message.equals("Nothing found.");
                        p.videos.addAll(found);
                        p.next = after;
                        p.message = message;
                        if (p == page()) {
                            status.setText(message);
                            adapter.notifyDataSetChanged();
                        }
                    }
                });
            }
        });
    }

    private static JSONObject get(String url) throws Exception {
        try { return new JSONObject(new String(PageVideo.download(url, null, 2000000), "UTF-8")); }
        catch (java.io.IOException e) {
            throw new java.io.IOException("YouTube did not answer (" + e.getMessage() + ") Check the API key and its daily limit.");
        }
    }

    private static void read(JSONObject reply, List<Video> into) throws Exception {
        JSONArray items = reply.getJSONArray("items");
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        date.setTimeZone(TimeZone.getTimeZone("UTC"));
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i), about = item.getJSONObject("snippet");
            Video v = new Video();
            v.id = item.getString("id");
            v.title = Html.fromHtml(about.getString("title")).toString();
            v.channel = about.optString("channelTitle");
            v.description = about.optString("description");
            v.length = YouTubeData.length(item.optJSONObject("contentDetails") == null ? ""
                    : item.getJSONObject("contentDetails").optString("duration"));
            String views = item.optJSONObject("statistics") == null ? "" : item.getJSONObject("statistics").optString("viewCount");
            v.details = views.length() > 0 ? YouTubeData.views(Long.parseLong(views)) : "";
            try {
                long when = date.parse(about.getString("publishedAt")).getTime();
                v.details += (v.details.length() > 0 ? "  \u00B7  " : "")
                        + DateUtils.getRelativeTimeSpanString(when, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS);
            } catch (Exception ignored) {}
            into.add(v);
        }
    }

    private class Rows extends BaseAdapter {
        public int getCount() { return page().videos.size(); }
        public Object getItem(int i) { return page().videos.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View reused, ViewGroup parent) {
            LinearLayout row = (LinearLayout) reused;
            if (row == null) {
                row = new LinearLayout(BrowseActivity.this);
                row.setPadding(dp(8), dp(6), dp(8), dp(6));
                FrameLayout frame = new FrameLayout(BrowseActivity.this);
                ImageView picture = new ImageView(BrowseActivity.this);
                picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
                picture.setBackgroundColor(0xFF25262B);
                frame.addView(picture, new FrameLayout.LayoutParams(-1, -1));
                TextView length = text(11, Color.WHITE);
                length.setBackgroundColor(0xCC000000);
                length.setPadding(dp(4), 0, dp(4), 0);
                frame.addView(length, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT));
                row.addView(frame, new LinearLayout.LayoutParams(dp(144), dp(81)));
                LinearLayout words = column();
                words.setPadding(dp(10), 0, 0, 0);
                TextView title = text(14, Color.WHITE);
                title.setMaxLines(2);
                words.addView(title);
                words.addView(text(12, Color.LTGRAY));
                words.addView(text(12, Color.GRAY));
                row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            }
            Video v = page().videos.get(i);
            FrameLayout frame = (FrameLayout) row.getChildAt(0);
            Images.show((ImageView) frame.getChildAt(0), YouTubeData.thumbnail(v.id));
            ((TextView) frame.getChildAt(1)).setText(v.length);
            LinearLayout words = (LinearLayout) row.getChildAt(1);
            ((TextView) words.getChildAt(0)).setText(v.title);
            ((TextView) words.getChildAt(1)).setText(v.channel);
            ((TextView) words.getChildAt(2)).setText(v.details);
            return row;
        }
    }

    private void details(final Video v) {
        LinearLayout form = column();
        form.setPadding(dp(16), dp(8), dp(16), dp(8));
        ImageView picture = new ImageView(this);
        picture.setAdjustViewBounds(true);
        form.addView(picture, new LinearLayout.LayoutParams(-1, dp(180)));
        Images.show(picture, YouTubeData.thumbnail(v.id));
        TextView words = new TextView(this);
        words.setText(v.title + "\n\n" + v.channel + "\n" + v.details + "  " + v.length + "\n\n" + v.description);
        form.addView(words);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this).setView(scroll)
            .setPositiveButton("Play on TV", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { play(v); }
            })
            .setNegativeButton("Close", null).show();
    }

    private void play(final Video v) {
        if (tv.host().length() == 0) { toast("Go back and tap Set up TV first."); return; }
        toast("Sending to the TV");
        work.execute(new Runnable() {
            public void run() {
                try {
                    YouTubeCast.play(tv.host(), v.id, new Runnable() {
                        public void run() {
                            try { tv.openApp(SamsungWifi.YOUTUBE); } catch (Exception e) { toast(e.getMessage()); }
                        }
                    });
                    YouTubeRemote remote = null;
                    // The video is playing even if following it fails.
                    try { remote = YouTubeRemote.open(tv.host()); } catch (Exception ignored) {}
                    if (remote != null) {
                        Playback.current = remote;
                        runOnUiThread(new Runnable() {
                            public void run() { startService(new Intent(BrowseActivity.this, CastService.class)); }
                        });
                    }
                } catch (Exception e) { toast("Could not play: " + e.getMessage()); }
            }
        });
    }

    private void toast(final String s) {
        runOnUiThread(new Runnable() {
            public void run() { Toast.makeText(BrowseActivity.this, s, Toast.LENGTH_SHORT).show(); }
        });
    }

    private TextView text(int size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override
    protected void onResume() { super.onResume(); now.start(); }

    @Override
    protected void onPause() { super.onPause(); now.stop(); }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        work.shutdown();
    }
}
