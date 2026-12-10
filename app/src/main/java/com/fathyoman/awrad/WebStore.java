package com.fathyoman.awrad;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.JavascriptInterface;

/**
 * بيانات صفحات الأدوات (localStorage) وعلاقتها بالنسخة الاحتياطية.
 *
 * النسخة الاحتياطية كانت بتشيل SharedPreferences بس، فكل اللي المستخدم بيعمله في صفحات
 * الأدوات (أوراد مضافة، إعدادات الورد، سجل) كان بيضيع لما يستعيد النسخة. الصفحة بتبعت صورة
 * من localStorage عبر الجسر AwStore، والنسخة بتاخدها كـJSON، والاستعادة بتحفظها كـpending
 * والصفحة بتطبّقها أول ما تفتح (قرار فتحي: الطريقة بالجافاسكريبت).
 */
final class WebStore {
    private static final String NS = "awrad_webstore";

    private WebStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(NS, 0);
    }

    /** آخر صورة من localStorage وصلت من الصفحة. */
    static String snapshot(Context c) {
        String v = sp(c).getString("json", "");
        return v == null ? "" : v;
    }

    /** صورة مستعادة من نسخة احتياطية، مستنية الصفحة تفتح وتاخدها. */
    static String pending(Context c) {
        String v = sp(c).getString("pending", "");
        return v == null ? "" : v;
    }

    static void setPending(Context c, String json) {
        sp(c).edit().putString("pending", json == null ? "" : json).apply();
    }

    static void clearPending(Context c) {
        sp(c).edit().remove("pending").apply();
    }

    /** الجسر اللي الصفحة بتنادي عليه: AwStore.save / pending / applied. */
    public static final class Bridge {
        private final Context c;

        public Bridge(Context c) {
            this.c = c.getApplicationContext();
        }

        @JavascriptInterface
        public void save(String json) {
            if (json != null) {
                sp(c).edit().putString("json", json).apply();
            }
        }

        @JavascriptInterface
        public String pending() {
            return WebStore.pending(c);
        }

        @JavascriptInterface
        public void applied() {
            WebStore.clearPending(c);
        }
    }
}
