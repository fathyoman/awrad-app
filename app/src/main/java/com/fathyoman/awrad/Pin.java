package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.security.MessageDigest;

/**
 * Fathy 42876171: numeric PIN gate for admin mode, replacing the biometric gate.
 * First use asks to set a PIN (entered twice); it is stored only as a salted
 * SHA-256 hash on this device. The PIN is never shown and never leaves the phone.
 * Bio.java stays for the dev-edition gate.
 */
final class Pin {
    private Pin() {
    }

    private static final String PREF = "awrad_pin";
    private static final String KEY = "pin_hash_v1";
    private static final String SALT = "awrad.pin.v1:";
    /** Pre-1.496 builds saved the admin password as plain text in the main prefs (Data.prefs, "awrad"). */
    private static final String LEGACY_PREF = "awrad";
    private static final String LEGACY_KEY = "password";

    /**
     * 1.497 put a one-time wipe here, on the reasoning that the shipped default had changed.
     * There was nothing to convert: 1.495 already stored the PIN under this same key with this
     * same salt, so the wipe deleted a hash that was already in the format this build reads. That
     * threw away the user's own PIN and let the shipped default open admin instead. The wipe is
     * gone: a saved PIN is never deleted, and the default opens only a device with no PIN at all.
     *
     * What is left is the cleanup for devices that already ran it. Pre-1.496 builds saved the admin
     * password as plain text in the main prefs and nothing ever removed it, so if no PIN is stored
     * and that text is a usable PIN, adopt it as the PIN (hashed) and drop the plain copy.
     */
    private static void migrate(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREF, 0);
        if (p.contains(KEY)) {
            return;
        }
        SharedPreferences legacy = c.getSharedPreferences(LEGACY_PREF, 0);
        String old = legacy.getString(LEGACY_KEY, null);
        if (old == null) {
            return;
        }
        old = old.trim();
        if (!valid(old)) {
            return;
        }
        String h = hash(old);
        if (h == null) {
            return;
        }
        p.edit().putString(KEY, h).commit();
        legacy.edit().remove(LEGACY_KEY).commit();
    }

    static boolean has(Context c) {
        migrate(c);
        return c.getSharedPreferences(PREF, 0).contains(KEY);
    }

    static boolean check(Context c, String pin) {
        migrate(c);
        // Fathy 80245372: a fresh install has no saved PIN, so the build's default opens it.
        // Once the PIN is changed from the admin centre it lives here and the default stops working.
        String stored = c.getSharedPreferences(PREF, 0).getString(KEY, null);
        String want = stored != null ? stored : hash(Data.DEFAULT_PASSWORD);
        String h = hash(pin);
        return h != null && want != null && h.equals(want);
    }

    static void set(Context c, String pin) {
        migrate(c);
        String h = hash(pin);
        if (h != null) {
            // commit, not apply: «اتحفظ» must mean on disk before the toast, so a change survives
            // the app being closed right after it.
            c.getSharedPreferences(PREF, 0).edit().putString(KEY, h).commit();
        }
    }

    private static String hash(String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((SALT + pin).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(Character.forDigit((b >> 4) & 15, 16));
                sb.append(Character.forDigit(b & 15, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static EditText pinField(Activity a, String hint) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setGravity(Gravity.CENTER);
        return e;
    }

    private static boolean valid(String p) {
        int n = p.length();
        if (n < 4 || n > 8) {
            return false;
        }
        for (int i = 0; i < n; i++) {
            if (!Character.isDigit(p.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** Every admin gate calls this: asks for the PIN, which is the build default until it is changed. */
    static void gate(final Activity a, final Runnable ok) {
        final EditText input = pinField(a, "الرقم السري");
        // No default PIN is printed or hinted on this screen: it is an input field only.
        new ImgBuilder(a)
                .setTitle("الإدارة")
                .setMessage(null)
                .setView(input)
                .setPositiveButton("دخول", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (check(a, input.getText().toString().trim())) {
                            ok.run();
                        } else {
                            Toast.makeText(a, "الرقم السري غير صحيح", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private static LinearLayout box(Activity a, EditText... fields) {
        LinearLayout v = new LinearLayout(a);
        v.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 18);
        v.setPadding(pad, pad / 2, pad, 0);
        for (EditText f : fields) {
            v.addView(f);
        }
        return v;
    }

    /** Set or change the PIN: entered twice, 4-8 digits. Used by the admin centre row. */
    static void setPinDialog(final Activity a, String title, final Runnable ok) {
        final EditText p1 = pinField(a, "الرقم السري الجديد");
        final EditText p2 = pinField(a, "تأكيد الرقم السري");
        final AlertDialog dlg = new ImgBuilder(a)
                .setTitle(title)
                .setView(box(a, p1, p2))
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String p1v = p1.getText().toString().trim();
                String p2v = p2.getText().toString().trim();
                if (!valid(p1v)) {
                    Toast.makeText(a, "الرقم السري من 4 لـ 8 أرقام", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!p1v.equals(p2v)) {
                    Toast.makeText(a, "الرقمان غير متطابقين", Toast.LENGTH_SHORT).show();
                    return;
                }
                set(a, p1v);
                dlg.dismiss();
                if (ok != null) {
                    ok.run();
                }
            }
        });
    }

    /** Change the PIN from inside admin mode: verify the old one first. */
    static void changeDialog(final Activity a) {
        if (!has(a)) {
            setPinDialog(a, "اضبط الرقم السري للإدارة (من 4 لـ 8 أرقام)", new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(a, "تم حفظ الرقم السري", Toast.LENGTH_SHORT).show();
                }
            });
            return;
        }
        final EditText oldP = pinField(a, "الرقم السري الحالي");
        final EditText p1 = pinField(a, "الرقم السري الجديد");
        final EditText p2 = pinField(a, "تأكيد الرقم الجديد");
        final AlertDialog dlg = new ImgBuilder(a)
                .setTitle("تغيير الرقم السري")
                .setView(box(a, oldP, p1, p2))
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!check(a, oldP.getText().toString().trim())) {
                    Toast.makeText(a, "الرقم الحالي غير صحيح", Toast.LENGTH_SHORT).show();
                    return;
                }
                String p1v = p1.getText().toString().trim();
                String p2v = p2.getText().toString().trim();
                if (!valid(p1v)) {
                    Toast.makeText(a, "الرقم السري من 4 لـ 8 أرقام", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!p1v.equals(p2v)) {
                    Toast.makeText(a, "الرقمان غير متطابقين", Toast.LENGTH_SHORT).show();
                    return;
                }
                set(a, p1v);
                dlg.dismiss();
                Toast.makeText(a, "تم تغيير الرقم السري", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
