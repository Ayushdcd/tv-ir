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
        String id, title, channel, channelId, details, description, length;
    }

    /** One tab's results, kept so that swiping back costs nothing. */
    private static class Page {
        final List<Video> videos = new ArrayList<Video>();
        String next = "";
        boolean loading, loaded;
        String message = "";
    }

    private static BrowseActivity open;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private static final Map<String, Page> pages = new HashMap<String, Page>();
    /** The first visible row and its offset, for each list. */
    private static final Map<String, int[]> places = new HashMap<String, int[]>();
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
    /** A channel's ID while its videos are listed. */
    private String channel = "";
    private String shownKey, watching = "", watchingChannel = "", upNext = "";
    private LinearLayout watchPanel;
    private TextView watchTitle;
    private Button upNextButton;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        open = this;
        prefs = getSharedPreferences("tv", MODE_PRIVATE);
        tv = new SamsungWifi(prefs);
        SponsorBlock.load(prefs);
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
        watchPanel(root);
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

        String start = getIntent().getStringExtra("query"), video = getIntent().getStringExtra("video");
        tab = Math.min(prefs.getInt("ytTab", 0), NAMES.length - 1);
        query = prefs.getString("ytQuery", "");
        channel = prefs.getString("ytChannel", "");
        search.setText(query);
        if (video != null) {
            show();
            watch(video);
        } else if (start != null && start.length() > 0) {
            search.setText(start);
            search(start);
        } else show();
        now.listener = new NowBar.Listener() {
            public void playing(Playback.State s) { follow(s); }
        };
    }

    /** The controls for the video on the TV. */
    private void watchPanel(LinearLayout root) {
        watchPanel = column();
        watchPanel.setVisibility(View.GONE);
        watchPanel.setPadding(dp(8), 0, dp(8), 0);
        watchTitle = text(13, Color.WHITE);
        watchTitle.setMaxLines(2);
        watchPanel.addView(watchTitle);
        LinearLayout row = new LinearLayout(this);
        String[] labels = {"\u23EE Previous", "Next \u23ED", "Channel", "Similar"};
        for (int i = 0; i < labels.length; i++) {
            final int which = i;
            Button b = button(labels[i]);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    buzz(v);
                    if (which < 2) skip(which == 1);
                    else if (which == 2) openChannel(watchingChannel);
                    else {
                        // The words of the title, without the parts that only describe the upload.
                        String words = watchTitle.getText().toString().replaceAll("\\(.*?\\)|\\[.*?\\]", " ").split("\\|")[0].trim();
                        search.setText(words);
                        search(words);
                    }
                }
            });
            row.addView(b, new LinearLayout.LayoutParams(0, dp(42), 1));
        }
        watchPanel.addView(row);
        upNextButton = button("");
        upNextButton.setSingleLine(true);
        upNextButton.setVisibility(View.GONE);
        upNextButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { buzz(v); skip(true); }
        });
        watchPanel.addView(upNextButton, new LinearLayout.LayoutParams(-1, dp(42)));
        root.addView(watchPanel);
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Color.WHITE);
        b.setBackground(Ui.button(this, Ui.RAISED, 14));
        return b;
    }

    private void buzz(View v) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }

    private void skip(final boolean forward) {
        final Playback.Player p = Playback.current;
        if (!(p instanceof YouTubeRemote)) { toast("Play a video on the TV first."); return; }
        work.execute(new Runnable() {
            public void run() {
                try {
                    if (forward) ((YouTubeRemote) p).next(); else ((YouTubeRemote) p).previous();
                } catch (Exception e) { toast(e.getMessage()); }
            }
        });
    }

    /** Shows the controls for a video, with the rest of its channel underneath. */
    void watch(String videoId) { watch(videoId, true); }

    private void watch(final String videoId, final boolean listChannel) {
        watching = videoId;
        watchingChannel = "";
        watchPanel.setVisibility(View.VISIBLE);
        final String apiKey = prefs.getString("ytkey", "");
        work.execute(new Runnable() {
            public void run() {
                final List<Video> found = new ArrayList<Video>();
                String title = "";
                try {
                    if (apiKey.length() > 0) read(get(API + "videos?part=snippet&id=" + videoId
                            + "&key=" + URLEncoder.encode(apiKey, "UTF-8")), found);
                    title = found.isEmpty() ? YouTubeData.title(videoId) : found.get(0).title;
                } catch (Exception ignored) {}
                final String name = title;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!videoId.equals(watching)) return;
                        watchTitle.setText(name);
                        if (found.isEmpty()) return;
                        watchingChannel = found.get(0).channelId;
                        if (listChannel) openChannel(watchingChannel);
                    }
                });
            }
        });
    }

    /** Keeps the panel on the video the TV is showing, and offers what it will play next. */
    private void follow(Playback.State s) {
        if (watchPanel.getVisibility() != View.VISIBLE || s.videoId.length() == 0) return;
        if (!s.videoId.equals(watching)) watch(s.videoId, false);
        if (!(Playback.current instanceof YouTubeRemote)) return;
        final String next = ((YouTubeRemote) Playback.current).upNext();
        if (next.equals(upNext)) return;
        upNext = next;
        upNextButton.setVisibility(View.GONE);
        if (next.length() == 0) return;
        work.execute(new Runnable() {
            public void run() {
                try {
                    final String title = YouTubeData.title(next);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (!next.equals(upNext) || title.length() == 0) return;
                            upNextButton.setText("Autoplay next: " + title);
                            upNextButton.setVisibility(View.VISIBLE);
                        }
                    });
                } catch (Exception ignored) {}
            }
        });
    }

    private void openChannel(String id) {
        if (id == null || id.length() == 0) { toast("The channel is not known yet."); return; }
        remember();
        channel = id;
        query = "";
        show();
    }

    private void remember() {
        if (shownKey != null && list.getChildCount() > 0)
            places.put(shownKey, new int[]{list.getFirstVisiblePosition(), list.getChildAt(0).getTop()});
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

    private String key() { return channel.length() > 0 ? "@" + channel : query.length() > 0 ? "?" + query : CATEGORIES[tab]; }

    private Page page() {
        Page p = pages.get(key());
        if (p == null) pages.put(key(), p = new Page());
        return p;
    }

    private void select(int index) {
        remember();
        tab = index;
        query = "";
        channel = "";
        strip.smoothScrollTo(Math.max(0, tabs.get(index).getLeft() - dp(100)), 0);
        show();
    }

    private void search(String text) {
        if (text.length() == 0) return;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
        remember();
        query = text;
        channel = "";
        show();
    }

    private void show() {
        for (int i = 0; i < tabs.size(); i++) tabs.get(i).setAlpha(query.length() == 0 && channel.length() == 0 && i == tab ? 1f : 0.45f);
        shownKey = key();
        prefs.edit().putInt("ytTab", tab).putString("ytQuery", query).putString("ytChannel", channel).apply();
        adapter.notifyDataSetChanged();
        int[] place = places.get(shownKey);
        list.setSelectionFromTop(place == null ? 0 : place[0], place == null ? 0 : place[1]);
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
        final String wanted = query, of = channel, category = CATEGORIES[tab], token = p.next;
        work.execute(new Runnable() {
            public void run() {
                final List<Video> found = new ArrayList<Video>();
                String next = "", problem = "";
                try {
                    String key = "&key=" + URLEncoder.encode(apiKey, "UTF-8");
                    String more = token.length() > 0 ? "&pageToken=" + token : "";
                    JSONObject reply;
                    if (of.length() > 0) {
                        // A channel's uploads are the playlist with its ID, "UC..." turned into "UU...".
                        reply = get(API + "playlistItems?part=contentDetails&maxResults=20&playlistId=UU" + of.substring(2) + more + key);
                        StringBuilder ids = new StringBuilder();
                        JSONArray items = reply.getJSONArray("items");
                        for (int i = 0; i < items.length(); i++)
                            ids.append(i > 0 ? "," : "").append(items.getJSONObject(i).getJSONObject("contentDetails").getString("videoId"));
                        if (ids.length() > 0) read(get(API + "videos?part=snippet,contentDetails,statistics&id=" + ids + key), found);
                    } else if (wanted.length() > 0) {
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
                        if (open != null && p == open.page()) {
                            open.status.setText(message);
                            open.adapter.notifyDataSetChanged();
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
            v.channelId = about.optString("channelId");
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
            .setNeutralButton("Channel", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { openChannel(v.channelId); }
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
    protected void onPause() { super.onPause(); remember(); now.stop(); }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (open == this) open = null;
        work.shutdown();
    }
}
