package com.goldendash.launcher;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Field;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Wi-Fi milik headunit. Android tidak mengizinkan aplikasi membaca nama dan sandi hotspot, jadi keduanya diisi sekali
 * di Settings supaya bisa dijadikan QR. Menyalakannya boleh, asalkan aplikasi diizinkan mengubah pengaturan.
 * Radio headunit hanya satu: selama hotspot menyala, headunit lepas dari Wi-Fi yang sedang dipakainya.
 */
final class Hotspot {
    private Hotspot() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("connect", Context.MODE_PRIVATE);
    }

    static String name(Context c) {
        return prefs(c).getString("wifi", "");
    }

    static boolean known(Context c) {
        return !name(c).isEmpty();
    }

    static boolean on(Context c) {
        // Siaran ini menempel: nilai terakhirnya langsung didapat. 13 = WIFI_AP_STATE_ENABLED.
        Intent i = c.getApplicationContext().registerReceiver(null, new IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED"));
        return i != null && i.getIntExtra("wifi_state", 0) == 13;
    }

    /** Menyalakan atau mematikan hotspot. Bila Android menolak, halaman pengaturannya yang dibuka. */
    static void turn(final Context c, boolean on) {
        if (!Settings.System.canWrite(c)) {
            Ui.start(c, new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + c.getPackageName())));
            return;
        }
        try {
            // ConnectivityManager.startTethering meminta kelas balikan yang tersembunyi, jadi layanannya dipanggil langsung.
            Field f = ConnectivityManager.class.getDeclaredField("mService");
            f.setAccessible(true);
            Object s = f.get(c.getSystemService(Context.CONNECTIVITY_SERVICE));
            if (on) {
                ResultReceiver done = new ResultReceiver(new Handler(Looper.getMainLooper())) {
                    @Override protected void onReceiveResult(int code, Bundle data) {
                        if (code != 0) settings(c);
                    }
                };
                s.getClass().getMethod("startTethering", int.class, ResultReceiver.class, boolean.class, String.class)
                        .invoke(s, 0, done, false, c.getPackageName());
            } else {
                s.getClass().getMethod("stopTethering", int.class, String.class).invoke(s, 0, c.getPackageName());
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            settings(c);
        }
    }

    /** Isi QR yang dikenali kamera HP. */
    static String qr(Context c) {
        String p = prefs(c).getString("pass", "");
        return "WIFI:T:" + (p.isEmpty() ? "nopass" : "WPA") + ";S:" + escape(name(c)) + ";" + (p.isEmpty() ? "" : "P:" + escape(p) + ";") + ";";
    }

    static String escape(String s) {
        return s.replaceAll("([\\\\;,:\"])", "\\\\$1");
    }

    /** Alamat headunit untuk HP: jaringan hotspot didahulukan, lalu Wi-Fi yang sedang dipakai. null = tidak ada. */
    static String address(boolean hotspot) {
        String best = null;
        int rank = -1;
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String name = n.getName();
                if (!n.isUp() || n.isLoopback() || n.isPointToPoint() || name.startsWith("rmnet") || name.startsWith("ccmni")
                        || name.startsWith("p2p") || name.startsWith("rndis") || name.startsWith("usb")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    String s = a.getHostAddress();
                    // Pemilik hotspot selalu beralamat .1.
                    int r = hotspot && s.endsWith(".1") ? 3 : name.startsWith("wlan") || name.startsWith("ap") ? 2 : 1;
                    if (r > rank) {
                        rank = r;
                        best = s;
                    }
                }
            }
        } catch (SocketException ignored) { }
        return best;
    }

    /** HP yang sedang tersambung ke jaringan headunit. Dipanggil di luar thread utama; kosong bila Android menolak. */
    static Set<String> neighbours() {
        Set<String> out = new HashSet<>();
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/net/arp"))) {
            for (String l; (l = r.readLine()) != null; ) if (l.contains(" 0x2 ")) out.add(l.split("\\s+")[0]);
        } catch (IOException | RuntimeException ignored) { }
        if (!out.isEmpty()) return out;
        java.lang.Process p = null;
        try {
            p = new ProcessBuilder("ip", "neigh").redirectErrorStream(true).start();
            Reader in = new InputStreamReader(p.getInputStream());
            try (BufferedReader r = new BufferedReader(in)) {
                for (String l; (l = r.readLine()) != null; )
                    if (l.matches("\\d+\\..*(REACHABLE|DELAY|PROBE).*")) out.add(l.split("\\s+")[0]);
            }
        } catch (IOException | RuntimeException ignored) {
        } finally {
            if (p != null) p.destroy();
        }
        return out;
    }

    static void settings(Context c) {
        Intent i = new Intent().setComponent(new ComponentName("com.android.settings", "com.android.settings.TetherSettings"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (RuntimeException e) {
            Ui.start(c, new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        }
    }

    /** Nama dan sandi diisi sama seperti di pengaturan hotspot Android. */
    static void edit(final Context c, final Runnable done) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.px(28);
        box.setPadding(p, Ui.px(8), p, 0);
        final EditText name = field(c, "Hotspot name", 32), pass = field(c, "Password", 63);
        name.setText(name(c));
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        if (known(c)) pass.setHint("Password (leave empty to keep)");
        box.addView(name);
        box.addView(pass);
        final String had = prefs(c).getString("pass", "");
        AlertDialog d = new AlertDialog.Builder(c, Ui.DIALOG).setTitle("Car Wi-Fi")
                .setMessage("Copy the name and password from Android's hotspot settings.")
                .setView(box)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Open hotspot", (x, w) -> settings(c)).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = name.getText().toString().trim(), w = pass.getText().toString();
            if (w.isEmpty()) w = had;
            if (n.isEmpty()) {
                name.setError("Enter the hotspot name");
                return;
            }
            if (!w.isEmpty() && w.length() < 8) {
                pass.setError("At least 8 characters");
                return;
            }
            prefs(c).edit().putString("wifi", n).putString("pass", w).apply();
            Toast.makeText(c, "Saved", Toast.LENGTH_SHORT).show();
            d.dismiss();
            done.run();
        });
    }

    private static EditText field(Context c, String hint, int max) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.pxf(26));
        e.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.px(84)));
        return e;
    }
}
