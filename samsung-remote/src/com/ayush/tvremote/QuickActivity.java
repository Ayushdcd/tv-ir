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
        root.setBackgroundColor(Ui.BG);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout r = row(root, 1);
        key(r, "POWER", 0xE0E040BF, Ui.RED, false);
        key(r, "Mute", 0xE0E0F00F, Ui.RAISED, false);
        r = row(root, 1);
        key(r, "VOL \u2212", 0xE0E0D02F, Ui.RAISED, true);
        key(r, "VOL +", 0xE0E0E01F, Ui.RAISED, true);
        r = row(root, 1);
        Button mic = make(r, "\uD83C\uDFA4 Speak", Ui.ACCENT);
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
