package bookstore.common;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 统一 JDBC 访问层。所有业务规则都落在数据库端（存储过程 / 触发器），
 * 应用层只负责参数绑定与结果呈现。
 */
public final class Db {

    private static final String URL = System.getProperty("bookstore.url",
            "jdbc:mysql://127.0.0.1:3306/bookstore?useSSL=false&allowPublicKeyRetrieval=true"
                    + "&serverTimezone=Asia/Shanghai&characterEncoding=UTF-8&useCursorFetch=true");
    private static final String USER = System.getProperty("bookstore.user", "experiment");
    private static final String PASS = System.getProperty("bookstore.password", "experiment");

    static {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("缺少 MySQL JDBC 驱动：请确认 app/lib/mysql-connector-j-8.4.0.jar 在 classpath 中", e);
        }
    }

    private Db() {
    }

    public static String url() {
        return URL;
    }

    public static Connection open() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }

    /** 执行查询并把每行读成列名（小写）到值的映射。 */
    public static List<Row> query(String sql, Object... args) throws SQLException {
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                return rows(rs);
            }
        }
    }

    public static Row one(String sql, Object... args) throws SQLException {
        List<Row> list = query(sql, args);
        return list.isEmpty() ? null : list.get(0);
    }

    public static Object scalar(String sql, Object... args) throws SQLException {
        Row r = one(sql, args);
        return r == null ? null : r.values().iterator().next();
    }

    /** 调用可能带结果集的存储过程。 */
    public static List<Row> queryCall(String proc, Object... in) throws SQLException {
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(callSql(proc, in.length, false))) {
            bind(ps, in);
            boolean hasResult = ps.execute();
            if (hasResult) {
                try (ResultSet rs = ps.getResultSet()) {
                    return rows(rs);
                }
            }
            return new ArrayList<>();
        }
    }

    public static int update(String sql, Object... args) throws SQLException {
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            return ps.executeUpdate();
        }
    }

    public static long insert(String sql, Object... args) throws SQLException {
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, args);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    /** 手工事务：调用方负责 commit / rollback / close。 */
    public static Connection tx() throws SQLException {
        Connection c = open();
        c.setAutoCommit(false);
        return c;
    }

    /** 调用"最后一个是 OUT 主键"的存储过程，返回该主键。 */
    public static Long callId(String proc, Object... in) throws SQLException {
        try (Connection c = open()) {
            try (PreparedStatement ps = c.prepareStatement(callSql(proc, in.length, true))) {
                bind(ps, in);
                ps.execute();
            }
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT @out_id")) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    /** 调用无返回值的存储过程。 */
    public static void call(String proc, Object... in) throws SQLException {
        try (Connection c = open(); PreparedStatement ps = c.prepareStatement(callSql(proc, in.length, false))) {
            bind(ps, in);
            ps.execute();
        }
    }

    private static String callSql(String proc, int n, boolean withOut) {
        StringBuilder sb = new StringBuilder("CALL ").append(proc).append('(');
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(',');
            sb.append('?');
        }
        if (withOut) {
            if (n > 0) sb.append(',');
            sb.append("@out_id");
        }
        return sb.append(')').toString();
    }

    private static List<Row> rows(ResultSet rs) throws SQLException {
        List<Row> list = new ArrayList<>();
        ResultSetMetaData md = rs.getMetaData();
        int n = md.getColumnCount();
        while (rs.next()) {
            Row row = new Row();
            for (int i = 1; i <= n; i++) {
                row.put(md.getColumnLabel(i).toLowerCase(), rs.getObject(i));
            }
            list.add(row);
        }
        return list;
    }

    private static void bind(PreparedStatement ps, Object... args) throws SQLException {
        for (int i = 0; i < args.length; i++) {
            Object v = args[i];
            if (v == null) {
                ps.setNull(i + 1, Types.NULL);
            } else if (v instanceof BigDecimal) {
                ps.setBigDecimal(i + 1, (BigDecimal) v);
            } else {
                ps.setObject(i + 1, v);
            }
        }
    }

    /** 结果行：列名（小写）→ 值，带常用类型读取方法。 */
    public static final class Row extends LinkedHashMap<String, Object> {

        private static final long serialVersionUID = 1L;

        public String str(String k) {
            Object v = get(k);
            return v == null ? null : String.valueOf(v);
        }

        public String str(String k, String dflt) {
            String v = str(k);
            return v == null ? dflt : v;
        }

        public long lng(String k) {
            Object v = get(k);
            return v instanceof Number ? ((Number) v).longValue() : 0L;
        }

        public int integer(String k) {
            Object v = get(k);
            return v instanceof Number ? ((Number) v).intValue() : 0;
        }

        public BigDecimal money(String k) {
            Object v = get(k);
            if (v == null) return BigDecimal.ZERO;
            if (v instanceof BigDecimal) return (BigDecimal) v;
            return new BigDecimal(String.valueOf(v));
        }

        public boolean bool(String k) {
            Object v = get(k);
            if (v == null) return false;
            if (v instanceof Boolean) return (Boolean) v;
            if (v instanceof Number) return ((Number) v).intValue() != 0;
            return "1".equals(String.valueOf(v));
        }
    }
}
