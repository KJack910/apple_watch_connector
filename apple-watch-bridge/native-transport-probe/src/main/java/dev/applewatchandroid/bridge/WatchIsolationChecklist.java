package dev.applewatchandroid.bridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.*;
import java.util.function.Consumer;

/** Collects owner observations only. Never changes the Watch or queries private services. */
final class WatchIsolationChecklist {
    private static final String[][] ITEMS = {
        {"owner_authorized", "These are your own devices and the existing Watch pairing is preserved."},
        {"native_baseline_observed", "Before isolation, original Companion showed a freshly observed native value (e.g. battery), not only a saved snapshot."},
        {"android_stock", "Target Android is unrooted and bootloader is locked."},
        {"no_otg", "No USB Bluetooth adapter is attached."},
        {"no_other_companion", "Original rooted phone and other companion hosts are powered off."},
        {"phone_on_wifi", "Stock Android is connected to the intended trusted Wi-Fi."},
        {"watch_on_wifi", "Watch Settings confirms Wi-Fi connection."},
        {"watch_bluetooth_off", "Watch Bluetooth is off in Settings."},
        {"watch_cellular_isolated", "Watch cellular is off or this model has no cellular radio."},
        {"stock_companion_available", "Existing owner-authorized Companion is installed on stock Android and can use its ordinary reconnect control."},
        {"ordinary_reconnect_attempted", "Ordinary reconnect was attempted once with the above isolation; no new pairing or credential import."},
        {"fresh_native_readback", "A fresh native value was actually received after reconnect, not inferred from queued commands, cached UI or Internet access."}
    };

    static void show(Activity activity, Consumer<String> output) {
        ScrollView scroll = new ScrollView(activity);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(24, 16, 24, 16);
        scroll.addView(form);
        TextView intro = new TextView(activity);
        intro.setText("Owner-reported observations only. Preserve the current pairing. Perform only ordinary supported actions in Settings and Companion. If the stock Companion is unavailable or refuses reconnect, mark that fact and leave unperformed checks Unknown. Do not reset or transfer credentials.");
        form.addView(intro);
        Spinner[] choices = new Spinner[ITEMS.length];
        for (int i = 0; i < ITEMS.length; i++) {
            TextView label = new TextView(activity);
            label.setPadding(0, 18, 0, 0);
            label.setText(ITEMS[i][1]);
            form.addView(label);
            Spinner choice = new Spinner(activity);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,
                    android.R.layout.simple_spinner_item, new String[]{"Unknown / not tested", "Yes / observed", "No / negative"});
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            choice.setAdapter(adapter);
            form.addView(choice);
            choices[i] = choice;
        }
        new AlertDialog.Builder(activity).setTitle("ANT-12 Watch isolation report")
                .setView(scroll).setNegativeButton("Cancel", null)
                .setPositiveButton("Append report", (dialog, which) -> {
                    StringBuilder report = new StringBuilder("WATCH_ISOLATION_BEGIN source=OWNER_REPORTED\n");
                    for (int i = 0; i < ITEMS.length; i++) {
                        String value = switch (choices[i].getSelectedItemPosition()) {
                            case 1 -> "true";
                            case 2 -> "false";
                            default -> "unknown";
                        };
                        report.append(ITEMS[i][0]).append('=').append(value).append('\n');
                    }
                    report.append("WATCH_ISOLATION_SUMMARY endpoint=UNVERIFIED; authenticatedSession=UNVERIFIED; ")
                            .append("transportAttribution=UNVERIFIED; watchReady=false; independentVerification=false");
                    output.accept(report.toString());
                }).show();
    }
}
