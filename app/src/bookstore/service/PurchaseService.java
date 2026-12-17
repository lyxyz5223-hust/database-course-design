package bookstore.service;

import bookstore.common.Db;
import bookstore.common.Db.Row;
import bookstore.common.Json;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

/** 采购管理：采购单建立、到货验收、缺书登记与自动补货。 */
public final class PurchaseService {

    private PurchaseService() {
    }

    public static List<Row> list() throws SQLException {
        return Db.query("SELECT * FROM v_purchase_progress ORDER BY po_id DESC");
    }

    public static List<Row> lines(long poId) throws SQLException {
        return Db.query("SELECT pl.po_line_id, pl.line_no, pl.book_id, b.title, b.isbn, pl.quantity,"
                + " pl.received_qty, pl.unit_cost, pl.status FROM purchase_order_line pl"
                + " JOIN book b ON b.book_id = pl.book_id WHERE pl.po_id = ? ORDER BY pl.line_no", poId);
    }

    public static Row po(long poId) throws SQLException {
        return Db.one("SELECT * FROM v_purchase_progress WHERE po_id = ?", poId);
    }

    public static List<Row> suppliers() throws SQLException {
        return Db.query("SELECT supplier_id, supplier_code, name, rating FROM supplier WHERE status='ACTIVE' ORDER BY name");
    }

    public static List<Row> openShortages() throws SQLException {
        return Db.query("SELECT * FROM v_open_shortage ORDER BY book_id");
    }

    /** 新建采购单，返回采购单号。 */
    public static long create(long supplierId, List<String[]> items, long operatorId) throws SQLException {
        if (items.isEmpty()) throw new SQLException("请至少添加一行采购明细");
        Long poId = Db.callId("sp_create_purchase_order", supplierId, Json.poItems(items), operatorId);
        if (poId == null) throw new SQLException("采购单创建失败");
        return poId;
    }

    /** 到货验收（会自动触发缺书 FIFO 分配），返回验收单 id。 */
    public static long receive(long poId, List<long[]> lines, String invoiceNo, long operatorId) throws SQLException {
        if (lines.isEmpty()) throw new SQLException("请填写到货数量");
        Long receiptId = Db.callId("sp_receive_purchase_order", poId,
                Json.pairs(lines, "po_line_id", "quantity"), invoiceNo, operatorId);
        return receiptId == null ? 0L : receiptId;
    }

    /** 扫描低库存并生成缺书登记，返回扫描册数。 */
    public static int generateLowStockShortages() throws SQLException {
        List<Row> rows = Db.queryCall("sp_generate_low_stock_shortages", 100);
        return rows.isEmpty() ? 0 : rows.get(0).integer("scanned_books");
    }

    /** 供应商推荐的进价（供应商-图书报备表）。 */
    public static BigDecimal preferredCost(long supplierId, long bookId) throws SQLException {
        Object v = Db.scalar("SELECT supply_price FROM supplier_book WHERE supplier_id = ? AND book_id = ?"
                + " AND status = 'ACTIVE' LIMIT 1", supplierId, bookId);
        return v == null ? null : new BigDecimal(String.valueOf(v));
    }

    /** 可直接采购的图书（在售且有供应商报备）。 */
    public static List<Row> purchasableBooks(long supplierId) throws SQLException {
        return Db.query("SELECT b.book_id, b.title, b.isbn, sb.supply_price, sb.min_order_qty"
                + " FROM supplier_book sb JOIN book b ON b.book_id = sb.book_id"
                + " WHERE sb.supplier_id = ? AND sb.status = 'ACTIVE' ORDER BY b.title", supplierId);
    }
}
