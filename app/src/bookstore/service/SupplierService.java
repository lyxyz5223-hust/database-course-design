package bookstore.service;

import bookstore.common.Db;
import bookstore.common.Db.Row;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

/** 供应商管理：供应商档案与供货报备。 */
public final class SupplierService {

    private SupplierService() {
    }

    public static List<Row> list() throws SQLException {
        return Db.query("SELECT s.*, (SELECT COUNT(*) FROM supplier_book sb WHERE sb.supplier_id = s.supplier_id)"
                + " AS book_count FROM supplier s ORDER BY s.supplier_id");
    }

    public static List<Row> offers(long supplierId) throws SQLException {
        return Db.query("SELECT * FROM v_supplier_catalog WHERE supplier_id = ? ORDER BY title", supplierId);
    }

    public static List<Row> books() throws SQLException {
        return Db.query("SELECT book_id, title, isbn FROM book ORDER BY title");
    }

    public static long createSupplier(String code, String name, String contact, String phone, String email,
                                      String address, String taxNo, BigDecimal rating) throws SQLException {
        return Db.insert("INSERT INTO supplier (supplier_code, name, contact_name, phone, email, address,"
                        + " tax_no, status, rating) VALUES (?,?,?,?,?,?,?,'ACTIVE',?)",
                code, name, contact, phone, email, address, taxNo, rating);
    }

    public static void updateSupplier(long id, String name, String contact, String phone, String email,
                                      String address, String status, BigDecimal rating) throws SQLException {
        Db.update("UPDATE supplier SET name=?, contact_name=?, phone=?, email=?, address=?, status=?, rating=?"
                + " WHERE supplier_id=?", name, contact, phone, email, address, status, rating, id);
    }

    public static void upsertOffer(long supplierId, long bookId, BigDecimal supplyPrice, Integer leadTime,
                                   int minOrderQty, boolean preferred) throws SQLException {
        Row exists = Db.one("SELECT supplier_book_id FROM supplier_book WHERE supplier_id=? AND book_id=?",
                supplierId, bookId);
        if (exists == null) {
            Db.update("INSERT INTO supplier_book (supplier_id, book_id, supply_price, lead_time_days,"
                            + " min_order_qty, is_preferred, status) VALUES (?,?,?,?,?,?,'ACTIVE')",
                    supplierId, bookId, supplyPrice, leadTime, minOrderQty, preferred ? 1 : 0);
        } else {
            Db.update("UPDATE supplier_book SET supply_price=?, lead_time_days=?, min_order_qty=?, is_preferred=?"
                            + " WHERE supplier_book_id=?",
                    supplyPrice, leadTime, minOrderQty, preferred ? 1 : 0, exists.lng("supplier_book_id"));
        }
    }
}
