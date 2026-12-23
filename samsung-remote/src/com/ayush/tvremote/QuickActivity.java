package com.ayush.tvremote;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

/** The small panel opened from the Quick Settings tile. */
public class QuickActivity extends MainActivity {
    @Override
    void buildUi() {
        LinearLayout root = column();
        root.setBackgroundColor(0xFF121212);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout r = row(root, 1);
        key(r, "POWER", 0xE0E040BF, 0xFFC03534, false);
        key(r, "Mute", 0xE0E0F00F, 0xFF25262B, false);
        r = row(root, 1);
        key(r, "VOL \u2212", 0xE0E0D02F, 0xFF25262B, true);
        key(r, "VOL +", 0xE0E0E01F, 0xFF25262B, true);
        r = row(root, 1);
        Button mic = make(r, "\uD83C\uDFA4 Speak", 0xFF2E5AAC);
        mic.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { listen(getSharedPreferences("tv", MODE_PRIVATE).getString("lang", "en-IN")); }
        });
        for (int i = 0; i < root.getChildCount(); i++)
            root.getChildAt(i).setLayoutParams(new LinearLayout.LayoutParams(-1, dp(72)));
        setContentView(root);
        getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        getWindow().setGravity(Gravity.BOTTOM);
    }
}
