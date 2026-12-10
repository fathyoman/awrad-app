package com.fathyoman.awrad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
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

    static boolean has(Context c) {
        return c.getSharedPreferences(PREF, 0).contains(KEY);
    }

    static boolean check(Context c, String pin) {
        String h = hash(pin);
        return h != null && h.equals(c.getSharedPreferences(PREF, 0).getString(KEY, ""));
    }

    /**
     * Writes the gate's one and only secret, and does not return until it is on
     * disk. commit(), not apply(): the screen tells him the password was saved,
     * and a process kill right after that must not lose it (learnings batch,
     * docs/DECISIONS.md). Returns false when the write did not reach the disk.
     */
    static boolean set(Context c, String pin) {
        String h = hash(pin);
        if (h == null) {
            return false;
        }
        return c.getSharedPreferences(PREF, 0).edit().putString(KEY, h).commit();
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

    /** 4 to 8 digits: the shape every admin gate asks for. Shared with the
     *  admin-center screen so it cannot save something the gate cannot accept. */
    static boolean valid(String p) {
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

    /** Every admin gate calls this: set a PIN on first use, otherwise ask for it. */
    static void gate(final Activity a, final Runnable ok) {
        if (!has(a)) {
            setPinDialog(a, "اضبط الرقم السري للإدارة (من 4 لـ 8 أرقام)", ok);
            return;
        }
        final EditText input = pinField(a, "الرقم السري");
        new ImgBuilder(a)
                .setTitle("الإدارة")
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

    private static void setPinDialog(final Activity a, String title, final Runnable ok) {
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
                if (!set(a, p1v)) {
                    Toast.makeText(a, "تعذر الحفظ، حاول تاني", Toast.LENGTH_SHORT).show();
                    return;
                }
                dlg.dismiss();
                if (ok != null) {
                    ok.run();
                }            }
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
                if (!set(a, p1v)) {
                    Toast.makeText(a, "تعذر الحفظ، حاول تاني", Toast.LENGTH_SHORT).show();
                    return;
                }
                dlg.dismiss();
                Toast.makeText(a, "تم تغيير الرقم السري", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
