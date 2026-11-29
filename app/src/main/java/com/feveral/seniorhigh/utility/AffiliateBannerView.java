package com.feveral.seniorhigh.utility;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.TypedArray;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import com.feveral.seniorhigh.R;

/** A 50dp banner that replaces the AdMob BANNER slot with a Trip.com affiliate promo. */
public class AffiliateBannerView extends LinearLayout {

    public AffiliateBannerView(Context context, TripComAffiliate.Promo promo, String placement) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(50));
        setPadding(dp(14), dp(6), dp(12), dp(6));
        setBackgroundColor(ContextCompat.getColor(context, R.color.surface));
        setClickable(true);
        setFocusable(true);
        setForeground(selectableBackground(context));
        setContentDescription(promo.title + "，" + promo.subtitle);

        if (promo.imageUrl != null) {
            ImageView image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable placeholder = new GradientDrawable();
            placeholder.setCornerRadius(dp(6));
            placeholder.setColor(ContextCompat.getColor(context, R.color.surface_variant));
            image.setBackground(placeholder);
            image.setClipToOutline(true);
            addView(image, new LayoutParams(dp(76), dp(38)));
            loadImage(image, promo.imageUrl);
        } else {
            TextView icon = new TextView(context);
            icon.setText(promo.emoji);
            icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            addView(icon, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        }

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        LayoutParams textsParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        textsParams.setMarginStart(dp(12));
        textsParams.setMarginEnd(dp(8));
        addView(texts, textsParams);

        TextView title = new TextView(context);
        title.setText(promo.title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(ContextCompat.getColor(context, R.color.ink));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title);

        TextView subtitle = new TextView(context);
        subtitle.setText(promo.subtitle + "・Trip.com");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        subtitle.setTextColor(ContextCompat.getColor(context, R.color.ink_secondary));
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(subtitle);

        TextView cta = new TextView(context);
        cta.setText("看優惠 ›");
        cta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cta.setTypeface(Typeface.DEFAULT_BOLD);
        cta.setTextColor(ContextCompat.getColor(context, R.color.on_amber_container));
        cta.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(dp(14));
        pill.setColor(ContextCompat.getColor(context, R.color.amber_container));
        cta.setBackground(pill);
        addView(cta, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        String url = TripComAffiliate.wrap(promo.url, placement, promo.id);
        setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                v.getContext().startActivity(intent);
            } catch (ActivityNotFoundException ignored) {
            }
        });
    }

    private static final LruCache<String, Bitmap> imageCache = new LruCache<>(16);

    /** Loads the campaign image off the main thread; on failure the placeholder stays. */
    private static void loadImage(ImageView view, String url) {
        Bitmap cached = imageCache.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                try (InputStream in = conn.getInputStream()) {
                    Bitmap bitmap = BitmapFactory.decodeStream(in);
                    if (bitmap == null) return;
                    imageCache.put(url, bitmap);
                    view.post(() -> view.setImageBitmap(bitmap));
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private android.graphics.drawable.Drawable selectableBackground(Context context) {
        TypedArray a = context.obtainStyledAttributes(new int[]{android.R.attr.selectableItemBackground});
        android.graphics.drawable.Drawable d = a.getDrawable(0);
        a.recycle();
        return d;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
