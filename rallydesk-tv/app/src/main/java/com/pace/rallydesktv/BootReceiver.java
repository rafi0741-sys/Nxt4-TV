package com.pace.rallydesktv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Opens RallyDesk TV when the TV / stick finishes starting up (if "Start with TV" is ON). */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        boolean on = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
                .getBoolean(MainActivity.KEY_BOOT, true);
        if (!on) return;
        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            context.startActivity(open);
        } catch (Exception ignored) {
            // Android blocked it (no "Display over other apps" permission) — nothing else to do.
        }
    }
}
