package bookstore.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/** 展示格式化与状态中文名。 */
public final class Fmt {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private Fmt() {
    }

    public static String money(Object v) {
        if (v == null) return "0.00";
        BigDecimal d = v instanceof BigDecimal ? (BigDecimal) v : new BigDecimal(String.valueOf(v));
        return String.format("%,.2f", d.setScale(2, RoundingMode.HALF_UP));
    }

    /** 兼容 java.sql.Timestamp、java.util.Date 与 Connector/J 8 返回的 java.time.*。 */
    public static String date(Object v) {
        if (v == null) return "";
        if (v instanceof Timestamp) return new SimpleDateFormat("yyyy-MM-dd HH:mm").format((Timestamp) v);
        if (v instanceof Date) return new SimpleDateFormat("yyyy-MM-dd").format((Date) v);
        if (v instanceof LocalDateTime) return ((LocalDateTime) v).format(DT);
        if (v instanceof LocalDate) return v.toString();
        if (v instanceof LocalTime) return ((LocalTime) v).format(HM);
        return String.valueOf(v);
    }

    public static String page(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

    /** HTML 转义，顾客端页面使用。 */
    public static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '&': sb.append("&amp;"); break;
                case '"': sb.append("&quot;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put("ON_SALE", "在售");
        LABELS.put("OFF_SALE", "停售");
        LABELS.put("PREORDER", "预售");
        LABELS.put("SINGLE", "单册");
        LABELS.put("SET", "套装");
        LABELS.put("ACTIVE", "正常");
        LABELS.put("DISABLED", "停用");
        LABELS.put("INACTIVE", "停用");
        LABELS.put("LOCKED", "锁定");
        LABELS.put("CLOSED", "注销");
        LABELS.put("ADMIN", "管理员");
        LABELS.put("SALES", "销售");
        LABELS.put("PURCHASER", "采购");
        LABELS.put("WAREHOUSE", "库管");
        LABELS.put("SHIPPER", "发货");
        LABELS.put("PENDING", "待处理");
        LABELS.put("PROCESSING", "处理中");
        LABELS.put("PARTIALLY_SHIPPED", "部分发货");
        LABELS.put("SHIPPED", "已发货");
        LABELS.put("COMPLETED", "已完成");
        LABELS.put("CANCELLED", "已取消");
        LABELS.put("UNSETTLED", "未结清");
        LABELS.put("PARTIAL", "部分结清");
        LABELS.put("SETTLED", "已结清");
        LABELS.put("BACKORDER", "缺货待补");
        LABELS.put("PARTIALLY_RESERVED", "部分预留");
        LABELS.put("RESERVED", "已预留");
        LABELS.put("PARTIAL_SHIPPED", "部分发货");
        LABELS.put("OPEN", "待处理");
        LABELS.put("ORDERED", "已下单");
        LABELS.put("RECEIVED", "已到货");
        LABELS.put("NOT_RECEIVED", "未到货");
        LABELS.put("PARTIALLY_RECEIVED", "部分到货");
        LABELS.put("SUBMITTED", "已提交");
        LABELS.put("DRAFT", "草稿");
        LABELS.put("WAITING", "等待到货");
        LABELS.put("NOTIFIED", "已通知");
        LABELS.put("PREPARED", "已备货");
        LABELS.put("DELIVERED", "已送达");
        LABELS.put("POSTED", "已入库");
        LABELS.put("FAILED", "失败");
        LABELS.put("REFUNDED", "已退款");
        LABELS.put("SUCCESS", "成功");
        LABELS.put("LOW_STOCK", "低库存");
        LABELS.put("RECEIPT", "采购入库");
        LABELS.put("RESERVE", "下单预留");
        LABELS.put("RELEASE", "取消释放");
        LABELS.put("SHIP", "发货出库");
        LABELS.put("RETURN", "退货入库");
        LABELS.put("MANUAL", "人工调整");
        LABELS.put("AUTO", "自动评级");
        LABELS.put("1", "是");
        LABELS.put("0", "否");
        LABELS.put("DIRECT", "手工登记");
        LABELS.put("AUTO_LOW_STOCK", "低库存自动");
        LABELS.put("CUSTOMER_ORDER", "客户订单");
        LABELS.put("HIGH", "高");
        LABELS.put("MEDIUM", "中");
        LABELS.put("LOW", "低");
        LABELS.put("OUT_OF_STOCK", "缺货");
        LABELS.put("LOW_STOCK", "低库存");
        LABELS.put("ALIPAY", "支付宝");
        LABELS.put("WECHAT", "微信");
        LABELS.put("BANK", "银行转账");
        LABELS.put("CASH", "现金");
        LABELS.put("DEPOSIT", "充值");
        LABELS.put("ORDER_SETTLE", "订单结算");
        LABELS.put("REFUND", "退款");
        LABELS.put("ADJUST", "调整");
    }

    public static String label(Object code) {
        if (code == null) return "";
        String key = String.valueOf(code);
        return LABELS.getOrDefault(key, key);
    }

    public static String label(String key) {
        return key == null ? "" : LABELS.getOrDefault(key, key);
    }
}
