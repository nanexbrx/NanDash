package com.goldendash.launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.media.session.MediaSession;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

/** Halaman kedua kartu lagu: isi playlist yang sedang diputar, dari antrean yang dibagikan aplikasi musiknya. */
final class SongList extends FrameLayout {
    private static final int W1 = 0xFFFFFFFF, W2 = 0xC4FFFFFF;
    private static final float ROW = 78;

    private final TextView title, count, empty;
    private final ImageView shuffle;
    private final GridView grid;
    private final Adapter rows = new Adapter();
    private List<MediaSession.QueueItem> songs;
    private int now = -1;
    /** Lagu yang baru diketuk, sampai pemutarnya melapor. */
    private long picked = -1;

    SongList(Context c, Runnable back) {
        super(c);
        title = Ui.add(this, Ui.text(c, 28, Ui.bold, W1), 24, 14, 296, 38);
        count = Ui.add(this, Ui.text(c, 22, Ui.medium, W2), 24, 52, 296, 30);
        shuffle = Ui.add(this, Ui.icon(c, R.drawable.ic_shuffle, W1), 332, 8, 78, 78);
        int p = Ui.px(21);
        shuffle.setPadding(p, p, p, p);
        shuffle.setContentDescription("Shuffle");
        Ui.pressable(shuffle, -1);
        shuffle.setOnClickListener(v -> Media.get(c).toggleShuffle());
        ImageView close = Ui.add(this, Ui.icon(c, R.drawable.ic_close, W1), 418, 8, 78, 78);
        close.setPadding(p, p, p, p);
        close.setContentDescription("Back to now playing");
        Ui.pressable(close, -1);
        close.setOnClickListener(v -> back.run());

        grid = Ui.add(this, new GridView(c), 12, 92, 484, 328);
        grid.setNumColumns(1);
        grid.setVerticalSpacing(0);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        grid.setVerticalFadingEdgeEnabled(true);
        grid.setFadingEdgeLength(Ui.px(28));
        grid.setAdapter(rows);
        empty = Ui.add(this, Ui.text(c, 26, Ui.medium, W2), 40, 150, 428, 160);
        empty.setSingleLine(false);
        empty.setGravity(Gravity.CENTER);
    }

    /** Pilihan shuffle: aktif = lingkaran perak seperti pilihan lain di aplikasi ini. */
    static void paint(ImageView v, boolean on) {
        v.setBackground(on ? Ui.accent(-1) : null);
        v.setImageTintList(ColorStateList.valueOf(on ? Ui.ON_ACCENT : W1));
        v.setSelected(on);
    }

    /** scroll: halaman baru dibuka, tampilkan lagu yang sedang diputar. */
    void show(boolean scroll) {
        Media m = Media.get(getContext());
        List<MediaSession.QueueItem> q = m.queue();
        int at = m.queueIndex();
        if (at >= 0 && at < q.size() && q.get(at).getQueueId() == picked) picked = -1;
        boolean has = m.title() != null;
        paint(shuffle, has && m.shuffled());
        shuffle.setEnabled(has);
        shuffle.setAlpha(has ? 1f : 0.38f);
        empty.setText(has ? "This player does not share its song list" : "Play a song to see its playlist");
        String t = m.queueTitle();
        title.setText(t == null ? "Playlist" : t);
        count.setText(q.isEmpty() ? "" : q.size() == 1 ? "1 song" : q.size() + " songs");
        empty.setVisibility(q.isEmpty() ? VISIBLE : GONE);
        if (q != songs || at != now) {
            songs = q;
            now = at;
            rows.notifyDataSetChanged();
        }
        if (scroll && at >= 0) grid.setSelection(Math.max(0, at - 1));
    }

    private void pick(int i) {
        if (songs == null || i >= songs.size()) return;
        picked = songs.get(i).getQueueId();
        rows.notifyDataSetChanged();
        Media.get(getContext()).playQueue(picked);
    }

    private static final class Row extends FrameLayout {
        final TextView title, artist;
        final ImageView mark;
        int at;

        Row(Context c) {
            super(c);
            title = Ui.add(this, Ui.text(c, 27, Ui.medium, W1), 14, 6, 400, 36);
            artist = Ui.add(this, Ui.text(c, 21, Ui.regular, W2), 14, 42, 400, 28);
            mark = Ui.add(this, Ui.icon(c, R.drawable.ic_volume, W1), 430, 23, 32, 32);
        }
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() {
            return songs == null ? 0 : songs.size();
        }

        @Override public Object getItem(int i) {
            return songs.get(i);
        }

        @Override public long getItemId(int i) {
            return i;
        }

        @Override public View getView(int i, View old, ViewGroup parent) {
            Row r = old instanceof Row ? (Row) old : null;
            if (r == null) {
                final Row n = r = new Row(getContext());
                n.setLayoutParams(new GridView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.px(ROW)));
                Ui.pressable(n, 20);
                n.setOnClickListener(v -> pick(n.at));
            }
            r.at = i;
            MediaSession.QueueItem q = songs.get(i);
            CharSequence t = q.getDescription().getTitle(), a = q.getDescription().getSubtitle();
            boolean on = picked >= 0 ? q.getQueueId() == picked : i == now;
            r.title.setText(t == null ? "Unknown song" : t.toString());
            r.title.setTypeface(on ? Ui.bold : Ui.medium);
            r.artist.setText(a == null ? "" : a.toString());
            r.mark.setVisibility(on ? VISIBLE : INVISIBLE);
            r.setBackground(on ? Ui.round(0x2EFFFFFF, 20) : null);
            return r;
        }
    }
}
