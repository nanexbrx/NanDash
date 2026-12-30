package com.goldendash.launcher;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.text.InputType;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Mengetik dari HP ke kolom teks yang sedang dipilih di headunit. Dipakai lewat layanan aksesibilitas, supaya keyboard
 * headunit tetap ada. Kolom kata sandi ditolak, dan isi kolom tidak pernah dikirim ke HP.
 */
public final class TypeService extends AccessibilityService {
    static final int NONE = 0, TEXT = 1, PASSWORD = 2;
    private static TypeService live;

    @Override protected void onServiceConnected() {
        live = this;
        Connect.get(this).changed();
    }

    @Override public boolean onUnbind(android.content.Intent i) {
        live = null;
        Connect.get(this).changed();
        return super.onUnbind(i);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        Connect.get(this).changed();
    }

    @Override public void onInterrupt() { }

    static boolean on() {
        return live != null;
    }

    private static AccessibilityNodeInfo field() {
        TypeService s = live;
        if (s == null) return null;
        try {
            AccessibilityNodeInfo n = s.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            return n != null && n.isEditable() && n.isEnabled() ? n : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int kind(AccessibilityNodeInfo n) {
        if (n == null) return NONE;
        int t = n.getInputType(), c = t & InputType.TYPE_MASK_CLASS, v = t & InputType.TYPE_MASK_VARIATION;
        boolean secret = n.isPassword() || c == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || c == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        return secret ? PASSWORD : TEXT;
    }

    static int kind() {
        return kind(field());
    }

    /** Nama paket aplikasi yang kolomnya sedang dipilih. */
    static String app() {
        AccessibilityNodeInfo n = field();
        return n == null || n.getPackageName() == null ? null : n.getPackageName().toString();
    }

    /** Ganti isi kolom; null bila berhasil. */
    static String put(String text) {
        if (live == null) return "Allow phone typing in the car's settings";
        AccessibilityNodeInfo n = field();
        int k = kind(n);
        if (k == NONE) return "Tap a text field on the car screen first";
        if (k == PASSWORD) return "Passwords are typed on the car screen";
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b) ? null : "This field does not accept text from the phone";
    }
}
