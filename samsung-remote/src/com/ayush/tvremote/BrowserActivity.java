package com.ayush.tvremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.webkit.*;
import android.widget.*;
import java.util.*;

/** A web page on the phone that notes the video files the page loads, so one can be sent to the TV. */
public class BrowserActivity extends Activity {
    private WebView web;
    private EditText address;
    private Button videos;
    private final Set<String> found = Collections.synchronizedSet(new LinkedHashSet<String>());
    private final Set<String> captions = Collections.synchronizedSet(new LinkedHashSet<String>());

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
        web = new WebView(this);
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
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                // Adverts try to open other apps; stay on web pages.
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
        String start = getIntent().getStringExtra("url");
        go(start == null ? "" : start);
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
            public void onClick(DialogInterface d, int i) {
                String url = list.get(i);
                // The website may only serve the video to a visitor that looks like this one.
                Intent out = new Intent().putExtra("url", url)
                        .putExtra("videos", new ArrayList<String>(list))
                        .putExtra("referer", web.getUrl())
                        .putExtra("agent", web.getSettings().getUserAgentString())
                        .putExtra("cookie", CookieManager.getInstance().getCookie(url))
                        .putExtra("title", web.getTitle());
                synchronized (captions) { out.putExtra("captions", new ArrayList<String>(captions)); }
                setResult(RESULT_OK, out);
                finish();
            }
        }).show();
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
