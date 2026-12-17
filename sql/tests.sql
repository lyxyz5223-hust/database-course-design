-- =====================================================================
-- 网上书店管理系统  验收测试脚本 (tests.sql)   T01 ~ T14
-- =====================================================================
-- 运行前提：数据库处于“全新初始化”状态：
--   schema.sql → views.sql → triggers.sql → procedures.sql → seed.sql
-- 运行方式（必须带 --force，故意触发的错误才会被记录后继续执行）：
--   mysql -u experiment -p --force --default-character-set=utf8mb4 < tests.sql
-- 说明：
--   * 每条测试先打印期望结果，再执行；带“观测”字样的 SELECT 为实际结果；
--   * 标号与设计报告 §9 测试清单一致；T03（并发）需双会话，见 tests_t03.ps1；
--   * 本脚本会改变数据，重跑前必须重新初始化。
-- =====================================================================

USE bookstore;
SET NAMES utf8mb4;

-- 操作员：2 销售、3 采购、4 库管、5 发货
SET @op_sales := 2;
SET @op_buyer := 3;
SET @op_wh    := 4;
SET @op_ship  := 5;

-- =====================================================================
-- T01 一本图书最多 4 位作者：第 5 位作者被 CHECK 拒绝
-- =====================================================================
SELECT 'T01' AS test, '期望: ERROR 3819（作者序号超限），book_author 仍为 4 行' AS expectation;
INSERT INTO book_author (book_id, author_id, author_order) VALUES (2, 10, 5);
SELECT COUNT(*) AS book2_authors_observed FROM book_author WHERE book_id = 2;

-- =====================================================================
-- T02 一本图书最多 10 个关键字：第 11 个关键字被 CHECK 拒绝
-- =====================================================================
SELECT 'T02' AS test, '期望: ERROR 3819（关键字序号超限），book_keyword 仍为 10 行' AS expectation;
INSERT INTO book_keyword (book_id, keyword_id, keyword_order) VALUES (1, 4, 11);
SELECT COUNT(*) AS book1_keywords_observed FROM book_keyword WHERE book_id = 1;

-- =====================================================================
-- T03 并发下单同一本仅剩 1 册的图书：只有一单预留成功（见 tests_t03.ps1）
-- =====================================================================
SELECT 'T03' AS test, '并发测试需双会话，由 sql/tests_t03.ps1 单独执行' AS expectation;

-- =====================================================================
-- T04 一级客户余额 100，订单应付 180：发货被信用校验拒绝
-- =====================================================================
SELECT 'T04' AS test, '期望: 下单成功；sp_ship_order 报 余额不足；余额仍 100，预留仍 1' AS expectation;
CALL sp_place_order(2, '[{"book_id":21,"quantity":1}]', NULL, 'T04 信用不足', @o4);
SELECT @o4 AS order_id, total_amount, status, payment_status FROM sales_order WHERE order_id = @o4;
CALL sp_ship_order(@o4, NULL, 'SF', 'T04-TRK', @op_ship, @s4);
SELECT status, settled_amount, payment_status FROM sales_order WHERE order_id = @o4;
SELECT balance FROM customer WHERE customer_id = 2;
SELECT status, payment_status FROM sales_order WHERE order_id = @o4;
SELECT book_id, reserved_qty FROM inventory WHERE book_id = 21;

-- =====================================================================
-- T05 三级客户余额 0、透支上限 500：先发 500 允许；再发即超限被拒
-- =====================================================================
SELECT 'T05' AS test, '期望: 首单发货成功（余额 -500）；二次发货报 余额不足' AS expectation;
CALL sp_place_order(3, '[{"book_id":22,"quantity":1}]', NULL, 'T05 恰好 500', @o5a);
SELECT @o5a AS order_id, total_amount FROM sales_order WHERE order_id = @o5a;
CALL sp_ship_order(@o5a, NULL, 'SF', 'T05-TRK-A', @op_ship, @s5a);
SELECT status, amount_charged, amount_charged = 500.00 AS is_500 FROM shipment WHERE shipment_id = @s5a;
SELECT balance FROM customer WHERE customer_id = 3;

CALL sp_place_order(3, '[{"book_id":22,"quantity":1}]', NULL, 'T05 再发超限', @o5b);
SELECT @o5b AS order_id, total_amount FROM sales_order WHERE order_id = @o5b;
CALL sp_ship_order(@o5b, NULL, 'SF', 'T05-TRK-B', @op_ship, @s5b);
SELECT status, settled_amount, payment_status FROM sales_order WHERE order_id = @o5b;
SELECT balance FROM customer WHERE customer_id = 3;

-- =====================================================================
-- T06 五级客户透支无上限：余额 0 直接发货 10000 允许
-- =====================================================================
SELECT 'T06' AS test, '期望: 发货成功，余额 -10000，订单 SETTLED' AS expectation;
CALL sp_place_order(4, '[{"book_id":23,"quantity":1}]', NULL, 'T06 无限透支', @o6);
SELECT @o6 AS order_id, total_amount FROM sales_order WHERE order_id = @o6;
CALL sp_ship_order(@o6, NULL, 'SF', 'T06-TRK', @op_ship, @s6);
SELECT status, amount_charged FROM shipment WHERE shipment_id = @s6;
SELECT balance FROM customer WHERE customer_id = 4;
SELECT status, settled_amount, payment_status FROM sales_order WHERE order_id = @o6;

-- =====================================================================
-- T07 低库存自动缺书：两次触发不产生重复活动记录，数量取较大值
-- =====================================================================
SELECT 'T07' AS test, '期望: 书 3 活动缺书始终 1 条；数量 3 → 5' AS expectation;
CALL sp_generate_low_stock_shortages(10);
SELECT book_id, quantity, source, status FROM shortage_request WHERE book_id = 3;
SELECT COUNT(*) AS active_shortage_rows FROM shortage_request WHERE book_id = 3 AND status IN ('OPEN','ORDERED');

UPDATE inventory SET on_hand_qty = 0 WHERE book_id = 3;
SELECT book_id, on_hand_qty, available_qty FROM inventory WHERE book_id = 3;
SELECT book_id, quantity, status FROM shortage_request WHERE book_id = 3;

CALL sp_generate_low_stock_shortages(10);
SELECT COUNT(*) AS active_shortage_rows_after_2nd FROM shortage_request WHERE book_id = 3 AND status IN ('OPEN','ORDERED');
SELECT book_id, quantity FROM shortage_request WHERE book_id = 3;

-- =====================================================================
-- T08 到货分配：10 本到货，按 FIFO 分配给两笔各缺 4 本的订单
-- =====================================================================
SELECT 'T08' AS test, '期望: 两订单各预留 4 本；缺书由 11 减至 3；剩余 2 本在库' AS expectation;
CALL sp_place_order(5, '[{"book_id":4,"quantity":4}]', NULL, 'T08 甲', @o8a);
CALL sp_place_order(6, '[{"book_id":4,"quantity":4}]', NULL, 'T08 乙', @o8b);
SELECT order_id, status FROM sales_order WHERE order_id IN (@o8a, @o8b);
SELECT order_id, book_id, quantity, reserved_qty, line_status FROM order_line WHERE order_id IN (@o8a, @o8b);
SELECT book_id, quantity, status FROM shortage_request WHERE book_id = 4;

CALL sp_create_purchase_order(1, '[{"book_id":4,"quantity":10}]', @op_buyer, @po8);
SELECT @po8 AS po_id, total_amount, status FROM purchase_order WHERE po_id = @po8;
SET @pol8 := (SELECT po_line_id FROM purchase_order_line WHERE po_id = @po8 AND book_id = 4);
CALL sp_receive_purchase_order(@po8, CONCAT('[{"po_line_id":', @pol8, ',"quantity":10}]'),
                               'INV-T08', @op_wh, @rcv8);
SELECT @rcv8 AS receipt_id, status, received_at FROM goods_receipt WHERE receipt_id = @rcv8;

SELECT order_id, book_id, quantity, reserved_qty, line_status FROM order_line WHERE order_id IN (@o8a, @o8b);
SELECT book_id, on_hand_qty, reserved_qty, available_qty FROM inventory WHERE book_id = 4;
SELECT book_id, quantity, status, remark FROM shortage_request WHERE book_id = 4;
SELECT po_id, status FROM purchase_order WHERE po_id = @po8;
SELECT po_line_id, book_id, quantity, received_qty, status FROM purchase_order_line WHERE po_id = @po8;

-- =====================================================================
-- T09 分批发货：两次发货，状态 PARTIALLY_SHIPPED → SHIPPED，结算金额合计等于应付
-- =====================================================================
SELECT 'T09' AS test, '期望: 首发货 PARTIALLY_SHIPPED / PARTIAL；二次发货 SHIPPED / SETTLED' AS expectation;
CALL sp_place_order(7, '[{"book_id":5,"quantity":2}]', NULL, 'T09 分批发货', @o9);
SELECT @o9 AS order_id, total_amount, shipping_fee FROM sales_order WHERE order_id = @o9;
SET @ol9 := (SELECT order_line_id FROM order_line WHERE order_id = @o9 LIMIT 1);
CALL sp_ship_order(@o9, CONCAT('[{"order_line_id":', @ol9, ',"quantity":1}]'), 'SF', 'T09-TRK-1', @op_ship, @s9a);
SELECT status, settled_amount, total_amount, payment_status FROM sales_order WHERE order_id = @o9;
CALL sp_ship_order(@o9, CONCAT('[{"order_line_id":', @ol9, ',"quantity":1}]'), 'SF', 'T09-TRK-2', @op_ship, @s9b);
SELECT status, settled_amount, total_amount, payment_status FROM sales_order WHERE order_id = @o9;
SELECT shipment_id, status, amount_charged, shipping_fee_charged FROM shipment WHERE shipment_id IN (@s9a, @s9b);
SELECT on_hand_qty, reserved_qty FROM inventory WHERE book_id = 5;

-- =====================================================================
-- T10 取消未发货订单：释放预留；缺书订阅回退；缺书记录减少
-- =====================================================================
SELECT 'T10' AS test, '期望: 订单 CANCELLED；预留归 0；缺书数量回退 5' AS expectation;
CALL sp_place_order(8, '[{"book_id":18,"quantity":3}]', NULL, 'T10 取消', @o10a);
SELECT @o10a AS order_id, status FROM sales_order WHERE order_id = @o10a;
SELECT book_id, reserved_qty FROM inventory WHERE book_id = 18;
CALL sp_cancel_order(@o10a, @op_sales, '客户取消');
SELECT status FROM sales_order WHERE order_id = @o10a;
SELECT book_id, on_hand_qty, reserved_qty FROM inventory WHERE book_id = 18;

-- 缺书回退场景：书 3 在 T07 后缺 5 本
SELECT book_id, quantity, status FROM shortage_request WHERE book_id = 3;
CALL sp_place_order(8, '[{"book_id":3,"quantity":5}]', NULL, 'T10 缺书单', @o10b);
SELECT order_id, book_id, quantity, reserved_qty, line_status FROM order_line WHERE order_id = @o10b;
SELECT book_id, quantity FROM shortage_request WHERE book_id = 3;
CALL sp_cancel_order(@o10b, @op_sales, '客户取消缺书单');
SELECT book_id, quantity, status FROM shortage_request WHERE book_id = 3;
SELECT status FROM sales_order WHERE order_id = @o10b;

-- =====================================================================
-- T11 订单价格快照：修改图书定价不影响历史订单
-- =====================================================================
SELECT 'T11' AS test, '期望: 改价后 order_line.unit_price 仍 79.00，订单总额不变' AS expectation;
CALL sp_place_order(9, '[{"book_id":6,"quantity":1}]', NULL, 'T11 价格快照', @o11);
SET @ol11 := (SELECT order_line_id FROM order_line WHERE order_id = @o11 LIMIT 1);
SELECT unit_price, discount_rate, line_amount FROM order_line WHERE order_line_id = @ol11;
SELECT total_amount, subtotal, shipping_fee FROM sales_order WHERE order_id = @o11;
UPDATE book SET list_price = 999.00 WHERE book_id = 6;
SELECT list_price AS new_list_price FROM book WHERE book_id = 6;
SELECT unit_price, line_amount FROM order_line WHERE order_line_id = @ol11;
SELECT total_amount FROM sales_order WHERE order_id = @o11;
UPDATE book SET list_price = 79.00 WHERE book_id = 6;  -- 还原

-- =====================================================================
-- T12 支付幂等：同一外部支付流水号只入账一次
-- =====================================================================
SELECT 'T12' AS test, '期望: 两次调用返回同一 payment_id；余额只增加一次' AS expectation;
CALL sp_record_payment(1, NULL, 100.00, 'ALIPAY', 'EXT-T12-001', @op_sales, @p12a);
CALL sp_record_payment(1, NULL, 100.00, 'ALIPAY', 'EXT-T12-001', @op_sales, @p12b);
SELECT @p12a AS payment_id_1, @p12b AS payment_id_2, @p12a = @p12b AS is_same;
SELECT COUNT(*) AS payment_rows, SUM(amount) AS payment_sum FROM payment WHERE external_txn_no = 'EXT-T12-001';
SELECT balance FROM customer WHERE customer_id = 1;
SELECT COUNT(*) AS deposit_rows, SUM(amount) AS deposit_sum
  FROM account_transaction WHERE customer_id = 1 AND txn_type = 'DEPOSIT';

-- =====================================================================
-- T13 账户流水不可篡改：UPDATE/DELETE account_transaction 被触发器拒绝
-- =====================================================================
SELECT 'T13' AS test, '期望: 两条语句均返回 ERROR 45000（只允许新增）' AS expectation;
SET @tx13 := (SELECT MIN(txn_id) FROM account_transaction WHERE customer_id = 1);
UPDATE account_transaction SET amount = 1.00 WHERE txn_id = @tx13;
DELETE FROM account_transaction WHERE txn_id = @tx13;
SELECT COUNT(*) AS txn_rows_still_there FROM account_transaction WHERE txn_id = @tx13;

-- =====================================================================
-- T14 外键与业务约束：删除有订单的客户 / 有订单行的图书被 RESTRICT 拒绝
-- =====================================================================
SELECT 'T14' AS test, '期望: ERROR 1451，客户与图书均删除失败' AS expectation;
DELETE FROM customer WHERE customer_id = 1;
DELETE FROM book WHERE book_id = 1;
SELECT COUNT(*) AS customer1_alive FROM customer WHERE customer_id = 1;
SELECT COUNT(*) AS book1_alive FROM book WHERE book_id = 1;

-- =====================================================================
-- 数据一致性总检
-- =====================================================================
SELECT '一致性检查' AS section;

-- 1) 账户余额 = 该客户全部流水金额之和
SELECT c.customer_id, c.balance,
       COALESCE((SELECT SUM(t.amount) FROM account_transaction t WHERE t.customer_id = c.customer_id), 0) AS txn_sum,
       c.balance = COALESCE((SELECT SUM(t.amount) FROM account_transaction t WHERE t.customer_id = c.customer_id), 0) AS ok
  FROM customer c
 ORDER BY c.customer_id;

-- 2) 订单总额 = 行金额之和 - 折扣 + 运费（生成列口径自检：行金额与 数量*单价*折扣 一致）
SELECT ol.order_line_id, ol.book_id, ol.quantity, ol.unit_price, ol.discount_rate,
       ol.line_amount,
       ROUND(ol.quantity * ol.unit_price * ol.discount_rate, 2) AS expected,
       ol.line_amount = ROUND(ol.quantity * ol.unit_price * ol.discount_rate, 2) AS ok
  FROM order_line ol
 WHERE ol.line_amount <> ROUND(ol.quantity * ol.unit_price * ol.discount_rate, 2);

-- 3) 库存非负且预留不超过现存
SELECT COUNT(*) AS bad_inventory FROM inventory WHERE on_hand_qty < 0 OR reserved_qty < 0 OR reserved_qty > on_hand_qty;

-- 4) 库存预留量 = 未完结订单行预留量之和
SELECT i.book_id, i.reserved_qty AS inv_reserved,
       COALESCE((SELECT SUM(ol.reserved_qty - ol.shipped_qty)
                   FROM order_line ol
                   JOIN sales_order o ON o.order_id = ol.order_id
                  WHERE ol.book_id = i.book_id
                    AND o.status IN ('PENDING','PROCESSING','PARTIALLY_SHIPPED','SHIPPED')), 0) AS order_reserved,
       i.reserved_qty = COALESCE((SELECT SUM(ol.reserved_qty - ol.shipped_qty)
                   FROM order_line ol
                   JOIN sales_order o ON o.order_id = ol.order_id
                  WHERE ol.book_id = i.book_id
                    AND o.status IN ('PENDING','PROCESSING','PARTIALLY_SHIPPED','SHIPPED')), 0) AS ok
  FROM inventory i
 WHERE COALESCE((SELECT SUM(ol.reserved_qty - ol.shipped_qty)
                   FROM order_line ol
                   JOIN sales_order o ON o.order_id = ol.order_id
                  WHERE ol.book_id = i.book_id
                    AND o.status IN ('PENDING','PROCESSING','PARTIALLY_SHIPPED','SHIPPED')), 0) <> i.reserved_qty;

-- 5) 各结构计数（与附录 C 对齐）
SELECT (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='bookstore' AND table_type='BASE TABLE')  AS tables_cnt,
       (SELECT COUNT(*) FROM information_schema.views  WHERE table_schema='bookstore')                              AS views_cnt,
       (SELECT COUNT(*) FROM information_schema.routines WHERE routine_schema='bookstore' AND routine_type='PROCEDURE') AS procs_cnt,
       (SELECT COUNT(*) FROM information_schema.routines WHERE routine_schema='bookstore' AND routine_type='FUNCTION')  AS funcs_cnt,
       (SELECT COUNT(*) FROM information_schema.triggers WHERE trigger_schema='bookstore')                          AS triggers_cnt;
