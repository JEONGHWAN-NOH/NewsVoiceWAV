package com.newsvoice.tts;

import android.content.Context;
import android.content.SharedPreferences;

/** Local-only configuration; no default URL or credential is provisioned. */
public final class AppPrefs {
    private AppPrefs() { }
    private static final String NAME = "newsvoice_v5";
    public static SharedPreferences get(Context c) {
        return c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }
    public static void status(Context c, String value) {
        get(c).edit().putString("status", value).putLong("status_at", System.currentTimeMillis()).apply();
    }
    public static final String GOOGLE_TTS = "com.google.android.tts";
    public static String enginePackage(Context c) {return GOOGLE_TTS;}
    public static int presetIndex(Context c) {return get(c).getInt("preset", 4);}
    public static boolean videoEnabled(Context c) {return get(c).getBoolean("video", true);}
    static boolean liteVideo(Context context) { return get(context).getBoolean("lite_video",true); }
    static void setLiteVideo(Context context,boolean enabled) {
        get(context).edit().putBoolean("lite_video",enabled).apply();
    }
    static boolean pageMode(Context c){return get(c).getBoolean("page_mode",true);}
    static boolean keepWav(Context c){return get(c).getBoolean("keep_wav",false);}
    static NewsVideoComposer.Quality videoQuality(Context c){
        String value=get(c).getString("manual_quality","ULTRA");
        if("FULL".equals(value))return NewsVideoComposer.Quality.FULL;
        if("KAKAO".equals(value))return NewsVideoComposer.Quality.KAKAO;
        return NewsVideoComposer.Quality.ULTRA;
    }
    static void setVideoQuality(Context c,NewsVideoComposer.Quality quality){get(c).edit().putString("manual_quality",quality.name()).apply();}
    static void disableAuto(Context c){get(c).edit().remove("server").remove("token").putBoolean("auto",false).apply();}
    public static String voiceName(Context c) {return get(c).getString("voice", "");}
    public static float speed(Context c) {return get(c).getFloat("speed", 1.25f);}
    public static float pitch(Context c) {return get(c).getFloat("pitch", 1.00f);}
}
