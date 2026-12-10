package com.fathyoman.awrad;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Picks one picture for an element and records it as an edit op. Lives on its own
 * so no existing screen has to grow a result handler: the picker opens, copies the
 * chosen image into the overlay file store (the same place publish already reads
 * files from), writes the op, and finishes.
 */
public class AdminPickActivity extends Activity {

    private static final int REQ = 91;

    private String key;
    private String sel;
    private String cls;

    static void start(Activity a, String key, String sel, String cls) {
        if (key == null || sel == null) {
            return;
        }
        Intent i = new Intent(a, AdminPickActivity.class);
        i.putExtra("key", key);
        i.putExtra("sel", sel);
        i.putExtra("cls", cls);
        a.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Data.adminSessionActive()) {
            finish();
            return;
        }
        key = getIntent().getStringExtra("key");
        sel = getIntent().getStringExtra("sel");
        cls = getIntent().getStringExtra("cls");
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ);
        } catch (Throwable t) {
            finish();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ || res != RESULT_OK || data == null || data.getData() == null) {
            finish();
            return;
        }
        try {
            Uri u = data.getData();
            File dir = new File(getFilesDir(), "overlay/admin");
            if (!dir.isDirectory() && !dir.mkdirs()) {
                finish();
                return;
            }
            String ext = "jpg";
            String mime = getContentResolver().getType(u);
            if (mime != null && mime.contains("png")) {
                ext = "png";
            } else if (mime != null && mime.contains("webp")) {
                ext = "webp";
            }
            File out = new File(dir, "img-" + System.currentTimeMillis() + "." + ext);
            InputStream in = getContentResolver().openInputStream(u);
            FileOutputStream fos = new FileOutputStream(out);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
            }
            in.close();
            fos.close();

            JSONObject op = new JSONObject();
            op.put("op", "image");
            op.put("sel", sel);
            op.put("cls", cls == null ? "" : cls);
            op.put("rel", "overlay/admin/" + out.getName());
            if (AdminEditStore.upsert(Data.overlayRef(), key, op) != null) {
                Data.save();
                Extras.audit("admin edit image " + key + " " + sel + " -> " + out.getName());
                Toast.makeText(this, "تم تغيير الصورة", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            Data.log("admin pick image failed: " + t);
            Toast.makeText(this, "تعذّر حفظ الصورة", Toast.LENGTH_SHORT).show();
        }
        finish();
    }
}
