package com.feveral.seniorhigh.utility;

import android.content.Context;
import android.net.Uri;

import com.feveral.seniorhigh.Config;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Trip.com affiliate promos shown in the banner slot instead of AdMob.
 * Live campaigns come from TripPromoFeed; PROMOS below is the always-available fallback.
 * Keep this list in sync with seniorhigh-ios/seniorhigh/utils/AdManager.swift.
 */
public class TripComAffiliate {

    public static class Promo {
        public final String id;
        public final String emoji;
        public final String title;
        public final String subtitle;
        public final String url;
        /** Remote campaign image (2:1), or null to show the emoji. */
        public final String imageUrl;

        Promo(String id, String emoji, String title, String subtitle, String url) {
            this(id, emoji, title, subtitle, url, null);
        }

        Promo(String id, String emoji, String title, String subtitle, String url, String imageUrl) {
            this.id = id;
            this.emoji = emoji;
            this.title = title;
            this.subtitle = subtitle;
            this.url = url;
            this.imageUrl = imageUrl;
        }
    }

    public static final List<Promo> PROMOS = Arrays.asList(
            new Promo("flight_tyo", "✈️", "東京機票特價", "台北飛東京特價機票・即時比價",
                    "https://tw.trip.com/flights/taipei-to-tokyo/airfares-tpe-tyo/"),
            new Promo("flight_osa", "✈️", "大阪機票優惠", "台北飛大阪機票優惠・即時比價",
                    "https://tw.trip.com/flights/taipei-to-osaka/airfares-tpe-osa/"),
            new Promo("flight_sel", "✈️", "首爾機票特價", "台北飛首爾特價機票",
                    "https://tw.trip.com/flights/taipei-to-seoul/airfares-tpe-sel/"),
            new Promo("flight_bkk", "✈️", "曼谷機票優惠", "台北飛曼谷機票優惠",
                    "https://tw.trip.com/flights/taipei-to-bangkok/airfares-tpe-bkk/"),
            new Promo("flight_oka", "✈️", "沖繩機票優惠", "台北飛沖繩那霸機票優惠",
                    "https://tw.trip.com/flights/taipei-to-okinawa/airfares-tpe-oka/"),
            new Promo("hotel_tyo", "🏨", "東京住哪好？", "新宿、上野、淺草熱門飯店推薦",
                    "https://tw.trip.com/hotels/tokyo-hotels-list-228/"),
            new Promo("hotel_osa", "🏨", "大阪住宿推薦", "難波、心齋橋、梅田飯店一次看",
                    "https://tw.trip.com/hotels/osaka-hotels-list-219/"),
            new Promo("hotel_sel", "🏨", "首爾住宿推薦", "精選首爾飯店・平價好評",
                    "https://tw.trip.com/hotels/seoul-hotels-list-274/"),
            new Promo("hotel_bkk", "🏨", "曼谷住宿推薦", "暹羅、素坤逸熱門飯店",
                    "https://tw.trip.com/hotels/bangkok-hotels-list-359/"),
            new Promo("deals", "🎁", "Trip.com 本月優惠碼", "機票、飯店折扣活動整理",
                    "https://tw.trip.com/sale/deals/")
    );

    private static final Random random = new Random();

    public static boolean shouldShowAffiliate() {
        return random.nextDouble() < Config.AFFILIATE_BANNER_RATIO;
    }

    /**
     * Half the time a live Trip.com campaign (when the feed has valid ones), otherwise a built-in
     * flight / hotel promo, so users often land directly on a bookable route or hotel list.
     */
    public static Promo randomPromo(Context context) {
        List<Promo> live = TripPromoFeed.activeCampaigns(context);
        List<Promo> pool = (live.isEmpty() || random.nextBoolean()) ? PROMOS : live;
        return pool.get(random.nextInt(pool.size()));
    }

    /**
     * Appends affiliate params. trip_sub1 carries "seniorhigh_android_{placement}_{promoId}"
     * so the Trip.com dashboard shows which slot / promo converts.
     */
    public static String wrap(String url, String placement, String promoId) {
        Uri uri = Uri.parse(url);
        Uri.Builder builder = uri.buildUpon().clearQuery();
        for (String key : uri.getQueryParameterNames()) {
            if (isAffiliateKey(key)) continue;
            for (String value : uri.getQueryParameters(key)) {
                builder.appendQueryParameter(key, value);
            }
        }
        return builder
                .appendQueryParameter("Allianceid", Config.TRIPCOM_ALLIANCE_ID)
                .appendQueryParameter("SID", Config.TRIPCOM_SID)
                .appendQueryParameter("trip_sub1", "seniorhigh_android_" + placement + "_" + promoId)
                .appendQueryParameter("trip_sub3", Config.TRIPCOM_SUB3)
                .build()
                .toString();
    }

    private static boolean isAffiliateKey(String key) {
        return key.equals("Allianceid") || key.equals("SID")
                || key.equals("trip_sub1") || key.equals("trip_sub3");
    }
}
