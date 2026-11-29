package com.feveral.seniorhigh;

/**
 * Created by feveral on 2018/8/20.
 */

public class Config {

    // Hybrid banner: probability (0.0 ~ 1.0) that a banner slot shows a Trip.com
    // affiliate promo instead of AdMob. Raise toward 1.0 to phase AdMob out.
    public static final double AFFILIATE_BANNER_RATIO = 0.5;

    // Trip.com affiliate tracking params (seniorhigh SID).
    public static final String TRIPCOM_ALLIANCE_ID = "8077147";
    public static final String TRIPCOM_SID = "337271999";
    public static final String TRIPCOM_SUB3 = "D21678421";

    // Live Trip.com campaigns (see seniorhigh-web/TRIP_PROMOS.md). A feed whose updatedAt is
    // older than this is ignored and the static promos are shown instead.
    public static final String TRIP_PROMOS_URL = "https://seniorhigh.memery.app/trip-promos.json";
    public static final int TRIP_PROMOS_MAX_AGE_DAYS = 45;

    public static final String TABLE_NAME_DESIGNATED = "Designated";
    public static final String TABLE_NAME_BASIC = "Basic";
    public static final String TABLE_NAME_UNIFY = "Unify";
    public static final String TABLE_NAME_FAVORITE = "Favorite";

    public static final String DESIGNATED_FIRST_YEAR = "115";
    public static final String DESIGNATED_SECOND_YEAR = "114";

    public static final String BASIC_FIRST_YEAR = "115";
    public static final String BASIC_SECOND_YEAR = "114";

    public static final String UNIFY_FIRST_YEAR = "115";
    public static final String UNIFY_SECOND_YEAR = "114";

    public static final int DESIGNATED_EXAMINE_YEAR = 2026;
    public static final int DESIGNATED_EXAMINE_MONTH = 7; // 1 for January, 2 for February, ...
    public static final int DESIGNATED_EXAMINE_DAY = 1;

    public static final int BASIC_EXAMINE_YEAR = 2027;
    public static final int BASIC_EXAMINE_MONTH = 1; // 1 for January, 2 for February, ...
    public static final int BASIC_EXAMINE_DAY = 13;

    public static final int UNIFY_EXAMINE_YEAR = 2026;
    public static final int UNIFY_EXAMINE_MONTH = 5; // 1 for January, 2 for February, ...
    public static final int UNIFY_EXAMINE_DAY = 1;

    public static final String USER_DB_FILE_NAME = "user.db";
    public static final int USER_DB_VERSION = 1;

    private static final String dataBaseFileName = "grade_2026_1122.db";
    private static final int databaseResourceId = R.raw.grade_2026_1122;

    public static String getDataBaseFileName(){
        return dataBaseFileName;
    }
    public static int getDatabaseResourceId(){
        return databaseResourceId;
    }
}
