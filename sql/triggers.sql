-- =====================================================================
-- 网上书店管理系统  触发器脚本 (triggers.sql)
-- 依据：设计报告 §7.4 触发器清单
-- 约定：触发器只做“单行/单表不变量”校验与维护；
--       跨表业务流程（下单、发货、到货分配）由存储过程负责。
-- 前置：先执行 schema.sql
-- =====================================================================

USE bookstore;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. 账户流水：余额变化的唯一入口
-- ---------------------------------------------------------------------
DELIMITER $$

DROP TRIGGER IF EXISTS trg_account_txn_bi$$
CREATE TRIGGER trg_account_txn_bi
BEFORE INSERT ON account_transaction
FOR EACH ROW
BEGIN
  DECLARE v_balance  DECIMAL(12,2) DEFAULT NULL;
  DECLARE v_status   VARCHAR(20)   DEFAULT NULL;
  DECLARE v_limit    DECIMAL(12,2) DEFAULT NULL;
  DECLARE v_deferred TINYINT(1)    DEFAULT NULL;
  DECLARE v_new_bal  DECIMAL(12,2);
  DECLARE v_spent    DECIMAL(14,2) DEFAULT 0;

  IF NEW.amount = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '账户流水金额不能为 0';
  END IF;

  -- 锁定客户行（必须在事务中，调用方为存储过程时已显式开启事务）
  SELECT c.balance, c.status, cl.overdraft_limit, cl.allow_deferred
    INTO v_balance, v_status, v_limit, v_deferred
    FROM customer c
    JOIN credit_level cl ON cl.credit_level_id = c.credit_level_id
   WHERE c.customer_id = NEW.customer_id
   FOR UPDATE;

  IF v_balance IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '账户流水引用的客户不存在';
  END IF;
  IF v_status = 'CLOSED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '客户已注销，不允许记账';
  END IF;

  SET v_new_bal = v_balance + NEW.amount;

  -- 信用校验：不可账期客户要求余额 >= 0；可账期客户要求 新余额 >= -透支上限
  IF v_deferred = 0 THEN
    IF v_new_bal < 0 THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '该信用等级不允许透支，余额不足';
    END IF;
  ELSEIF v_limit IS NOT NULL AND v_new_bal < -v_limit THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '超出信用额度（透支上限）';
  END IF;

  SET NEW.balance_before = v_balance;
  SET NEW.balance_after  = v_new_bal;

  -- 累计购书金额（净退款）：结算增加，退款减少，不为负
  IF NEW.txn_type IN ('ORDER_SETTLE','REFUND') THEN
    SET v_spent = -NEW.amount;
  END IF;

  UPDATE customer
     SET balance     = v_new_bal,
         total_spent = GREATEST(0.00, total_spent + v_spent),
         version     = version + 1
   WHERE customer_id = NEW.customer_id;
END$$

DROP TRIGGER IF EXISTS trg_account_txn_bu$$
CREATE TRIGGER trg_account_txn_bu
BEFORE UPDATE ON account_transaction
FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '账户流水只允许新增，禁止修改';
END$$

DROP TRIGGER IF EXISTS trg_account_txn_bd$$
CREATE TRIGGER trg_account_txn_bd
BEFORE DELETE ON account_transaction
FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '账户流水只允许新增，禁止删除';
END$$

-- ---------------------------------------------------------------------
-- 2. 库存流水：只增不改
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_stock_movement_bu$$
CREATE TRIGGER trg_stock_movement_bu
BEFORE UPDATE ON stock_movement
FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '库存流水只允许新增，禁止修改';
END$$

DROP TRIGGER IF EXISTS trg_stock_movement_bd$$
CREATE TRIGGER trg_stock_movement_bd
BEFORE DELETE ON stock_movement
FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '库存流水只允许新增，禁止删除';
END$$

-- ---------------------------------------------------------------------
-- 3. 低库存 -> 自动缺书（与活动缺书去重，数量取 GREATEST）
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_inventory_low_stock_au$$
CREATE TRIGGER trg_inventory_low_stock_au
AFTER UPDATE ON inventory
FOR EACH ROW
BEGIN
  DECLARE v_available INT;
  DECLARE v_gap       INT;
  DECLARE v_sid       BIGINT UNSIGNED DEFAULT NULL;

  IF NEW.on_hand_qty <> OLD.on_hand_qty THEN
    SET v_available = NEW.on_hand_qty - NEW.reserved_qty;
    IF v_available < NEW.safety_stock THEN
      SET v_gap = NEW.safety_stock - v_available;

      SELECT shortage_id INTO v_sid
        FROM shortage_request
       WHERE book_id = NEW.book_id
         AND status IN ('OPEN','ORDERED')
       LIMIT 1;

      IF v_sid IS NULL THEN
        INSERT INTO shortage_request (book_id, quantity, source, status, remark)
        VALUES (NEW.book_id, GREATEST(v_gap, 1), 'AUTO_LOW_STOCK', 'OPEN', '低库存自动生成');
      ELSE
        UPDATE shortage_request
           SET quantity = GREATEST(quantity, v_gap)
         WHERE shortage_id = v_sid;
      END IF;
    END IF;
  END IF;
END$$

-- ---------------------------------------------------------------------
-- 4. 订单行：数量关系校验 + 行状态自动重算
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_order_line_bi$$
CREATE TRIGGER trg_order_line_bi
BEFORE INSERT ON order_line
FOR EACH ROW
BEGIN
  IF NEW.reserved_qty < 0 OR NEW.reserved_qty > NEW.quantity THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单行预留数量必须在 0 与订购数量之间';
  END IF;
  IF NEW.shipped_qty < 0 OR NEW.shipped_qty > NEW.reserved_qty THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单行发货数量不能超过预留数量';
  END IF;

  IF NEW.line_status <> 'CANCELLED' THEN
    SET NEW.line_status = CASE
      WHEN NEW.shipped_qty >= NEW.quantity           THEN 'SHIPPED'
      WHEN NEW.shipped_qty > 0                       THEN 'PARTIAL_SHIPPED'
      WHEN NEW.reserved_qty = NEW.quantity           THEN 'RESERVED'
      WHEN NEW.reserved_qty > 0                      THEN 'PARTIALLY_RESERVED'
      ELSE 'BACKORDER' END;
  END IF;
END$$

DROP TRIGGER IF EXISTS trg_order_line_bu$$
CREATE TRIGGER trg_order_line_bu
BEFORE UPDATE ON order_line
FOR EACH ROW
BEGIN
  IF NEW.reserved_qty < 0 OR NEW.reserved_qty > NEW.quantity THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单行预留数量必须在 0 与订购数量之间';
  END IF;
  IF NEW.shipped_qty < 0 OR NEW.shipped_qty > NEW.reserved_qty THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单行发货数量不能超过预留数量';
  END IF;

  IF NEW.line_status <> 'CANCELLED' THEN
    SET NEW.line_status = CASE
      WHEN NEW.shipped_qty >= NEW.quantity           THEN 'SHIPPED'
      WHEN NEW.shipped_qty > 0                       THEN 'PARTIAL_SHIPPED'
      WHEN NEW.reserved_qty = NEW.quantity           THEN 'RESERVED'
      WHEN NEW.reserved_qty > 0                      THEN 'PARTIALLY_RESERVED'
      ELSE 'BACKORDER' END;
  END IF;
END$$

-- ---------------------------------------------------------------------
-- 5. 发货行：禁止超发，且必须与发货单同订单
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_shipment_line_bi$$
CREATE TRIGGER trg_shipment_line_bi
BEFORE INSERT ON shipment_line
FOR EACH ROW
BEGIN
  DECLARE v_ol_order    BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_reserved    INT;
  DECLARE v_shipped     INT;
  DECLARE v_unit_price  DECIMAL(10,2);
  DECLARE v_rate        DECIMAL(5,4);
  DECLARE v_ship_order  BIGINT UNSIGNED DEFAULT NULL;

  SELECT order_id, reserved_qty, shipped_qty, unit_price, discount_rate
    INTO v_ol_order, v_reserved, v_shipped, v_unit_price, v_rate
    FROM order_line
   WHERE order_line_id = NEW.order_line_id
   FOR UPDATE;

  IF v_ol_order IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '发货行引用的订单行不存在';
  END IF;

  SELECT order_id INTO v_ship_order
    FROM shipment WHERE shipment_id = NEW.shipment_id;

  IF v_ship_order <> v_ol_order THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '发货行与发货单不属于同一订单';
  END IF;

  IF NEW.quantity > v_reserved - v_shipped THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '发货数量超过该订单行的预留未发数量';
  END IF;

  -- 单价与折扣以订单行快照为准，防止前端篡改
  SET NEW.unit_price    = v_unit_price;
  SET NEW.discount_rate = v_rate;
END$$

-- ---------------------------------------------------------------------
-- 6. 采购行：供应商必须可供该书
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_purchase_order_line_bi$$
CREATE TRIGGER trg_purchase_order_line_bi
BEFORE INSERT ON purchase_order_line
FOR EACH ROW
BEGIN
  DECLARE v_supplier BIGINT UNSIGNED DEFAULT NULL;

  SELECT supplier_id INTO v_supplier
    FROM purchase_order WHERE po_id = NEW.po_id;

  IF v_supplier IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '采购单不存在';
  END IF;

  IF NOT EXISTS (
      SELECT 1 FROM supplier_book
       WHERE supplier_id = v_supplier
         AND book_id     = NEW.book_id
         AND status      = 'ACTIVE')
  THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '该供应商的供货目录中不存在此书，不能采购';
  END IF;
END$$

DROP TRIGGER IF EXISTS trg_purchase_order_line_bu$$
CREATE TRIGGER trg_purchase_order_line_bu
BEFORE UPDATE ON purchase_order_line
FOR EACH ROW
BEGIN
  DECLARE v_supplier BIGINT UNSIGNED DEFAULT NULL;

  IF NEW.book_id <> OLD.book_id OR NEW.po_id <> OLD.po_id THEN
    SELECT supplier_id INTO v_supplier
      FROM purchase_order WHERE po_id = NEW.po_id;
    IF NOT EXISTS (
        SELECT 1 FROM supplier_book
         WHERE supplier_id = v_supplier
           AND book_id     = NEW.book_id
           AND status      = 'ACTIVE')
    THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '该供应商的供货目录中不存在此书，不能采购';
    END IF;
  END IF;

  IF NEW.received_qty < 0 OR NEW.received_qty > NEW.quantity THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已到货数量必须在 0 与采购数量之间';
  END IF;
END$$

-- ---------------------------------------------------------------------
-- 7. 订单状态变更日志
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_order_status_au$$
CREATE TRIGGER trg_order_status_au
AFTER UPDATE ON sales_order
FOR EACH ROW
BEGIN
  IF OLD.status <> NEW.status THEN
    INSERT INTO order_status_log (order_id, old_status, new_status, changed_by, remark)
    VALUES (NEW.order_id, OLD.status, NEW.status, @current_staff_id, NULL);
  END IF;
END$$

-- ---------------------------------------------------------------------
-- 8. 套装分册：不能把自己作为分册
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_book_component_bi$$
CREATE TRIGGER trg_book_component_bi
BEFORE INSERT ON book_component
FOR EACH ROW
BEGIN
  IF NEW.component_book_id IS NOT NULL AND NEW.component_book_id = NEW.set_book_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '套装不能把自己登记为分册';
  END IF;
END$$

-- ---------------------------------------------------------------------
-- 9. 到货单：供应商必须与采购单一致
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_goods_receipt_bi$$
CREATE TRIGGER trg_goods_receipt_bi
BEFORE INSERT ON goods_receipt
FOR EACH ROW
BEGIN
  DECLARE v_po_supplier BIGINT UNSIGNED DEFAULT NULL;

  SELECT supplier_id INTO v_po_supplier
    FROM purchase_order WHERE po_id = NEW.po_id;

  IF v_po_supplier IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '到货单引用的采购单不存在';
  END IF;
  IF v_po_supplier <> NEW.supplier_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '到货单供应商必须与采购单供应商一致';
  END IF;
END$$

-- ---------------------------------------------------------------------
-- 10. 支付：状态机 + 成功支付的外部流水号要求
-- ---------------------------------------------------------------------
DROP TRIGGER IF EXISTS trg_payment_bi$$
CREATE TRIGGER trg_payment_bi
BEFORE INSERT ON payment
FOR EACH ROW
BEGIN
  IF NEW.status = 'SUCCESS'
     AND NEW.method <> 'CASH'
     AND NEW.external_txn_no IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '支付成功必须提供外部流水号（现金除外）';
  END IF;
  IF NEW.status = 'SUCCESS' AND NEW.paid_at IS NULL THEN
    SET NEW.paid_at = NOW();
  END IF;
END$$

DROP TRIGGER IF EXISTS trg_payment_bu$$
CREATE TRIGGER trg_payment_bu
BEFORE UPDATE ON payment
FOR EACH ROW
BEGIN
  IF OLD.status <> NEW.status THEN
    IF NOT (
         (OLD.status = 'PENDING'  AND NEW.status IN ('SUCCESS','FAILED'))
      OR (OLD.status = 'FAILED'   AND NEW.status = 'PENDING')
      OR (OLD.status = 'SUCCESS'  AND NEW.status = 'REFUNDED')
    ) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '非法的支付状态迁移';
    END IF;
  END IF;

  IF NEW.status = 'SUCCESS' AND OLD.status <> 'SUCCESS'
     AND NEW.method <> 'CASH'
     AND NEW.external_txn_no IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '支付成功必须提供外部流水号（现金除外）';
  END IF;
  IF NEW.status = 'SUCCESS' AND NEW.paid_at IS NULL THEN
    SET NEW.paid_at = NOW();
  END IF;
END$$

DELIMITER ;

-- =====================================================================
-- 触发器统计
-- =====================================================================
SELECT trigger_name, event_manipulation, action_timing, event_object_table
FROM information_schema.triggers
WHERE trigger_schema = 'bookstore'
ORDER BY event_object_table, action_timing, event_manipulation;
