package com.ayush.tvremote;

import android.content.Intent;
import android.service.quicksettings.TileService;

/** Quick Settings tile (Android 7 and later). */
public class QuickTile extends TileService {
    @Override
    public void onClick() {
        startActivityAndCollapse(new Intent(this, QuickActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
