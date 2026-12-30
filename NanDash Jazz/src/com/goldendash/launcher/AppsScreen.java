package com.goldendash.launcher;

import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.net.Uri;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Layar Aplikasi: cari, tab kategori, dan grid berhalaman. */
final class AppsScreen extends FrameLayout implements Apps.Listener, AppGrid.Host {
    private static final String[] TABS = {"All", "Navigation", "Media", "System"};
    private static final int[] TAB_CAT = {-1, Apps.NAV, Apps.MEDIA, Apps.SYSTEM};
    private static final float TAB_W = 156;

    private final EditText search;
    private final Segments tabs;
    private final FrameLayout box;
    private final ImageView find;
    private final AppGrid grid;
    private final AppGrid.Dots dots;
    private final TextView empty;
    private ValueAnimator grow;
    private int tab;

    AppsScreen(Context c) {
        super(c);
        FrameLayout card = Ui.add(this, new FrameLayout(c), 128, 12, 1140, 696);
        card.setBackground(Ui.card());
        TextView title = Ui.add(card, Ui.text(c, 40, Ui.medium, Ui.TEXT), 40, 16, 240, 84);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setText("Apps");

        tabs = Ui.add(card, new Segments(c, TAB_W, TABS, this::setTab), 300, 16, Segments.width(TAB_W, TABS.length), Segments.H);
        box = Ui.add(card, new FrameLayout(c), 300, 16, 632, 84);
        box.setBackground(Ui.round(Ui.GROOVE, 22));
        box.setVisibility(GONE);
        search = Ui.add(box, new EditText(c), 28, 0, 576, 84);
        search.setBackground(null);
        search.setPadding(0, 0, 0, 0);
        search.setSingleLine(true);
        search.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.pxf(25));
        search.setTypeface(Ui.regular);
        search.setTextColor(Ui.TEXT);
        search.setHintTextColor(Ui.TEXT2);
        search.setHint("Search apps");
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // Tanpa ini keyboard landscape menutupi seluruh layar dengan kotak teks sendiri.
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }

            @Override public void afterTextChanged(Editable s) {
                refilter(true);
            }
        });
        search.setOnEditorActionListener((v, id, ev) -> {
            hideKeyboard();
            return true;
        });

        find = tool(card, 944, R.drawable.ic_search, "Search", v -> searching(box.getVisibility() != VISIBLE));
        tool(card, 1036, R.drawable.ic_tune, "Sort and hidden apps", v -> arrange());

        grid = Ui.add(card, new AppGrid(c, 1140, this), 0, 120, 1140, 524);
        dots = Ui.add(card, new AppGrid.Dots(c), 0, 656, 1140, 20);
        empty = Ui.add(card, Ui.text(c, 26, Ui.medium, Ui.TEXT2), 0, 340, 1140, 40);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        empty.setText("No apps found");
        grid.setOnPage(dots::set);

        setTab(0);
    }

    private ImageView tool(FrameLayout card, float x, int icon, String name, OnClickListener click) {
        ImageView v = Ui.add(card, Ui.icon(getContext(), icon, Ui.TEXT), x, 16, 84, 84);
        int p = Ui.px(25);
        v.setPadding(p, p, p, p);
        v.setBackground(Ui.round(Ui.GROUP, 22));
        v.setContentDescription(name);
        Ui.pressable(v, 22);
        v.setOnClickListener(click);
        return v;
    }

    /** Kolom cari menggantikan tab, dan mencari di semua aplikasi. */
    private void searching(boolean on) {
        box.setVisibility(on ? VISIBLE : GONE);
        tabs.setVisibility(on ? GONE : VISIBLE);
        if (grow != null) grow.cancel();
        box.setClipBounds(null);
        if (on && Motion.on() && box.getWidth() > 0) {
            // Kolomnya memanjang dari tombol cari di sebelah kanannya.
            final int w = box.getWidth(), hh = box.getHeight();
            grow = ValueAnimator.ofFloat(0.85f, 0);
            grow.setDuration(320);
            grow.setInterpolator(Motion.OUT);
            grow.addUpdateListener(x -> {
                float p = (float) x.getAnimatedValue();
                box.setClipBounds(p <= 0 ? null : new Rect(Math.round(w * p), 0, w, hh));
            });
            box.setClipBounds(new Rect(Math.round(w * 0.85f), 0, w, hh));
            grow.start();
        }
        Motion.icon(find, on ? R.drawable.ic_close : R.drawable.ic_search);
        find.setContentDescription(on ? "Close search" : "Search");
        if (on) {
            setTab(0);
            search.requestFocus();
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(search, 0);
        } else {
            hideKeyboard();
            search.setText("");
        }
    }

    void enter() {
        grid.enter();
    }

    /** Layar ditinggalkan: mulai lagi dari daftar lengkap. */
    void leave() {
        if (box.getVisibility() == VISIBLE) searching(false);
    }

    private void setTab(int i) {
        tab = i;
        tabs.choose(i);
        refilter(true);
    }

    private void refilter(boolean resetPage) {
        Apps apps = Apps.get(getContext());
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        int cat = TAB_CAT[tab];
        final List<Apps.App> out = new ArrayList<>();
        for (Apps.App a : apps.visible()) {
            if (cat >= 0 && a.cat != cat) continue;
            if (!q.isEmpty() && !a.label.toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(a);
        }
        if (apps.prefs().getBoolean("byUse", false)) {
            // Urutan stabil: aplikasi dengan jumlah dibuka sama tetap urut abjad.
            Collections.sort(out, (x, y) -> Integer.compare(apps.count(y), apps.count(x)));
        }
        grid.setApps(out, resetPage);
        empty.setVisibility(out.isEmpty() && apps.loaded() ? View.VISIBLE : View.GONE);
    }

    void hideKeyboard() {
        if (!search.hasFocus()) return;
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    @Override public void open(Apps.App a) {
        hideKeyboard();
        Apps.get(getContext()).launch(getContext(), a);
    }

    @Override public void menu(final Apps.App a) {
        final Context c = getContext();
        String[] items = {"Add to shortcuts", "App info", "Hide"};
        new AlertDialog.Builder(c, Ui.DIALOG).setTitle(a.label).setItems(items, (d, w) -> {
            if (w == 0) {
                addToShortcut(a);
            } else if (w == 1) {
                Ui.start(c, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.pkg(), null)));
            } else {
                Apps.get(c).setHidden(a, true);
                refilter(false);
                Toast.makeText(c, a.label + " hidden (bring it back in Sort)", Toast.LENGTH_SHORT).show();
            }
        }).show();
    }

    private void addToShortcut(final Apps.App a) {
        final Context c = getContext();
        String[] slots = new String[Shortcuts.N];
        for (int i = 0; i < slots.length; i++) {
            Apps.App cur = Shortcuts.get(c, i);
            slots[i] = (i + 1) + ". " + (cur != null ? cur.label : "Empty");
        }
        new AlertDialog.Builder(c, Ui.DIALOG).setTitle("Replace which shortcut?").setItems(slots, (d, w) -> {
            Shortcuts.set(c, w, a);
            View from = grid.icon(a);
            if (from != null && HomeActivity.current() != null) HomeActivity.current().fly(from, a.icon);
            Toast.makeText(c, a.label + " added to shortcuts", Toast.LENGTH_SHORT).show();
        }).setNegativeButton("Cancel", null).show();
    }

    private void arrange() {
        final Context c = getContext();
        final SharedPreferences p = Apps.get(c).prefs();
        boolean byUse = p.getBoolean("byUse", false);
        String[] items = {
            (byUse ? "" : "✓ ") + "Sort A–Z",
            (byUse ? "✓ " : "") + "Sort by most used",
            "Hidden apps (" + Apps.get(c).hiddenApps().size() + ")",
        };
        new AlertDialog.Builder(c, Ui.DIALOG).setTitle("Sort").setItems(items, (d, w) -> {
            if (w < 2) {
                p.edit().putBoolean("byUse", w == 1).apply();
                refilter(true);
            } else {
                hiddenDialog();
            }
        }).show();
    }

    private void hiddenDialog() {
        final Context c = getContext();
        final List<Apps.App> hidden = Apps.get(c).hiddenApps();
        if (hidden.isEmpty()) {
            Toast.makeText(c, "No hidden apps", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[hidden.size()];
        final boolean[] keep = new boolean[hidden.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = hidden.get(i).label;
            keep[i] = true;
        }
        new AlertDialog.Builder(c, Ui.DIALOG).setTitle("Uncheck to show again")
                .setMultiChoiceItems(names, keep, (d, w, on) -> keep[w] = on)
                .setPositiveButton("Save", (d, w) -> {
                    for (int i = 0; i < keep.length; i++) if (!keep[i]) Apps.get(c).setHidden(hidden.get(i), false);
                    refilter(false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override public void onAppsChanged() {
        grid.clearCache();
        refilter(false);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Apps.get(getContext()).add(this);
        refilter(false);
    }

    @Override protected void onDetachedFromWindow() {
        Apps.get(getContext()).remove(this);
        super.onDetachedFromWindow();
    }
}
