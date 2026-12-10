import com.fathyoman.awrad.*;
import org.json.*;
import java.lang.reflect.*;

public class TestAdminEdit {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean cond) {
        if (cond) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }
    static Class<?> S;
    static Object call(String m, Object... args) throws Exception {
        for (Method mm : S.getDeclaredMethods()) {
            if (!mm.getName().equals(m)) continue;
            if (mm.getParameterCount() != args.length) continue;
            mm.setAccessible(true);
            return mm.invoke(null, args);
        }
        throw new RuntimeException("no method " + m);
    }
    public static void main(String[] a) throws Exception {
        S = Class.forName("com.fathyoman.awrad.AdminEditStore");
        JSONObject ov = new JSONObject();
        String web = "web:awliya/index.html";
        String act = "act:MenuActivity";

        JSONObject t = new JSONObject().put("op","text").put("sel","div:nth-of-type(1)").put("html","نص جديد");
        Object id1 = call("put", ov, web, t);
        ok("put returns id", "w1".equals(id1));
        ok("list has 1", ((JSONArray) call("list", ov, web)).length() == 1);

        JSONObject d = new JSONObject().put("op","del").put("sel","div:nth-of-type(2)");
        Object id2 = call("put", ov, web, d);
        ok("second id w2", "w2".equals(id2));
        ok("count 2", ((Integer) call("count", ov, web)) == 2);

        JSONObject ad = new JSONObject().put("op","add").put("parent","body").put("after","div:nth-of-type(2)")
                .put("kind","card").put("html","كرت جديد");
        call("put", ov, web, ad);
        ok("count 3", ((Integer) call("count", ov, web)) == 3);

        ok("bad op rejected", call("put", ov, web, new JSONObject().put("op","hack")) == null);
        ok("bad screen rejected", call("put", ov, "noscreen", t) == null);

        // native screen gets n-prefixed ids
        Object idn = call("put", ov, act, new JSONObject().put("op","hide").put("sel","0/1/2"));
        ok("native id n1", "n1".equals(idn));

        // survives a round trip through text (what Data.save writes)
        JSONObject re = new JSONObject(ov.toString());
        ok("roundtrip count", ((Integer) call("count", re, web)) == 3);
        ok("roundtrip native", ((Integer) call("count", re, act)) == 1);

        // remove one
        ok("remove w2", (Boolean) call("remove", ov, web, "w2"));
        ok("after remove 2", ((Integer) call("count", ov, web)) == 2);
        ok("remove missing false", !((Boolean) call("remove", ov, web, "w9")));

        // removeLast drops the add
        JSONObject last = (JSONObject) call("removeLast", ov, web);
        ok("removeLast is the add", last != null && "add".equals(last.optString("op")));
        ok("after removeLast 1", ((Integer) call("count", ov, web)) == 1);

        // ids keep counting up, never reuse
        Object id3 = call("put", ov, web, new JSONObject().put("op","text").put("sel","p").put("html","x"));
        ok("no id reuse", "w4".equals(id3));

        ok("has", (Boolean) call("has", ov));
        ok("screenKeys", ((java.util.List) call("screenKeys", ov)).size() == 2);
        ok("countAll", ((Integer) call("countAll", ov)) == 3);

        // flatten for publish
        java.util.TreeMap<String,String> items = (java.util.TreeMap<String,String>) call("items", ov);
        ok("items size", items.size() == 3);
        ok("items has text row", items.containsKey("e|" + web + "|w1"));
        ok("items text value", "text|div:nth-of-type(1)|نص جديد".equals(items.get("e|" + web + "|w1")));

        // clear
        ok("clear returns n", ((Integer) call("clear", ov, web)) == 2);
        ok("after clear 0", ((Integer) call("count", ov, web)) == 0);
        ok("other screen untouched", ((Integer) call("count", ov, act)) == 1);

        // malformed input never throws
        JSONObject junk = new JSONObject("{\"edit\":{\"screens\":{\"web:x\":{\"ops\":[null,3,\"s\"]}}}}");
        ok("junk list is empty", ((JSONArray) call("list", junk, "web:x")).length() == 0);
        ok("null overlay safe", ((JSONArray) call("list", null, web)).length() == 0);
        ok("null overlay put null", call("put", null, web, t) == null);

        // ---- shipped edits + merge
        String shippedJson = "{\"v\":1,\"screens\":{\"web:awliya/index.html\":{\"ops\":["
            + "{\"id\":\"s1\",\"op\":\"text\",\"sel\":\"p:nth-of-type(1)\",\"html\":\"من الباك\"},"
            + "{\"id\":\"s2\",\"op\":\"text\",\"sel\":\"p:nth-of-type(2)\",\"html\":\"لم يلمسه\"},"
            + "{\"id\":\"s3\",\"op\":\"add\",\"parent\":\"body\",\"after\":\"p:nth-of-type(9)\",\"kind\":\"text\",\"html\":\"اضافة الباك\"}"
            + "]}}}";
        JSONObject ship = (JSONObject) call("shipped", shippedJson);
        ok("shipped parses", ((Integer) call("count", ship, web)) == 3);
        ok("shipped tolerates junk", ((JSONArray) call("list", (JSONObject) call("shipped", "not json"), web)).length() == 0);
        JSONObject nested = (JSONObject) call("shipped", "{\"edit\":" + shippedJson + "}");
        ok("shipped accepts wrapped form", ((Integer) call("count", nested, web)) == 3);

        JSONObject loc = new JSONObject();
        call("put", loc, web, new JSONObject().put("op","text").put("sel","p:nth-of-type(1)").put("html","تعديل الجهاز"));
        call("put", loc, web, new JSONObject().put("op","add").put("parent","body").put("after","p:nth-of-type(1)").put("kind","card").put("html","كرت الجهاز"));
        JSONArray merged = (JSONArray) call("merge", call("list", ship, web), call("list", loc, web));
        ok("merge keeps local first", "تعديل الجهاز".equals(merged.getJSONObject(0).optString("html")));
        String joined = merged.toString();
        ok("local wins on same element", joined.indexOf("من الباك") < 0);
        ok("untouched shipped edit survives", joined.indexOf("لم يلمسه") >= 0);
        ok("shipped add survives", joined.indexOf("اضافة الباك") >= 0);
        ok("local add survives", joined.indexOf("كرت الجهاز") >= 0);
        ok("merge size", merged.length() == 4);

        // ---- statuses: ok / fail / re-armed, and export stamping
        JSONObject st = new JSONObject();
        String idA = (String) call("put", st, web, new JSONObject().put("op","text").put("sel","p").put("html","a"));
        ok("status ok set", (Boolean) call("setStatus", st, web, idA, "ok"));
        ok("status same value is a no-op", !((Boolean) call("setStatus", st, web, idA, "ok")));
        ok("status fail set", (Boolean) call("setStatus", st, web, idA, "fail"));
        JSONObject got = (JSONObject) call("get", st, web, idA);
        ok("status stored", "fail".equals(got.optString("st")));
        ok("resend clears status", (Boolean) call("setStatus", st, web, idA, ""));
        ok("status unknown id false", !((Boolean) call("setStatus", st, web, "nope", "ok")));
        int marked = (Integer) call("markExported", st, 1700000000000L);
        ok("markExported stamps one", marked == 1);
        ok("exp stamped", ((JSONObject) call("get", st, web, idA)).optLong("exp") == 1700000000000L);
        ok("markExported second run stamps none", ((Integer) call("markExported", st, 1800000000000L)) == 0);

        // ---- upsert: state ops replace instead of stacking
        JSONObject up = new JSONObject();
        String idS = (String) call("upsert", up, act, new JSONObject().put("op","size").put("sel","0/1").put("w",100).put("h",50));
        ok("upsert creates", idS != null);
        String idS2 = (String) call("upsert", up, act, new JSONObject().put("op","size").put("sel","0/1").put("w",200).put("h",90));
        ok("upsert keeps one row", ((Integer) call("count", up, act)) == 1);
        ok("upsert keeps the id", idS.equals(idS2));
        JSONObject sizeOp = (JSONObject) call("get", up, act, idS);
        ok("upsert replaces the value", sizeOp.optInt("w") == 200 && sizeOp.optInt("h") == 90);
        call("upsert", up, act, new JSONObject().put("op","move").put("sel","0/1").put("tx",12).put("ty",-6));
        String mvId = (String) call("upsert", up, act, new JSONObject().put("op","move").put("sel","0/1").put("tx",24).put("ty",-6));
        ok("move stays one row", ((Integer) call("count", up, act)) == 2);
        JSONObject moveOp = (JSONObject) call("get", up, act, mvId);
        ok("move is absolute", moveOp != null && moveOp.optInt("tx") == 24 && moveOp.optInt("ty") == -6);
        java.util.TreeMap<String,String> mitems = (java.util.TreeMap<String,String>) call("items", up);
        ok("move exported", mitems.containsValue("move|0/1|24|-6"));

        System.out.println("\n" + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
