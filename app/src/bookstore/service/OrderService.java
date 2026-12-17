package bookstore.service;

import bookstore.common.Db;
import bookstore.common.Db.Row;
import bookstore.common.Json;

import java.sql.SQLException;
import java.util.List;

/** 顾客订单与发货管理。 */
public final class OrderService {

    private OrderService() {
    }

    public static List<Row> list(String status) throws SQLException {
        if (status == null || status.isBlank()) {
            return Db.query("SELECT * FROM v_order_summary ORDER BY order_id DESC");
        }
        return Db.query("SELECT * FROM v_order_summary WHERE status = ? ORDER BY order_id DESC", status);
    }

    public static List<Row> detail(long orderId) throws SQLException {
        return Db.query("SELECT * FROM v_order_detail WHERE order_id = ? ORDER BY line_no", orderId);
    }

    public static Row summary(long orderId) throws SQLException {
        return Db.one("SELECT * FROM v_order_summary WHERE order_id = ?", orderId);
    }

    public static List<Row> shipments(long orderId) throws SQLException {
        return Db.query("SELECT * FROM v_shipment_detail WHERE order_id = ? ORDER BY shipment_line_id", orderId);
    }

    /** 顾客下单（可缺书），返回订单 id。 */
    public static long place(long customerId, long addressId, List<long[]> items, String remark)
            throws SQLException {
        if (items.isEmpty()) throw new SQLException("请选择至少一本书");
        Long orderId = Db.callId("sp_place_order", customerId, Json.pairs(items, "book_id", "quantity"),
                addressId, remark == null ? "" : remark);
        if (orderId == null) throw new SQLException("订单创建失败");
        return orderId;
    }

    public static void cancel(long orderId, long operatorId, String reason) throws SQLException {
        Db.call("sp_cancel_order", orderId, operatorId, reason);
    }

    /** 按订单行发货（可多次发货），返回发货单 id。 */
    public static long ship(long orderId, List<long[]> lines, String carrier, String trackingNo, long operatorId)
            throws SQLException {
        if (lines.isEmpty()) throw new SQLException("请填写本次发货数量");
        Long sid = Db.callId("sp_ship_order", orderId, Json.pairs(lines, "order_line_id", "quantity"),
                carrier, trackingNo, operatorId);
        return sid == null ? 0L : sid;
    }

    public static void confirmDelivery(long shipmentId, long operatorId) throws SQLException {
        Db.call("sp_confirm_delivery", shipmentId, operatorId);
    }
}
