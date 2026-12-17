package bookstore.common;

import java.util.List;

/** 构造存储过程所需的 JSON 参数。 */
public final class Json {

    private Json() {
    }

    public static String pairs(List<long[]> rows, String k1, String k2) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append("{\"").append(k1).append("\":").append(rows.get(i)[0])
              .append(",\"").append(k2).append("\":").append(rows.get(i)[1]).append('}');
        }
        return sb.append(']').toString();
    }

    /** 采购明细：{"book_id":1,"quantity":10,"unit_cost":35.00}。 */
    public static String poItems(List<String[]> rows) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < rows.size(); i++) {
            String[] r = rows.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"book_id\":").append(r[0])
              .append(",\"quantity\":").append(r[1])
              .append(",\"unit_cost\":").append(r[2]).append('}');
        }
        return sb.append(']').toString();
    }

    /** 键值成对传入（k1,v1,k2,v2,…）构造 JSON 对象。 */
    public static String obj(String... kv) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (i > 0) sb.append(',');
            sb.append('"').append(kv[i]).append("\":\"").append(esc(kv[i + 1])).append('"');
        }
        return sb.append('}').toString();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
