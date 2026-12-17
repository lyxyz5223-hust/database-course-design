package bookstore.service;

import bookstore.common.Db;
import bookstore.common.Db.Row;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** 供书目录与图书档案。 */
public final class CatalogService {

    private CatalogService() {
    }

    public static List<Row> catalog(String keyword) throws SQLException {
        if (keyword == null || keyword.isBlank()) {
            return Db.query("SELECT * FROM v_book_catalog ORDER BY book_id");
        }
        String like = "%" + keyword.trim() + "%";
        return Db.query("SELECT * FROM v_book_catalog WHERE title LIKE ? OR isbn LIKE ?"
                + " OR authors LIKE ? OR keywords LIKE ? ORDER BY book_id", like, like, like, like);
    }

    public static List<Row> publishers() throws SQLException {
        return Db.query("SELECT publisher_id, name FROM publisher ORDER BY name");
    }

    public static Row book(long id) throws SQLException {
        return Db.one("SELECT * FROM v_book_catalog WHERE book_id = ?", id);
    }

    public static long createBook(String isbn, String title, String subtitle, long publisherId,
                                  BigDecimal listPrice, String edition, String language, Integer pageCount,
                                  String bookType, String saleStatus, int safetyStock) throws SQLException {
        try (Connection c = Db.tx()) {
            long id;
            String sql = "INSERT INTO book (isbn, title, subtitle, publisher_id, list_price, edition,"
                    + " language, page_count, book_type, sale_status) VALUES (?,?,?,?,?,?,?,?,?,?)";
            try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, isbn);
                ps.setString(2, title);
                ps.setString(3, subtitle);
                ps.setLong(4, publisherId);
                ps.setBigDecimal(5, listPrice);
                ps.setString(6, edition);
                ps.setString(7, language);
                if (pageCount == null) ps.setNull(8, java.sql.Types.INTEGER); else ps.setInt(8, pageCount);
                ps.setString(9, bookType);
                ps.setString(10, saleStatus);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    rs.next();
                    id = rs.getLong(1);
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO inventory (book_id, on_hand_qty, reserved_qty, safety_stock) VALUES (?,0,0,?)")) {
                ps.setLong(1, id);
                ps.setInt(2, safetyStock);
                ps.executeUpdate();
            }
            c.commit();
            return id;
        }
    }

    public static void updateBook(long id, String title, String subtitle, long publisherId,
                                  BigDecimal listPrice, String edition, String language, Integer pageCount,
                                  String bookType, String saleStatus) throws SQLException {
        Db.update("UPDATE book SET title=?, subtitle=?, publisher_id=?, list_price=?, edition=?,"
                + " language=?, page_count=?, book_type=?, sale_status=? WHERE book_id=?",
                title, subtitle, publisherId, listPrice, edition, language, pageCount, bookType, saleStatus, id);
    }

    public static List<Row> authorsOf(long bookId) throws SQLException {
        return Db.query("SELECT a.author_id, a.name, ba.author_order FROM book_author ba"
                + " JOIN author a ON a.author_id = ba.author_id WHERE ba.book_id = ? ORDER BY ba.author_order", bookId);
    }

    public static List<Row> keywordsOf(long bookId) throws SQLException {
        return Db.query("SELECT k.keyword_id, k.keyword, bk.keyword_order FROM book_keyword bk"
                + " JOIN keyword k ON k.keyword_id = bk.keyword_id WHERE bk.book_id = ? ORDER BY bk.keyword_order", bookId);
    }

    /** 覆盖式保存作者（最多 4 位，顺序即 author_order）。 */
    public static void setAuthors(long bookId, List<String> names) throws SQLException {
        List<String> clean = new ArrayList<>();
        for (String n : names) {
            if (n != null && !n.isBlank()) clean.add(n.trim());
        }
        if (clean.size() > 4) throw new SQLException("一本书最多登记 4 位作者（ck_book_author_order）");
        try (Connection c = Db.tx()) {
            exec(c, "DELETE FROM book_author WHERE book_id = ?", bookId);
            int order = 0;
            for (String name : clean) {
                long authorId = findOrCreate(c, "author", "author_id", "name", name);
                exec(c, "INSERT INTO book_author (book_id, author_id, author_order) VALUES (?,?,?)",
                        bookId, authorId, ++order);
            }
            c.commit();
        }
    }

    /** 覆盖式保存关键字（最多 10 个）。 */
    public static void setKeywords(long bookId, List<String> words) throws SQLException {
        List<String> clean = new ArrayList<>();
        for (String w : words) {
            if (w != null && !w.isBlank()) clean.add(w.trim());
        }
        if (clean.size() > 10) throw new SQLException("一本书最多登记 10 个关键字（ck_book_keyword_order）");
        try (Connection c = Db.tx()) {
            exec(c, "DELETE FROM book_keyword WHERE book_id = ?", bookId);
            int order = 0;
            for (String w : clean) {
                long kid = findOrCreate(c, "keyword", "keyword_id", "keyword", w);
                exec(c, "INSERT INTO book_keyword (book_id, keyword_id, keyword_order) VALUES (?,?,?)",
                        bookId, kid, ++order);
            }
            c.commit();
        }
    }

    public static List<Row> components(long setId) throws SQLException {
        return Db.query("SELECT * FROM book_component WHERE set_book_id = ? ORDER BY component_no", setId);
    }

    public static void addComponent(long setId, String title, String isbn, String note) throws SQLException {
        Integer no = (Integer) Db.scalar(
                "SELECT COALESCE(MAX(component_no),0)+1 FROM book_component WHERE set_book_id = ?", setId);
        Db.update("INSERT INTO book_component (set_book_id, component_no, component_title, component_isbn, note)"
                + " VALUES (?,?,?,?,?)", setId, no, title, isbn, note);
    }

    // ------------------------------------------------------------------
    private static long findOrCreate(Connection c, String table, String idCol, String nameCol, String value)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT " + idCol + " FROM " + table + " WHERE " + nameCol + " = ? LIMIT 1")) {
            ps.setString(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong(1);
            }
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO " + table + " (" + nameCol + ") VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, value);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static void exec(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            ps.executeUpdate();
        }
    }
}
