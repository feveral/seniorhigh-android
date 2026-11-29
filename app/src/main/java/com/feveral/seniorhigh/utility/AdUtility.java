package com.feveral.seniorhigh.utility;

import android.content.Context;
import android.view.ViewGroup;

import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;

import java.util.Arrays;

public class AdUtility {

    public static void initialize(Context context) {
        TripPromoFeed.refresh(context);
        MobileAds.initialize(context, initializationStatus -> {});
    }

    /**
     * Hybrid banner: with probability Config.AFFILIATE_BANNER_RATIO the AdView is swapped
     * in place (same id + layout params) for a Trip.com affiliate banner, otherwise AdMob loads.
     *
     * @param placement short slot name used for affiliate tracking (trip_sub1)
     * @param admobDelaySeconds delay before requesting AdMob (0 for none)
     */
    public static void loadBanner(AdView adView, String placement, int admobDelaySeconds) {
        if (adView == null) return;
        if (TripComAffiliate.shouldShowAffiliate() && replaceWithAffiliate(adView, placement)) {
            return;
        }
        if (admobDelaySeconds > 0) {
            DelayUtility.delay(admobDelaySeconds, () -> loadAd(adView));
        } else {
            loadAd(adView);
        }
    }

    public static void loadBanner(AdView adView, String placement) {
        loadBanner(adView, placement, 0);
    }

    private static boolean replaceWithAffiliate(AdView adView, String placement) {
        if (!(adView.getParent() instanceof ViewGroup)) return false;
        ViewGroup parent = (ViewGroup) adView.getParent();
        int index = parent.indexOfChild(adView);
        AffiliateBannerView banner = new AffiliateBannerView(
                adView.getContext(), TripComAffiliate.randomPromo(adView.getContext()), placement);
        banner.setId(adView.getId());
        ViewGroup.LayoutParams params = adView.getLayoutParams();
        parent.removeViewAt(index);
        adView.destroy();
        parent.addView(banner, index, params);
        return true;
    }

    public static void loadAd(AdView adView) {
        adView.post(() -> {
            AdRequest adRequest = new AdRequest.Builder().build();
            adView.loadAd(adRequest);
        });
    }

    public static void setTestDeviceIds() {
        RequestConfiguration config = new RequestConfiguration.Builder()
                .setTestDeviceIds(Arrays.asList("B3EEABB8EE11C2BE770B684D95219ECB"))
                .build();
        MobileAds.setRequestConfiguration(config);
    }
}
