package com.ayush.tvremote;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/** The remote's colours and card shapes. */
class Ui {
    static final int BG = 0xFF0D0F14, CARD = 0xFF171B24, RAISED = 0xFF1F2431, BORDER = 0xFF2A3140,
            ACCENT = 0xFF2F6BFF, CYAN = 0xFF22D3EE, TEXT = 0xFFF2F4F8, MUTED = 0xFF8D96A8, RED = 0xFFE0433F;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable shape(Context c, int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radius));
        // Transparent areas get no outline.
        if (color != 0) d.setStroke(Math.max(1, dp(c, 1)), BORDER);
        return d;
    }

    /** A card that ripples when pressed. */
    static Drawable button(Context c, int color, float radius) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(c, radius));
        return new RippleDrawable(ColorStateList.valueOf(0x5522D3EE), shape(c, color, radius), mask);
    }
}
