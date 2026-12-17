-- =====================================================================
-- 网上书店管理系统  视图脚本 (views.sql)
-- 说明：视图只读、不含聚合副作用；授权给应用角色时按视图而非基表授权。
-- 前置：schema.sql、triggers.sql
-- =====================================================================

USE bookstore;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- V01 书目总览：图书 + 出版社 + 作者/关键字 + 实时库存
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_book_catalog AS
SELECT b.book_id,
       b.isbn,
       b.title,
       b.subtitle,
       b.publisher_id,
       p.name AS publisher_name,
       b.list_price,
       b.publication_date,
       b.edition,
       b.language,
       b.page_count,
       b.book_type,
       b.sale_status,
       (SELECT GROUP_CONCAT(a.name ORDER BY ba.author_order SEPARATOR ' / ')
          FROM book_author ba JOIN author a ON a.author_id = ba.author_id
         WHERE ba.book_id = b.book_id)                              AS authors,
       (SELECT GROUP_CONCAT(k.keyword ORDER BY bk.keyword_order SEPARATOR ',')
          FROM book_keyword bk JOIN keyword k ON k.keyword_id = bk.keyword_id
         WHERE bk.book_id = b.book_id)                              AS keywords,
       COALESCE(i.on_hand_qty, 0)                                   AS on_hand_qty,
       COALESCE(i.reserved_qty, 0)                                  AS reserved_qty,
       COALESCE(i.available_qty, 0)                                 AS available_qty,
       COALESCE(i.safety_stock, 0)                                  AS safety_stock,
       COALESCE(s.rating, 0)                                        AS supplier_rating
  FROM book b
  JOIN publisher p        ON p.publisher_id = b.publisher_id
  LEFT JOIN inventory i   ON i.book_id = b.book_id
  LEFT JOIN supplier_book sb ON sb.book_id = b.book_id AND sb.status = 'ACTIVE'
  LEFT JOIN supplier s       ON s.supplier_id = sb.supplier_id;

-- ---------------------------------------------------------------------
-- V02 库存预警：低于安全库存或已无可用库存的图书
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_book_stock_alert AS
SELECT i.book_id,
       b.title,
       b.isbn,
       i.on_hand_qty,
       i.reserved_qty,
       i.available_qty,
       i.safety_stock,
       (i.safety_stock - i.available_qty)                            AS shortage_gap,
       CASE WHEN i.available_qty <= 0 THEN 'OUT_OF_STOCK' ELSE 'LOW_STOCK' END AS alert_level,
       (SELECT sr.status FROM shortage_request sr
         WHERE sr.book_id = i.book_id AND sr.status IN ('OPEN','ORDERED') LIMIT 1) AS shortage_status,
       i.updated_at
  FROM inventory i
  JOIN book b ON b.book_id = i.book_id
 WHERE i.available_qty < i.safety_stock;

-- ---------------------------------------------------------------------
-- V03 客户账户：余额、应收、可用信用
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_customer_account AS
SELECT c.customer_id,
       c.login_id,
       c.name,
       c.email,
       c.phone,
       c.status,
       c.credit_level_id,
       cl.level_name,
       cl.discount_rate,
       cl.allow_deferred,
       cl.overdraft_limit,
       c.balance,
       c.total_spent,
       GREATEST(0.00, -c.balance)                                    AS receivable_amount,
       CASE WHEN cl.overdraft_limit IS NULL THEN NULL
            ELSE ROUND(cl.overdraft_limit + c.balance, 2) END        AS credit_available,
       c.registered_at,
       c.updated_at
  FROM customer c
  JOIN credit_level cl ON cl.credit_level_id = c.credit_level_id;

-- ---------------------------------------------------------------------
-- V04 订单摘要
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_order_summary AS
SELECT o.order_id,
       o.order_no,
       o.customer_id,
       c.name                                                          AS customer_name,
       o.order_date,
       o.status,
       o.payment_status,
       o.subtotal,
       o.discount_amount,
       o.shipping_fee,
       o.total_amount,
       o.settled_amount,
       (o.total_amount - o.settled_amount)                            AS unsettled_amount,
       (SELECT COUNT(*) FROM order_line ol WHERE ol.order_id = o.order_id) AS line_count,
       (SELECT COALESCE(SUM(ol.quantity),0) FROM order_line ol WHERE ol.order_id = o.order_id) AS total_qty,
       (SELECT COALESCE(SUM(ol.shipped_qty),0) FROM order_line ol WHERE ol.order_id = o.order_id) AS shipped_qty,
       o.shipping_recipient,
       o.shipping_phone,
       o.created_at
  FROM sales_order o
  JOIN customer c ON c.customer_id = o.customer_id;

-- ---------------------------------------------------------------------
-- V05 订单明细（行级）
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_order_detail AS
SELECT o.order_id,
       o.order_no,
       o.status          AS order_status,
       o.order_date,
       o.customer_id,
       c.name            AS customer_name,
       ol.order_line_id,
       ol.line_no,
       ol.book_id,
       b.title           AS book_title,
       b.isbn,
       ol.quantity,
       ol.unit_price,
       ol.discount_rate,
       ol.line_amount,
       ol.reserved_qty,
       ol.shipped_qty,
       ol.line_status
  FROM sales_order o
  JOIN order_line ol ON ol.order_id = o.order_id
  JOIN book b        ON b.book_id = ol.book_id
  JOIN customer c    ON c.customer_id = o.customer_id;

-- ---------------------------------------------------------------------
-- V06 发货单明细
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_shipment_detail AS
SELECT s.shipment_id,
       s.shipment_no,
       s.order_id,
       o.order_no,
       s.shipment_date,
       s.carrier,
       s.tracking_no,
       s.status,
       s.amount_charged,
       s.shipping_fee_charged,
       sl.shipment_line_id,
       sl.order_line_id,
       ol.book_id,
       b.title           AS book_title,
       sl.quantity,
       sl.unit_price,
       sl.discount_rate,
       sl.amount
  FROM shipment s
  JOIN shipment_line sl ON sl.shipment_id = s.shipment_id
  JOIN order_line ol    ON ol.order_line_id = sl.order_line_id
  JOIN book b           ON b.book_id = ol.book_id
  JOIN sales_order o    ON o.order_id = s.order_id;

-- ---------------------------------------------------------------------
-- V07 活动缺书
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_open_shortage AS
SELECT sr.shortage_id,
       sr.book_id,
       b.title,
       b.isbn,
       sr.quantity,
       sr.source,
       sr.status,
       sr.registered_at,
       sr.resolved_at,
       (SELECT COUNT(*) FROM shortage_subscription ss
         WHERE ss.shortage_id = sr.shortage_id AND ss.status = 'PENDING') AS pending_subscriptions,
       (SELECT COALESCE(SUM(ss.quantity),0) FROM shortage_subscription ss
         WHERE ss.shortage_id = sr.shortage_id AND ss.status = 'PENDING') AS subscribed_qty
  FROM shortage_request sr
  JOIN book b ON b.book_id = sr.book_id
 WHERE sr.status IN ('OPEN','ORDERED');

-- ---------------------------------------------------------------------
-- V08 采购进度
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_purchase_progress AS
SELECT po.po_id,
       po.po_no,
       po.supplier_id,
       s.name                                                          AS supplier_name,
       po.status,
       po.order_date,
       po.expected_date,
       po.total_amount,
       (SELECT COUNT(*) FROM purchase_order_line pol WHERE pol.po_id = po.po_id) AS line_count,
       (SELECT COALESCE(SUM(pol.quantity),0) FROM purchase_order_line pol WHERE pol.po_id = po.po_id) AS ordered_qty,
       (SELECT COALESCE(SUM(pol.received_qty),0) FROM purchase_order_line pol WHERE pol.po_id = po.po_id) AS received_qty,
       CASE WHEN (SELECT COALESCE(SUM(pol.received_qty),0) FROM purchase_order_line pol WHERE pol.po_id = po.po_id) = 0
                 THEN 'NOT_RECEIVED'
            WHEN (SELECT COALESCE(SUM(pol.received_qty),0) FROM purchase_order_line pol WHERE pol.po_id = po.po_id)
                   < (SELECT COALESCE(SUM(pol.quantity),0)   FROM purchase_order_line pol WHERE pol.po_id = po.po_id)
                 THEN 'PARTIALLY_RECEIVED'
            ELSE 'RECEIVED' END                                       AS receive_state
  FROM purchase_order po
  JOIN supplier s ON s.supplier_id = po.supplier_id;

-- ---------------------------------------------------------------------
-- V09 供应商供货目录（含库存）
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_supplier_catalog AS
SELECT sb.supplier_book_id,
       sb.supplier_id,
       s.name            AS supplier_name,
       sb.book_id,
       b.title,
       b.isbn,
       sb.supply_price,
       sb.lead_time_days,
       sb.min_order_qty,
       sb.is_preferred,
       sb.status,
       COALESCE(i.on_hand_qty, 0)  AS on_hand_qty,
       COALESCE(i.available_qty, 0) AS available_qty,
       COALESCE(i.safety_stock, 0)  AS safety_stock
  FROM supplier_book sb
  JOIN supplier s      ON s.supplier_id = sb.supplier_id
  JOIN book b          ON b.book_id = sb.book_id
  LEFT JOIN inventory i ON i.book_id = sb.book_id;

-- ---------------------------------------------------------------------
-- V10 应收账款风险
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_receivable_risk AS
SELECT c.customer_id,
       c.login_id,
       c.name,
       cl.level_name,
       cl.overdraft_limit,
       c.balance,
       GREATEST(0.00, -c.balance)                                    AS receivable_amount,
       CASE WHEN cl.overdraft_limit IS NULL OR cl.overdraft_limit = 0 THEN 0.00
            ELSE GREATEST(0.00, -c.balance) / cl.overdraft_limit END AS utilization,
       (SELECT MIN(o.order_date) FROM sales_order o
         WHERE o.customer_id = c.customer_id
           AND o.payment_status <> 'PAID'
           AND o.status <> 'CANCELLED')                              AS oldest_unpaid_order_at,
       DATEDIFF(CURDATE(), (SELECT MIN(o.order_date) FROM sales_order o
                             WHERE o.customer_id = c.customer_id
                               AND o.payment_status <> 'PAID'
                               AND o.status <> 'CANCELLED'))         AS overdue_days
  FROM customer c
  JOIN credit_level cl ON cl.credit_level_id = c.credit_level_id
 WHERE c.status = 'ACTIVE'
   AND (c.balance < 0
        OR (cl.overdraft_limit IS NOT NULL AND cl.overdraft_limit > 0
            AND -c.balance >= 0.8 * cl.overdraft_limit));

-- ---------------------------------------------------------------------
-- V11 待发送通知
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_pending_notification AS
SELECT n.notification_id,
       n.customer_id,
       c.name AS customer_name,
       n.type,
       n.channel,
       n.recipient,
       n.subject,
       n.content,
       n.related_type,
       n.related_id,
       n.retry_count,
       n.created_at
  FROM notification n
  JOIN customer c ON c.customer_id = n.customer_id
 WHERE n.status = 'PENDING';

-- ---------------------------------------------------------------------
-- V12 图书销量排行（按发货金额与数量，含缺货未能满足的需求兜底）
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_sales_by_book AS
SELECT b.book_id,
       b.title,
       (SELECT COALESCE(SUM(sl.quantity),0)
          FROM shipment_line sl
          JOIN shipment s   ON s.shipment_id = sl.shipment_id
          JOIN order_line ol ON ol.order_line_id = sl.order_line_id
         WHERE s.status <> 'CANCELLED'
           AND ol.book_id = b.book_id)                                 AS units_shipped,
       (SELECT COALESCE(SUM(sl.amount),0)
          FROM shipment_line sl
          JOIN shipment s   ON s.shipment_id = sl.shipment_id
          JOIN order_line ol ON ol.order_line_id = sl.order_line_id
         WHERE s.status <> 'CANCELLED'
           AND ol.book_id = b.book_id)                                 AS revenue,
       (SELECT COALESCE(SUM(sr.quantity),0)
          FROM shortage_request sr
         WHERE sr.book_id = b.book_id AND sr.quantity > 0
           AND sr.registered_at >= DATE_SUB(NOW(), INTERVAL 180 DAY))  AS shortage_qty_180d
  FROM book b;

-- ---------------------------------------------------------------------
-- V13 客户自助订单（按会话变量 @current_customer_id 过滤）
-- MySQL 视图不允许直接引用用户变量，故用只读函数间接读取会话变量。
-- ---------------------------------------------------------------------
DELIMITER $$

DROP FUNCTION IF EXISTS fn_current_customer$$
CREATE FUNCTION fn_current_customer()
RETURNS BIGINT UNSIGNED
READS SQL DATA
BEGIN
  RETURN @current_customer_id;
END$$

DELIMITER ;

CREATE OR REPLACE VIEW v_customer_self_order AS
SELECT o.order_id,
       o.order_no,
       o.order_date,
       o.status,
       o.payment_status,
       o.total_amount,
       o.settled_amount,
       (o.total_amount - o.settled_amount)                          AS unsettled_amount,
       (SELECT COUNT(*) FROM shipment s WHERE s.order_id = o.order_id) AS shipment_count
  FROM sales_order o
 WHERE o.customer_id = fn_current_customer();

-- ---------------------------------------------------------------------
-- V14 公开书目（面向网站前台：不暴露进货成本与精确库存）
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_public_book AS
SELECT b.book_id,
       b.isbn,
       b.title,
       b.subtitle,
       p.name AS publisher_name,
       b.list_price,
       b.publication_date,
       b.book_type,
       (SELECT GROUP_CONCAT(a.name ORDER BY ba.author_order SEPARATOR ' / ')
          FROM book_author ba JOIN author a ON a.author_id = ba.author_id
         WHERE ba.book_id = b.book_id)                                AS authors,
       (SELECT GROUP_CONCAT(k.keyword ORDER BY bk.keyword_order SEPARATOR ',')
          FROM book_keyword bk JOIN keyword k ON k.keyword_id = bk.keyword_id
         WHERE bk.book_id = b.book_id)                                AS keywords,
       CASE WHEN COALESCE(i.available_qty,0) > 0 THEN '有货'
            WHEN (SELECT 1 FROM shortage_request sr
                   WHERE sr.book_id = b.book_id AND sr.status = 'OPEN' LIMIT 1) IS NOT NULL
                 THEN '缺货（可预订）'
            ELSE '缺货' END                                           AS stock_label
  FROM book b
  JOIN publisher p      ON p.publisher_id = b.publisher_id
  LEFT JOIN inventory i ON i.book_id = b.book_id
 WHERE b.sale_status = 'ON_SALE';

SELECT table_name AS view_name
FROM information_schema.views
WHERE table_schema = 'bookstore'
ORDER BY table_name;
