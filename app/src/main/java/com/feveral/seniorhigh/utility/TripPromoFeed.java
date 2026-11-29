package com.feveral.seniorhigh.utility;

import android.content.Context;
import android.content.SharedPreferences;

import com.feveral.seniorhigh.Config;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

/**
 * Remote Trip.com campaign feed (seniorhigh-web/public/trip-promos.json, see TRIP_PROMOS.md).
 *
 * Fallback rules:
 *  - fetch failure -> last cached feed;
 *  - feed whose updatedAt is older than Config.TRIP_PROMOS_MAX_AGE_DAYS -> ignored entirely;
 *  - campaigns before start / after end -> skipped;
 *  - nothing usable -> caller falls back to the static TripComAffiliate.PROMOS.
 */
public class TripPromoFeed {

    private static final String PREFS = "trip_promo_feed";
    private static final String KEY_JSON = "json";
    private static volatile boolean fetching = false;

    /** Refreshes the cached feed in the background. Safe to call on every launch. */
    public static void refresh(Context context) {
        if (fetching) return;
        fetching = true;
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                String body = download(Config.TRIP_PROMOS_URL);
                parse(body, new Date()); // validate before caching
                prefs(app).edit().putString(KEY_JSON, body).apply();
            } catch (Exception ignored) {
                // keep previous cache
            } finally {
                fetching = false;
            }
        }).start();
    }

    /** Campaigns that are currently valid, or an empty list. */
    public static List<TripComAffiliate.Promo> activeCampaigns(Context context) {
        String json = prefs(context).getString(KEY_JSON, null);
        if (json == null) return Collections.emptyList();
        try {
            return parse(json, new Date());
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    static List<TripComAffiliate.Promo> parse(String json, Date now) throws Exception {
        JSONObject root = new JSONObject(json);
        List<TripComAffiliate.Promo> result = new ArrayList<>();

        Date updatedAt = parseDate(root.optString("updatedAt", ""));
        if (updatedAt == null) return result;
        long ageDays = TimeUnit.MILLISECONDS.toDays(now.getTime() - updatedAt.getTime());
        if (ageDays > Config.TRIP_PROMOS_MAX_AGE_DAYS) return result;

        String today = dateFormat().format(now);
        JSONArray campaigns = root.optJSONArray("campaigns");
        if (campaigns == null) return result;
        for (int i = 0; i < campaigns.length(); i++) {
            JSONObject c = campaigns.optJSONObject(i);
            if (c == null) continue;
            String id = c.optString("id", "");
            String title = c.optString("title", "");
            String url = c.optString("url", "");
            String end = c.optString("end", "");
            String start = c.optString("start", "");
            if (id.isEmpty() || title.isEmpty() || !url.startsWith("https://") || parseDate(end) == null) continue;
            // yyyy-MM-dd compares correctly as strings; end date is inclusive.
            if (today.compareTo(end) > 0) continue;
            if (!start.isEmpty() && today.compareTo(start) < 0) continue;
            String image = c.optString("image", "");
            result.add(new TripComAffiliate.Promo(
                    id, "🎁", title, c.optString("subtitle", ""), url,
                    image.startsWith("https://") ? image : null));
        }
        return result;
    }

    private static Date parseDate(String value) {
        if (value == null || value.length() != 10) return null;
        try {
            return dateFormat().parse(value);
        } catch (ParseException e) {
            return null;
        }
    }

    private static SimpleDateFormat dateFormat() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Taipei"));
        f.setLenient(false);
        return f;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String download(String urlString) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlString).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(5000);
        try {
            if (conn.getResponseCode() != 200) throw new IllegalStateException("HTTP " + conn.getResponseCode());
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                return out.toString("UTF-8");
            }
        } finally {
            conn.disconnect();
        }
    }
}
