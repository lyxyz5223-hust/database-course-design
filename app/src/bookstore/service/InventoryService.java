package bookstore.service;

import bookstore.common.Db;
import bookstore.common.Db.Row;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** 库存管理：低库存预警与盘点调整。 */
public final class InventoryService {

    private InventoryService() {
    }

    public static List<Row> alerts() throws SQLException {
        return Db.query("SELECT * FROM v_book_stock_alert ORDER BY (safety_stock - (on_hand_qty - reserved_qty)) DESC, book_id");
    }

    public static Row inventory(long bookId) throws SQLException {
        return Db.one("SELECT * FROM inventory WHERE book_id = ?", bookId);
    }

    /**
     * 盘点调整：直接修改现存数量并写手工流水（ADJUST/MANUAL），
     * 触发器会据此维护低库存缺书登记。
     */
    public static void adjust(long bookId, int newOnHand, String note, long operatorId) throws SQLException {
        if (newOnHand < 0) throw new SQLException("现存数量不能为负");
        try (Connection c = Db.tx()) {
            int oldOnHand;
            int reserved;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT on_hand_qty, reserved_qty FROM inventory WHERE book_id = ? FOR UPDATE")) {
                ps.setLong(1, bookId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new SQLException("库存记录不存在：book_id=" + bookId);
                    oldOnHand = rs.getInt(1);
                    reserved = rs.getInt(2);
                }
            }
            if (newOnHand < reserved) {
                throw new SQLException("现存数量不能小于已预留数量 " + reserved);
            }
            int delta = newOnHand - oldOnHand;
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE inventory SET on_hand_qty = ? WHERE book_id = ?")) {
                ps.setInt(1, newOnHand);
                ps.setLong(2, bookId);
                ps.executeUpdate();
            }
            if (delta != 0) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO stock_movement (book_id, movement_type, on_hand_delta, reserved_delta,"
                                + " on_hand_after, reserved_after, reference_type, operator_id, note)"
                                + " VALUES (?, 'ADJUST', ?, 0, ?, ?, 'MANUAL', ?, ?)")) {
                    ps.setLong(1, bookId);
                    ps.setInt(2, delta);
                    ps.setInt(3, newOnHand);
                    ps.setInt(4, reserved);
                    ps.setLong(5, operatorId);
                    ps.setString(6, note);
                    ps.executeUpdate();
                }
            }
            c.commit();
        }
    }
}
