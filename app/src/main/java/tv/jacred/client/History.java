package tv.jacred.client;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The recently watched titles, shown on the home screen so a rewatch is two clicks. One entry
 * per title: playing another release of the same movie replaces it rather than adding a card.
 */
final class History {
    /** Cards on the strip. Playing an eleventh title drops the oldest. */
    private static final int LIMIT = 10;

    static final class Entry {
        final String title;
        final String magnet;
        final String poster;
        final String fileName;
        final long time;

        Entry(String title, String magnet, String poster, String fileName, long time) {
            this.title = title;
            this.magnet = magnet;
            this.poster = poster;
            this.fileName = fileName;
            this.time = time;
        }

        private JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("title", title);
            json.put("magnet", magnet);
            json.put("poster", poster);
            json.put("file", fileName);
            json.put("time", time);
            return json;
        }

        /**
         * Whether both entries are the same title, whatever the release. The TMDB poster is the
         * identity when both have one (every release opened from a TMDB title carries it, and
         * it tells apart two films with one name); the title is the fallback for a free-text
         * search, and the same magnet is always the same title.
         */
        boolean sameTitle(Entry other) {
            if (magnet.equals(other.magnet)) {
                return true;
            }
            if (!poster.isEmpty() && !other.poster.isEmpty()) {
                return poster.equals(other.poster);
            }
            return !title.isEmpty() && title.equalsIgnoreCase(other.title);
        }

        private static Entry fromJson(JSONObject json) {
            return new Entry(
                    json.optString("title", ""),
                    json.optString("magnet", ""),
                    json.optString("poster", ""),
                    json.optString("file", ""),
                    json.optLong("time", 0L));
        }
    }

    private final Prefs prefs;

    History(Prefs prefs) {
        this.prefs = prefs;
    }

    List<Entry> all() {
        List<Entry> entries = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.get(Prefs.HISTORY, "[]"));
            for (int i = 0; i < array.length() && entries.size() < LIMIT; i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) {
                    add(entries, Entry.fromJson(item));
                }
            }
        } catch (Exception ignored) {
            // Corrupt history is not worth a crash; start over instead.
        }
        return entries;
    }

    /** Moves this title to the front, replacing any earlier entry for it, whichever release. */
    void remember(Entry entry) {
        List<Entry> kept = new ArrayList<>();
        kept.add(entry);
        for (Entry old : all()) {
            if (kept.size() < LIMIT) {
                add(kept, old);
            }
        }
        save(kept);
    }

    /**
     * Appends unless the list, newest first, already holds this title. Reading through it also
     * folds the duplicates that history saved before entries were one per title.
     */
    private static void add(List<Entry> entries, Entry entry) {
        for (Entry existing : entries) {
            if (existing.sameTitle(entry)) {
                return;
            }
        }
        entries.add(entry);
    }

    /** Removes one title from the strip, every release of it, leaving the rest in order. */
    void remove(Entry removed) {
        List<Entry> kept = new ArrayList<>();
        for (Entry entry : all()) {
            if (!entry.sameTitle(removed)) {
                kept.add(entry);
            }
        }
        save(kept);
    }

    void clear() {
        prefs.set(Prefs.HISTORY, "[]");
    }

    private void save(List<Entry> entries) {
        try {
            JSONArray array = new JSONArray();
            for (Entry entry : entries) {
                array.put(entry.toJson());
            }
            prefs.set(Prefs.HISTORY, array.toString());
        } catch (Exception ignored) {
            // Failing to persist history must not interrupt playback.
        }
    }
}
