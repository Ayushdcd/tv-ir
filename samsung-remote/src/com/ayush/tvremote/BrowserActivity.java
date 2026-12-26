package com.ayush.tvremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.MutableContextWrapper;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.*;
import android.widget.*;
import java.util.*;

/** A web page on the phone that notes the video files the page loads, so one can be sent to the TV. */
public class BrowserActivity extends Activity {
    private WebView web;
    private ValueCallback<android.net.Uri[]> chooser;
    private EditText address;
    private Button videos;
    private Set<String> found, captions;
    private Kept kept;

    /** A page kept alive between visits, with its history, scroll position and sign-in. */
    private static class Kept {
        WebView web;
        MutableContextWrapper context;
        final Set<String> found = Collections.synchronizedSet(new LinkedHashSet<String>());
        final Set<String> captions = Collections.synchronizedSet(new LinkedHashSet<String>());
    }

    /** Seedr and other websites each keep their own place. */
    private static final Map<String, Kept> pages = new HashMap<String, Kept>();
    private String slot;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        address = new EditText(this);
        address.setSingleLine(true);
        address.setHint("Website address");
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, KeyEvent event) {
                go(address.getText().toString().trim());
                return true;
            }
        });
        root.addView(address, new LinearLayout.LayoutParams(-1, -2));
        String start = getIntent().getStringExtra("url");
        if (start == null) start = "";
        slot = start.contains("seedr.cc") ? "seedr" : "web";
        kept = pages.get(slot);
        boolean fresh = kept == null;
        if (fresh) {
            kept = new Kept();
            kept.context = new MutableContextWrapper(getApplicationContext());
            kept.context.setBaseContext(this);
            kept.web = new WebView(kept.context);
            pages.put(slot, kept);
        } else kept.context.setBaseContext(this);
        web = kept.web;
        found = kept.found;
        captions = kept.captions;
        if (web.getParent() != null) ((ViewGroup) web.getParent()).removeView(web);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        videos = new Button(this);
        videos.setText("Play the video on this page to find it");
        videos.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { choose(); } });
        root.addView(videos, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebChromeClient(new WebChromeClient() {
            // Lets a page ask for a file, such as a .torrent to add.
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<android.net.Uri[]> answer, FileChooserParams params) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = answer;
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                try { startActivityForResult(pick, 1); }
                catch (android.content.ActivityNotFoundException e) {
                    chooser = null;
                    return false;
                }
                return true;
            }
        });
        // A tap on a file's download button offers it to the TV.
        web.setDownloadListener(new DownloadListener() {
            public void onDownloadStart(final String url, String agent, String disposition, String type, long length) {
                final String name = URLUtil.guessFileName(url, disposition, type);
                boolean video = String.valueOf(type).startsWith("video/")
                        || name.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|m4v|mkv|webm|mov|avi|ts)");
                if (!video) {
                    Toast.makeText(BrowserActivity.this, "Not a video file: " + name, Toast.LENGTH_LONG).show();
                    return;
                }
                new AlertDialog.Builder(BrowserActivity.this).setTitle(name)
                    .setMessage(length > 0 ? length / 1000000 + " MB" : "Video")
                    .setPositiveButton("Play on TV", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { send(url, Collections.singletonList(url), name); }
                    })
                    .setNegativeButton("Cancel", null).show();
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                // Adverts try to open other apps; stay on web pages.
                if (url.startsWith("magnet:")) {
                    ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("magnet", url));
                    Toast.makeText(BrowserActivity.this, "Magnet link copied. Paste it into Seedr.", Toast.LENGTH_LONG).show();
                }
                return !url.startsWith("http://") && !url.startsWith("https://");
            }

            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                address.setText(url);
                found.clear();
                captions.clear();
                videos.setText("Play the video on this page to find it");
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                String url = request.getUrl().toString();
                String path = url.split("[?#]")[0].toLowerCase(Locale.ROOT);
                if (path.matches(".*\\.(mp4|m4v|mkv|webm|mov|m3u8)")) found.add(url);
                else if (path.matches(".*\\.(srt|vtt)")) captions.add(url);
                else return null;
                runOnUiThread(new Runnable() {
                    public void run() { if (!found.isEmpty()) videos.setText("Videos found: " + found.size() + " (tap to play on TV)"); }
                });
                return null;
            }
        });
        // Come back to the same place, unless asked for a particular page.
        boolean particular = start.length() > 0 && !start.equals("https://www.seedr.cc/");
        String last = getSharedPreferences("tv", MODE_PRIVATE).getString("last_" + slot, "");
        if (particular && !start.equals(web.getUrl())) go(start);
        else if (fresh) go(last.length() > 0 ? last : start);
        else {
            address.setText(web.getUrl());
            if (!found.isEmpty()) videos.setText("Videos found: " + found.size() + " (tap to play on TV)");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onPause() {
        String url = web.getUrl();
        if (url != null && url.startsWith("http"))
            getSharedPreferences("tv", MODE_PRIVATE).edit().putString("last_" + slot, url).apply();
        CookieManager.getInstance().flush();
        // Stops the page's video playing on the phone while the remote is in use.
        web.onPause();
        super.onPause();
    }

    private void go(String url) {
        if (url.length() == 0) return;
        if (!url.matches("(?i)https?://.*"))
            url = url.contains(".") && !url.contains(" ") ? "https://" + url : "https://www.google.com/search?q=" + android.net.Uri.encode(url);
        web.loadUrl(url);
    }

    private void choose() {
        final List<String> list;
        synchronized (found) { list = new ArrayList<String>(found); }
        if (list.isEmpty()) return;
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) names[i] = PageVideo.label(list.get(i));
        new AlertDialog.Builder(this).setTitle("Play on TV").setItems(names, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int i) { send(list.get(i), list, web.getTitle()); }
        }).show();
    }

    /** Hands the chosen video back to the remote. */
    private void send(String url, List<String> all, String title) {
        // The website may only serve the video to a visitor that looks like this one.
        Intent out = new Intent().putExtra("url", url)
                .putExtra("videos", new ArrayList<String>(all))
                .putExtra("referer", web.getUrl())
                .putExtra("agent", web.getSettings().getUserAgentString())
                .putExtra("cookie", CookieManager.getInstance().getCookie(url))
                .putExtra("title", title);
        synchronized (captions) { out.putExtra("captions", new ArrayList<String>(captions)); }
        setResult(RESULT_OK, out);
        finish();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (chooser == null) return;
        chooser.onReceiveValue(result == RESULT_OK && data != null && data.getData() != null
                ? new android.net.Uri[]{data.getData()} : null);
        chooser = null;
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        // The page is kept for next time, without holding on to this screen.
        if (kept.context.getBaseContext() == this) {
            ((ViewGroup) web.getParent()).removeView(web);
            web.setWebViewClient(new WebViewClient());
            web.setWebChromeClient(null);
            web.setDownloadListener(null);
            kept.context.setBaseContext(getApplicationContext());
        }
        super.onDestroy();
    }
}
