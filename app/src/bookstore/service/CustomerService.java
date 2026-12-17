package bookstore.service;

import bookstore.common.Auth;
import bookstore.common.Db;
import bookstore.common.Db.Row;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

/** 客户管理：注册、信用等级、充值/收款、地址。 */
public final class CustomerService {

    private CustomerService() {
    }

    public static List<Row> list(String keyword) throws SQLException {
        if (keyword == null || keyword.isBlank()) {
            return Db.query("SELECT * FROM v_customer_account ORDER BY customer_id");
        }
        String like = "%" + keyword.trim() + "%";
        return Db.query("SELECT * FROM v_customer_account WHERE login_id LIKE ? OR name LIKE ?"
                + " OR phone LIKE ? ORDER BY customer_id", like, like, like);
    }

    public static Row customer(long id) throws SQLException {
        return Db.one("SELECT * FROM v_customer_account WHERE customer_id = ?", id);
    }

    public static List<Row> creditLevels() throws SQLException {
        return Db.query("SELECT credit_level_id, level_name, discount_rate, allow_deferred, overdraft_limit"
                + " FROM credit_level ORDER BY credit_level_id");
    }

    public static List<Row> addresses(long customerId) throws SQLException {
        return Db.query("SELECT * FROM customer_address WHERE customer_id = ? ORDER BY is_default DESC, address_id",
                customerId);
    }

    /** 注册客户（默认演示口令 demo123），返回客户 id。 */
    public static long register(String loginId, String name, String email, String phone,
                                String recipient, String addrPhone, String province, String city,
                                String district, String detail, String postalCode) throws SQLException {
        String addressJson = null;
        if (detail != null && !detail.isBlank()) {
            addressJson = bookstore.common.Json.obj("recipient", recipient, "phone", addrPhone,
                    "province", province, "city", city, "district", district,
                    "detail", detail, "postal_code", postalCode == null ? "" : postalCode);
        }
        Long id = Db.callId("sp_register_customer", loginId, Auth.sha256(Auth.DEMO_PASSWORD),
                name, email, phone, addressJson);
        if (id == null) throw new SQLException("客户注册失败");
        return id;
    }

    public static void changeCreditLevel(long customerId, int level, String reason, long operatorId) throws SQLException {
        Db.call("sp_change_credit_level", customerId, level, reason, operatorId);
    }

    /** 客户支付（写 payment 与账户流水，返回 payment_id）。 */
    public static long pay(long customerId, long orderId, BigDecimal amount, String method,
                           String externalTxnNo, long operatorId) throws SQLException {
        Long pid = Db.callId("sp_record_payment", customerId, orderId, amount, method,
                externalTxnNo, operatorId);
        return pid == null ? 0L : pid;
    }

    /** 顾客新增收货地址（无默认地址时自动设为默认）。 */
    public static long createAddress(long customerId, String recipient, String phone, String province,
                                     String city, String district, String detail, String postalCode,
                                     boolean markDefault) throws SQLException {
        Object probe = Db.scalar("SELECT COUNT(*) FROM customer_address WHERE customer_id=? AND is_default=1", customerId);
        boolean hasDefault = probe != null && ((Number) probe).intValue() > 0;
        return Db.insert("INSERT INTO customer_address (customer_id, recipient, phone, province, city,"
                        + " district, detail, postal_code, is_default) VALUES (?,?,?,?,?,?,?,?,?)",
                customerId, recipient, phone, province, city, district, detail, postalCode,
                markDefault && !hasDefault ? 1 : 0);
    }

    public static List<Row> transactions(long customerId) throws SQLException {
        return Db.query("SELECT created_at, txn_type, amount, balance_after, memo AS note, order_id, shipment_id"
                + " FROM account_transaction WHERE customer_id = ? ORDER BY created_at DESC LIMIT 200", customerId);
    }

    public static List<Row> receivableRisk() throws SQLException {
        return Db.query("SELECT * FROM v_receivable_risk ORDER BY overdue_days DESC, utilization DESC");
    }
}
