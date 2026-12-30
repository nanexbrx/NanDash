package com.goldendash.launcher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Playlist Spotify yang disimpan pengguna: nama untuk dipanggil dan URI untuk diputar. */
final class Playlists {
    static final class Item {
        final String name, uri;

        Item(String name, String uri) {
            this.name = name;
            this.uri = uri;
        }
    }

    private Playlists() { }

    static List<Item> list(Context c) {
        List<Item> out = new ArrayList<>();
        String s = c.getSharedPreferences("spotify", Context.MODE_PRIVATE).getString("playlists", null);
        if (s == null) {
            out.add(new Item("Liked Songs", "spotify:collection:tracks"));
            return out;
        }
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Item(o.getString("name"), o.getString("uri")));
            }
        } catch (JSONException ignored) { }
        return out;
    }

    /** Tautan yang sama hanya mengganti namanya. */
    static void put(Context c, Item item) {
        List<Item> l = list(c);
        for (int i = 0; i < l.size(); i++) {
            if (!l.get(i).uri.equals(item.uri)) continue;
            l.set(i, item);
            save(c, l);
            return;
        }
        l.add(item);
        save(c, l);
    }

    static void remove(Context c, String uri) {
        List<Item> l = list(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).uri.equals(uri)) l.remove(i);
        save(c, l);
    }

    private static void save(Context c, List<Item> l) {
        JSONArray a = new JSONArray();
        try {
            for (Item i : l) a.put(new JSONObject().put("name", i.name).put("uri", i.uri));
        } catch (JSONException e) {
            return;
        }
        c.getSharedPreferences("spotify", Context.MODE_PRIVATE).edit().putString("playlists", a.toString()).apply();
    }
}
