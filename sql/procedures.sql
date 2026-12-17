-- =====================================================================
-- 网上书店管理系统  存储过程/函数脚本 (procedures.sql)
-- 依据：设计报告 §7.2、§7.3、§8
-- 约定：
--   * 公共过程自带事务（START TRANSACTION ... COMMIT），调用方不要在外层再包事务；
--   * 内部过程 sp_upsert_shortage / sp_allocate_backorders 不提交，复用调用方事务；
--   * 错误统一 SIGNAL SQLSTATE '45000'，由应用捕获并回滚；
--   * 单号使用“前缀 + 微秒级时间戳”（教学库省略独立序列服务）。
-- 前置：schema.sql, views.sql, triggers.sql
-- =====================================================================

USE bookstore;
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS sp_register_customer;
DROP PROCEDURE IF EXISTS sp_record_payment;
DROP PROCEDURE IF EXISTS sp_change_credit_level;
DROP PROCEDURE IF EXISTS sp_place_order;
DROP PROCEDURE IF EXISTS sp_cancel_order;
DROP PROCEDURE IF EXISTS sp_create_purchase_order;
DROP PROCEDURE IF EXISTS sp_receive_purchase_order;
DROP PROCEDURE IF EXISTS sp_ship_order;
DROP PROCEDURE IF EXISTS sp_confirm_delivery;
DROP PROCEDURE IF EXISTS sp_monthly_credit_review;
DROP PROCEDURE IF EXISTS sp_generate_low_stock_shortages;
DROP PROCEDURE IF EXISTS sp_send_pending_notifications;
DROP PROCEDURE IF EXISTS sp_search_books;
DROP PROCEDURE IF EXISTS sp_upsert_shortage;
DROP PROCEDURE IF EXISTS sp_allocate_backorders;
DROP FUNCTION IF EXISTS fn_customer_effective_price;

DELIMITER $$

-- =====================================================================
-- 函数：客户对某书目的生效金额（列表价 × 客户折扣 × 数量）
-- =====================================================================
CREATE FUNCTION fn_customer_effective_price(
  p_customer_id BIGINT UNSIGNED,
  p_book_id     BIGINT UNSIGNED,
  p_quantity    INT
) RETURNS DECIMAL(14,2)
READS SQL DATA
BEGIN
  DECLARE v_amount DECIMAL(14,2) DEFAULT NULL;

  SELECT ROUND(b.list_price * cl.discount_rate * p_quantity, 2)
    INTO v_amount
    FROM book b
    JOIN customer c      ON c.customer_id = p_customer_id
    JOIN credit_level cl ON cl.credit_level_id = c.credit_level_id
   WHERE b.book_id = p_book_id;

  RETURN v_amount;
END$$

-- =====================================================================
-- 1. sp_register_customer 客户注册
-- =====================================================================
CREATE PROCEDURE sp_register_customer(
  IN  p_login_id      VARCHAR(64),
  IN  p_password_hash VARCHAR(255),
  IN  p_name          VARCHAR(64),
  IN  p_email         VARCHAR(128),
  IN  p_phone         VARCHAR(32),
  IN  p_address_json  JSON,
  OUT p_customer_id   BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_msg VARCHAR(128);
  DECLARE v_exists INT DEFAULT 0;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  IF p_login_id IS NULL OR p_login_id = '' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '登录名不能为空';
  END IF;

  START TRANSACTION;

  SELECT COUNT(*) INTO v_exists FROM customer WHERE login_id = p_login_id;
  IF v_exists > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '登录名已存在';
  END IF;

  INSERT INTO customer (login_id, password_hash, name, email, phone,
                        credit_level_id, balance, total_spent, status, registered_at)
  VALUES (p_login_id, p_password_hash, p_name, p_email, p_phone,
          1, 0.00, 0.00, 'ACTIVE', NOW());

  SET p_customer_id = LAST_INSERT_ID();

  -- 首个地址：is_default=1，default_key 生成列保证每人唯一默认地址
  IF p_address_json IS NOT NULL AND JSON_VALID(p_address_json)
     AND JSON_LENGTH(p_address_json) > 0 THEN
    INSERT INTO customer_address (customer_id, recipient, phone, province, city,
                                  district, detail, postal_code, is_default)
    VALUES (p_customer_id,
            JSON_UNQUOTE(JSON_EXTRACT(p_address_json, '$.recipient')),
            JSON_UNQUOTE(JSON_EXTRACT(p_address_json, '$.phone')),
            JSON_UNQUOTE(JSON_EXTRACT(p_address_json, '$.province')),
            JSON_UNQUOTE(JSON_EXTRACT(p_address_json, '$.city')),
            JSON_UNQUOTE(JSON_EXTRACT(p_address_json, '$.district')),
            JSON_UNQUOTE(JSON_EXTRACT(p_address_json, '$.detail')),
            JSON_UNQUOTE(JSON_EXTRACT(p_address_json, '$.postal_code')),
            1);
  END IF;

  COMMIT;
END$$

-- =====================================================================
-- 2. sp_record_payment 记录支付成功（充值：写 DEPOSIT 流水，增加余额）
--    external_txn_no 幂等：已成功的同一外部流水号直接返回原 payment_id
-- =====================================================================
CREATE PROCEDURE sp_record_payment(
  IN  p_customer_id    BIGINT UNSIGNED,
  IN  p_order_id       BIGINT UNSIGNED,
  IN  p_amount         DECIMAL(12,2),
  IN  p_method         VARCHAR(20),
  IN  p_external_txn_no VARCHAR(64),
  IN  p_operator_id    BIGINT UNSIGNED,
  OUT p_payment_id     BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_status   VARCHAR(20);
  DECLARE v_balance  DECIMAL(12,2);
  DECLARE v_order_cust BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_order_status VARCHAR(20) DEFAULT NULL;
  DECLARE v_payment_no VARCHAR(40);
  DECLARE v_existing BIGINT UNSIGNED DEFAULT NULL;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  IF p_amount IS NULL OR p_amount <= 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '支付金额必须大于 0';
  END IF;
  IF p_method NOT IN ('ALIPAY','WECHAT','BANK','CASH') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '不支持的支付方式';
  END IF;
  IF p_method <> 'CASH' AND (p_external_txn_no IS NULL OR p_external_txn_no = '') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '非现金支付必须提供外部流水号';
  END IF;

  START TRANSACTION;

  -- 幂等：同一外部流水号已成功入账，直接返回
  IF p_external_txn_no IS NOT NULL AND p_external_txn_no <> '' THEN
    SELECT payment_id INTO v_existing
      FROM payment
     WHERE external_txn_no = p_external_txn_no
       AND status = 'SUCCESS'
     LIMIT 1;
    IF v_existing IS NOT NULL THEN
      SET p_payment_id = v_existing;
      COMMIT;
      LEAVE proc;
    END IF;
  END IF;

  SELECT status, balance INTO v_status, v_balance
    FROM customer
   WHERE customer_id = p_customer_id
   FOR UPDATE;

  IF v_status IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '客户不存在';
  END IF;
  IF v_status = 'CLOSED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '客户已注销，不能入账';
  END IF;

  IF p_order_id IS NOT NULL THEN
    SELECT customer_id, status INTO v_order_cust, v_order_status
      FROM sales_order WHERE order_id = p_order_id FOR UPDATE;
    IF v_order_cust IS NULL THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单不存在';
    END IF;
    IF v_order_cust <> p_customer_id THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单不属于该客户';
    END IF;
    IF v_order_status = 'CANCELLED' THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已取消订单不能支付';
    END IF;
  END IF;

  SET v_payment_no = CONCAT('PAY', DATE_FORMAT(NOW(6), '%Y%m%d%H%i%s%f'));

  INSERT INTO payment (payment_no, customer_id, order_id, amount, method,
                       external_txn_no, status, paid_at, operator_id, remark)
  VALUES (v_payment_no, p_customer_id, p_order_id, p_amount, p_method,
          p_external_txn_no, 'SUCCESS', NOW(), p_operator_id, NULL);

  SET p_payment_id = LAST_INSERT_ID();

  -- 充值流水：金额为正；余额由 trg_account_txn_bi 落账
  INSERT INTO account_transaction (customer_id, txn_type, amount, currency,
                                   payment_id, order_id, operator_id,
                                   idempotency_key, memo)
  VALUES (p_customer_id, 'DEPOSIT', p_amount, 'CNY',
          p_payment_id, p_order_id, p_operator_id,
          CONCAT('PAY:', v_payment_no), '订单支付/账户充值');

  INSERT INTO notification (customer_id, type, channel, recipient, subject, content,
                            related_type, related_id, status)
  SELECT p_customer_id, 'PAYMENT_RECEIVED', 'INBOX',
         COALESCE(c.email, c.phone, c.login_id),
         '充值成功',
         CONCAT('已成功入账 ', p_amount, ' 元，支付单号 ', v_payment_no),
         'ORDER', p_order_id, 'PENDING'
    FROM customer c WHERE c.customer_id = p_customer_id;

  COMMIT;
END$$

-- =====================================================================
-- 3. sp_change_credit_level 调整信用等级（人工）
-- =====================================================================
CREATE PROCEDURE sp_change_credit_level(
  IN p_customer_id BIGINT UNSIGNED,
  IN p_new_level   TINYINT UNSIGNED,
  IN p_reason      VARCHAR(255),
  IN p_operator_id BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_old_level TINYINT UNSIGNED;
  DECLARE v_balance   DECIMAL(12,2);
  DECLARE v_limit     DECIMAL(12,2);
  DECLARE v_exists    INT DEFAULT 0;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  IF p_new_level < 1 OR p_new_level > 5 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '信用等级必须在 1～5 之间';
  END IF;

  START TRANSACTION;

  SELECT credit_level_id, balance INTO v_old_level, v_balance
    FROM customer WHERE customer_id = p_customer_id FOR UPDATE;

  IF v_old_level IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '客户不存在';
  END IF;
  IF v_old_level = p_new_level THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '新等级与当前等级相同';
  END IF;

  SELECT COUNT(*) INTO v_exists FROM credit_level WHERE credit_level_id = p_new_level;
  IF v_exists = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '目标信用等级不存在';
  END IF;

  -- 降级不得突破当前负余额：新等级透支上限必须容纳现有欠款
  SELECT overdraft_limit INTO v_limit FROM credit_level WHERE credit_level_id = p_new_level;
  IF v_balance < -COALESCE(v_limit, 999999999.99) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '降级后余额将突破新等级信用上限，请先收款';
  END IF;

  UPDATE customer SET credit_level_id = p_new_level WHERE customer_id = p_customer_id;

  INSERT INTO credit_change_log (customer_id, old_level_id, new_level_id,
                                 change_type, reason, changed_by)
  VALUES (p_customer_id, v_old_level, p_new_level, 'MANUAL', p_reason, p_operator_id);

  INSERT INTO notification (customer_id, type, channel, recipient, subject, content,
                            related_type, related_id, status)
  SELECT p_customer_id, 'CREDIT_CHANGED', 'INBOX',
         COALESCE(c.email, c.phone, c.login_id),
         '信用等级调整',
         CONCAT('信用等级已由 ', v_old_level, ' 级调整为 ', p_new_level, ' 级'),
         'CREDIT', p_customer_id, 'PENDING'
    FROM customer c WHERE c.customer_id = p_customer_id;

  COMMIT;
END$$

-- =====================================================================
-- 4. sp_place_order 下单：价格/折扣快照、库存预留、缺书登记
--    p_items_json: [{"book_id":1001,"quantity":2}, ...]
-- =====================================================================
CREATE PROCEDURE sp_place_order(
  IN  p_customer_id BIGINT UNSIGNED,
  IN  p_items_json  JSON,
  IN  p_address_id  BIGINT UNSIGNED,
  IN  p_remark      VARCHAR(255),
  OUT p_order_id    BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_msg        VARCHAR(128);
  DECLARE v_status     VARCHAR(20);
  DECLARE v_level      TINYINT UNSIGNED;
  DECLARE v_rate       DECIMAL(5,4);
  DECLARE v_credit_id  TINYINT UNSIGNED;
  DECLARE v_addr_id    BIGINT UNSIGNED;
  DECLARE v_rec        VARCHAR(64);
  DECLARE v_phone      VARCHAR(32);
  DECLARE v_addr       VARCHAR(255);
  DECLARE v_postal     VARCHAR(16);
  DECLARE v_cnt        INT DEFAULT 0;
  DECLARE v_order_no   VARCHAR(40);
  DECLARE v_subtotal   DECIMAL(14,2) DEFAULT 0.00;
  DECLARE v_line_sum   DECIMAL(14,2) DEFAULT 0.00;
  DECLARE v_discount   DECIMAL(14,2);
  DECLARE v_fee        DECIMAL(12,2);
  DECLARE v_seq        INT DEFAULT 0;
  DECLARE v_book       BIGINT UNSIGNED;
  DECLARE v_qty        INT;
  DECLARE v_price      DECIMAL(10,2);
  DECLARE v_sale       VARCHAR(20);
  DECLARE v_on_hand    INT;
  DECLARE v_reserved   INT;
  DECLARE v_available  INT;
  DECLARE v_reserve    INT;
  DECLARE v_line_amt   DECIMAL(14,2);
  DECLARE v_short      INT;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  IF p_items_json IS NULL OR JSON_VALID(p_items_json) = 0
     OR JSON_LENGTH(p_items_json) = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单明细不能为空';
  END IF;

  START TRANSACTION;

  -- 锁定客户，读取等级与折扣
  SELECT c.status, c.credit_level_id, cl.discount_rate
    INTO v_status, v_credit_id, v_rate
    FROM customer c
    JOIN credit_level cl ON cl.credit_level_id = c.credit_level_id
   WHERE c.customer_id = p_customer_id
   FOR UPDATE;

  IF v_status IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '客户不存在';
  END IF;
  IF v_status <> 'ACTIVE' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '账户状态异常，不能下单';
  END IF;

  -- 收货地址
  IF p_address_id IS NULL THEN
    SELECT COUNT(*) INTO v_cnt FROM customer_address WHERE customer_id = p_customer_id;
    IF v_cnt = 0 THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '缺少收货地址';
    END IF;
    SELECT address_id, recipient, phone,
           CONCAT_WS(' ', province, city, district, detail), postal_code
      INTO v_addr_id, v_rec, v_phone, v_addr, v_postal
      FROM customer_address
     WHERE customer_id = p_customer_id
     ORDER BY is_default DESC, address_id
     LIMIT 1;
  ELSE
    SELECT address_id, recipient, phone,
           CONCAT_WS(' ', province, city, district, detail), postal_code
      INTO v_addr_id, v_rec, v_phone, v_addr, v_postal
      FROM customer_address
     WHERE address_id = p_address_id AND customer_id = p_customer_id
     LIMIT 1;
    IF v_addr_id IS NULL THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '收货地址不存在或不属于该客户';
    END IF;
  END IF;

  -- 明细聚合（同书合并，保证 order_line 一书一行）
  DROP TEMPORARY TABLE IF EXISTS tmp_items;
  CREATE TEMPORARY TABLE tmp_items (
    book_id  BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    quantity INT NOT NULL
  ) ENGINE = MEMORY;

  INSERT INTO tmp_items (book_id, quantity)
  SELECT jt.book_id, SUM(jt.quantity)
    FROM JSON_TABLE(p_items_json, '$[*]' COLUMNS (
           book_id  BIGINT UNSIGNED PATH '$.book_id',
           quantity INT             PATH '$.quantity'
         )) jt
   GROUP BY jt.book_id;

  IF (SELECT COUNT(*) FROM tmp_items) = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单明细不能为空';
  END IF;

  IF EXISTS (SELECT 1 FROM tmp_items WHERE quantity IS NULL OR quantity <= 0) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订购数量必须大于 0';
  END IF;

  -- 书目必须在售/可预订
  SELECT COUNT(*) INTO v_cnt
    FROM tmp_items ti
    JOIN book b ON b.book_id = ti.book_id
   WHERE b.sale_status IN ('ON_SALE','PREORDER');
  IF v_cnt <> (SELECT COUNT(*) FROM tmp_items) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单中存在不存在或不可售的书目';
  END IF;

  SET v_order_no = CONCAT('SO', DATE_FORMAT(NOW(6), '%Y%m%d%H%i%s%f'));

  INSERT INTO sales_order (order_no, customer_id, order_date, status,
                           subtotal, discount_amount, shipping_fee, settled_amount,
                           payment_status, credit_level_id, discount_rate,
                           address_id, shipping_recipient, shipping_phone,
                           shipping_address, shipping_postal_code, customer_remark)
  VALUES (v_order_no, p_customer_id, NOW(), 'PENDING',
          0.00, 0.00, 0.00, 0.00,
          'UNSETTLED', v_credit_id, v_rate,
          v_addr_id, v_rec, v_phone, v_addr, v_postal, p_remark);

  SET p_order_id = LAST_INSERT_ID();

  -- 按 book_id 升序加锁，避免并发下单死锁
  read_loop: BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE cur CURSOR FOR
      SELECT book_id, quantity FROM tmp_items ORDER BY book_id;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    item_loop: LOOP
      FETCH cur INTO v_book, v_qty;
      IF done THEN
        LEAVE item_loop;
      END IF;

      SET v_seq = v_seq + 1;

      SELECT list_price, sale_status INTO v_price, v_sale
        FROM book WHERE book_id = v_book;

      -- 库存行必须存在（新增书目时由导入脚本/此过程补建）
      SELECT COUNT(*) INTO v_cnt FROM inventory WHERE book_id = v_book;
      IF v_cnt = 0 THEN
        INSERT INTO inventory (book_id, on_hand_qty, reserved_qty, safety_stock)
        VALUES (v_book, 0, 0, 5);
      END IF;

      SELECT on_hand_qty, reserved_qty INTO v_on_hand, v_reserved
        FROM inventory WHERE book_id = v_book FOR UPDATE;

      SET v_available = v_on_hand - v_reserved;
      SET v_reserve = LEAST(v_qty, GREATEST(v_available, 0));

      SET v_line_amt = ROUND(v_qty * v_price * v_rate, 2);

      INSERT INTO order_line (order_id, line_no, book_id, quantity, unit_price,
                              discount_rate, reserved_qty, shipped_qty,
                              line_status)
      VALUES (p_order_id, v_seq, v_book, v_qty, v_price,
              v_rate, v_reserve, 0,
              CASE WHEN v_reserve = 0              THEN 'BACKORDER'
                   WHEN v_reserve < v_qty          THEN 'PARTIALLY_RESERVED'
                   ELSE 'RESERVED' END);

      IF v_reserve > 0 THEN
        UPDATE inventory
           SET reserved_qty = reserved_qty + v_reserve,
               version = version + 1
         WHERE book_id = v_book;

        INSERT INTO stock_movement (book_id, movement_type, on_hand_delta, reserved_delta,
                                    on_hand_after, reserved_after, reference_type,
                                    reference_id, operator_id, note)
        VALUES (v_book, 'RESERVE', 0, v_reserve,
                v_on_hand, v_reserved + v_reserve, 'ORDER',
                p_order_id, NULL, CONCAT('订单 ', v_order_no, ' 预留'));
      END IF;

      IF v_reserve < v_qty THEN
        SET v_short = v_qty - v_reserve;
        CALL sp_upsert_shortage(v_book, v_short, 'CUSTOMER_ORDER', p_customer_id, p_order_id);
      END IF;

      SET v_subtotal = v_subtotal + ROUND(v_qty * v_price, 2);
      SET v_line_sum = v_line_sum + v_line_amt;
    END LOOP;
    CLOSE cur;
  END;

  SET v_discount = GREATEST(v_subtotal - v_line_sum, 0.00);
  -- 运费规则：小计满 199 元包邮，否则 10 元（首张发货单一次性收取）
  SET v_fee = CASE WHEN v_subtotal >= 199.00 THEN 0.00 ELSE 10.00 END;

  UPDATE sales_order
     SET subtotal        = v_subtotal,
         discount_amount = v_discount,
         shipping_fee    = v_fee
   WHERE order_id = p_order_id;

  INSERT INTO notification (customer_id, type, channel, recipient, subject, content,
                            related_type, related_id, status)
  SELECT p_customer_id, 'ORDER_CONFIRMED', 'INBOX',
         COALESCE(c.email, c.phone, c.login_id),
         '订单已创建',
         CONCAT('订单 ', v_order_no, ' 已创建，应付金额 ', ROUND(v_line_sum + v_fee, 2), ' 元'),
         'ORDER', p_order_id, 'PENDING'
    FROM customer c WHERE c.customer_id = p_customer_id;

  COMMIT;
END$$

-- =====================================================================
-- 5. sp_cancel_order 取消未发货订单：释放预留、回退缺书、取消订阅
-- =====================================================================
CREATE PROCEDURE sp_cancel_order(
  IN p_order_id    BIGINT UNSIGNED,
  IN p_operator_id BIGINT UNSIGNED,
  IN p_reason      VARCHAR(255)
)
proc: BEGIN
  DECLARE v_status    VARCHAR(20);
  DECLARE v_customer  BIGINT UNSIGNED;
  DECLARE v_shipped   INT DEFAULT 0;
  DECLARE v_line_id   BIGINT UNSIGNED;
  DECLARE v_book      BIGINT UNSIGNED;
  DECLARE v_qty       INT;
  DECLARE v_reserved  INT;
  DECLARE v_on_hand   INT;
  DECLARE v_release   INT;
  DECLARE v_unmet     INT;
  DECLARE v_sid       BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_sqty      INT;
  DECLARE v_left      INT;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  START TRANSACTION;

  SELECT status, customer_id INTO v_status, v_customer
    FROM sales_order WHERE order_id = p_order_id FOR UPDATE;

  IF v_status IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单不存在';
  END IF;
  IF v_status = 'CANCELLED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单已取消';
  END IF;
  IF v_status = 'COMPLETED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已完成订单不能取消';
  END IF;

  SELECT COALESCE(SUM(shipped_qty), 0) INTO v_shipped
    FROM order_line WHERE order_id = p_order_id;
  IF v_shipped > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已有发货的订单不能取消';
  END IF;

  line_loop: BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE cur CURSOR FOR
      SELECT order_line_id, book_id, quantity, reserved_qty
        FROM order_line WHERE order_id = p_order_id ORDER BY book_id;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    lp: LOOP
      FETCH cur INTO v_line_id, v_book, v_qty, v_reserved;
      IF done THEN
        LEAVE lp;
      END IF;

      SET v_release = v_reserved;
      SET v_unmet   = v_qty - v_reserved;

      IF v_release > 0 THEN
        SELECT on_hand_qty INTO v_on_hand FROM inventory WHERE book_id = v_book FOR UPDATE;

        UPDATE inventory
           SET reserved_qty = reserved_qty - v_release,
               version = version + 1
         WHERE book_id = v_book;

        INSERT INTO stock_movement (book_id, movement_type, on_hand_delta, reserved_delta,
                                    on_hand_after, reserved_after, reference_type,
                                    reference_id, operator_id, note)
        VALUES (v_book, 'RELEASE', 0, -v_release,
                v_on_hand, v_reserved - v_release, 'ORDER',
                p_order_id, p_operator_id, '订单取消释放预留');
      END IF;

      UPDATE order_line
         SET reserved_qty = 0,
             line_status  = 'CANCELLED'
       WHERE order_line_id = v_line_id;

      -- 回退缺书需求：只回退“本次订单未满足量”
      -- 注意：用标量子查询取活动缺书，避免 NOT FOUND 处理器提前结束游标循环
      IF v_unmet > 0 THEN
        SET v_sid = (SELECT shortage_id FROM shortage_request
                      WHERE book_id = v_book AND status IN ('OPEN','ORDERED')
                      LIMIT 1);
        SET v_sqty = (SELECT quantity FROM shortage_request
                       WHERE book_id = v_book AND status IN ('OPEN','ORDERED')
                       LIMIT 1);

        IF v_sid IS NOT NULL THEN
          SET v_left = v_sqty - v_unmet;

          UPDATE shortage_subscription
             SET status = 'CANCELLED'
           WHERE shortage_id = v_sid AND order_id = p_order_id;

          IF v_left <= 0 THEN
            -- 数量保留历史最小正值（CHECK quantity > 0）
            UPDATE shortage_request
               SET status = 'CANCELLED', resolved_at = NOW(), quantity = 1
             WHERE shortage_id = v_sid;
          ELSE
            UPDATE shortage_request SET quantity = v_left WHERE shortage_id = v_sid;
          END IF;
        END IF;
      END IF;
    END LOOP;
    CLOSE cur;
  END;

  UPDATE sales_order
     SET status = 'CANCELLED', cancel_reason = p_reason
   WHERE order_id = p_order_id;

  COMMIT;
END$$

-- =====================================================================
-- 6. sp_create_purchase_order 创建采购单（SUBMITTED），可关联活动缺书
--    p_items_json: [{"book_id":1001,"quantity":20,"unit_cost":25.00}, ...]
--    unit_cost 省略时取供应商供货价
-- =====================================================================
CREATE PROCEDURE sp_create_purchase_order(
  IN  p_supplier_id BIGINT UNSIGNED,
  IN  p_items_json  JSON,
  IN  p_operator_id BIGINT UNSIGNED,
  OUT p_po_id       BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_status  VARCHAR(20);
  DECLARE v_po_no   VARCHAR(40);
  DECLARE v_seq     INT DEFAULT 0;
  DECLARE v_book    BIGINT UNSIGNED;
  DECLARE v_qty     INT;
  DECLARE v_cost    DECIMAL(10,2);
  DECLARE v_subtot  DECIMAL(14,2) DEFAULT 0.00;
  DECLARE v_po_line BIGINT UNSIGNED;
  DECLARE v_sid     BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_lead    INT;
  DECLARE v_lead_max INT DEFAULT 0;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  IF p_items_json IS NULL OR JSON_LENGTH(p_items_json) = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '采购明细不能为空';
  END IF;

  START TRANSACTION;

  SELECT status INTO v_status FROM supplier WHERE supplier_id = p_supplier_id FOR UPDATE;
  IF v_status IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '供应商不存在';
  END IF;
  IF v_status <> 'ACTIVE' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '供应商已停用';
  END IF;

  DROP TEMPORARY TABLE IF EXISTS tmp_po_items;
  CREATE TEMPORARY TABLE tmp_po_items (
    book_id  BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    quantity INT NOT NULL,
    unit_cost DECIMAL(10,2) NULL
  ) ENGINE = MEMORY;

  INSERT INTO tmp_po_items (book_id, quantity, unit_cost)
  SELECT jt.book_id, SUM(jt.quantity), MAX(jt.unit_cost)
    FROM JSON_TABLE(p_items_json, '$[*]' COLUMNS (
           book_id   BIGINT UNSIGNED PATH '$.book_id',
           quantity  INT             PATH '$.quantity',
           unit_cost DECIMAL(10,2)   PATH '$.unit_cost'
         )) jt
   GROUP BY jt.book_id;

  IF EXISTS (SELECT 1 FROM tmp_po_items WHERE quantity IS NULL OR quantity <= 0) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '采购数量必须大于 0';
  END IF;

  SET v_po_no = CONCAT('PO', DATE_FORMAT(NOW(6), '%Y%m%d%H%i%s%f'));

  INSERT INTO purchase_order (po_no, supplier_id, status, order_date, expected_date,
                              subtotal, shipping_fee, created_by, remark)
  VALUES (v_po_no, p_supplier_id, 'SUBMITTED', NOW(), NOW(),
          0.00, 0.00, p_operator_id, NULL);

  SET p_po_id = LAST_INSERT_ID();

  item_loop: BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE cur CURSOR FOR
      SELECT book_id, quantity, unit_cost FROM tmp_po_items ORDER BY book_id;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    lp: LOOP
      FETCH cur INTO v_book, v_qty, v_cost;
      IF done THEN
        LEAVE lp;
      END IF;

      SET v_seq = v_seq + 1;

      IF v_cost IS NULL THEN
        SET v_cost = (SELECT supply_price FROM supplier_book
                       WHERE supplier_id = p_supplier_id AND book_id = v_book
                         AND status = 'ACTIVE'
                       LIMIT 1);
      END IF;
      IF v_cost IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '供应商未供应该书目，且未提供采购价';
      END IF;

      INSERT INTO purchase_order_line (po_id, line_no, book_id, quantity, received_qty,
                                       unit_cost, status)
      VALUES (p_po_id, v_seq, v_book, v_qty, 0, v_cost, 'OPEN');

      SET v_po_line = LAST_INSERT_ID();
      SET v_subtot = v_subtot + ROUND(v_qty * v_cost, 2);

      SET v_lead = (SELECT lead_time_days FROM supplier_book
                     WHERE supplier_id = p_supplier_id AND book_id = v_book
                     LIMIT 1);

      -- 关联活动缺书：标记 ORDERED 并记录采购行
      SET v_sid = (SELECT shortage_id FROM shortage_request
                    WHERE book_id = v_book AND status IN ('OPEN','ORDERED')
                    LIMIT 1);

      IF v_sid IS NOT NULL THEN
        UPDATE shortage_request
           SET status = 'ORDERED', purchase_order_line_id = v_po_line
         WHERE shortage_id = v_sid;
      END IF;

      SET v_lead_max = GREATEST(v_lead_max, COALESCE(v_lead, 0));
    END LOOP;
    CLOSE cur;
  END;

  UPDATE purchase_order
     SET subtotal      = v_subtot,
         expected_date = DATE_ADD(CURDATE(), INTERVAL v_lead_max DAY)
   WHERE po_id = p_po_id;

  COMMIT;
END$$

-- =====================================================================
-- 7. sp_receive_purchase_order 到货验收：入库、更新采购行、分配缺货订单
--    p_lines_json: [{"po_line_id":5,"quantity":20}, ...]
-- =====================================================================
CREATE PROCEDURE sp_receive_purchase_order(
  IN  p_po_id        BIGINT UNSIGNED,
  IN  p_lines_json   JSON,
  IN  p_invoice_no   VARCHAR(64),
  IN  p_operator_id  BIGINT UNSIGNED,
  OUT p_receipt_id   BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_status    VARCHAR(20);
  DECLARE v_supplier  BIGINT UNSIGNED;
  DECLARE v_receipt_no VARCHAR(40);
  DECLARE v_book      BIGINT UNSIGNED;
  DECLARE v_qty       INT;
  DECLARE v_po_line   BIGINT UNSIGNED;
  DECLARE v_ordered   INT;
  DECLARE v_received  INT;
  DECLARE v_cost      DECIMAL(10,2);
  DECLARE v_on_hand   INT;
  DECLARE v_reserved  INT;
  DECLARE v_cnt       INT DEFAULT 0;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  IF p_lines_json IS NULL OR JSON_LENGTH(p_lines_json) = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '到货明细不能为空';
  END IF;

  START TRANSACTION;

  SELECT status, supplier_id INTO v_status, v_supplier
    FROM purchase_order WHERE po_id = p_po_id FOR UPDATE;

  IF v_status IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '采购单不存在';
  END IF;
  IF v_status NOT IN ('SUBMITTED','PARTIAL') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '当前采购单状态不允许到货验收';
  END IF;

  DROP TEMPORARY TABLE IF EXISTS tmp_rcv;
  CREATE TEMPORARY TABLE tmp_rcv (
    po_line_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    quantity   INT NOT NULL
  ) ENGINE = MEMORY;

  INSERT INTO tmp_rcv (po_line_id, quantity)
  SELECT jt.po_line_id, SUM(jt.quantity)
    FROM JSON_TABLE(p_lines_json, '$[*]' COLUMNS (
           po_line_id BIGINT UNSIGNED PATH '$.po_line_id',
           quantity   INT             PATH '$.quantity'
         )) jt
   GROUP BY jt.po_line_id;

  IF EXISTS (SELECT 1 FROM tmp_rcv WHERE quantity IS NULL OR quantity <= 0) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '到货数量必须大于 0';
  END IF;

  -- 到货明细必须属于本采购单，且不超过未到货量
  SELECT COUNT(*) INTO v_cnt
    FROM tmp_rcv t
    JOIN purchase_order_line pl ON pl.po_line_id = t.po_line_id AND pl.po_id = p_po_id;
  IF v_cnt <> (SELECT COUNT(*) FROM tmp_rcv) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '到货明细包含不属于该采购单的行';
  END IF;

  SELECT COUNT(*) INTO v_cnt
    FROM tmp_rcv t
    JOIN purchase_order_line pl ON pl.po_line_id = t.po_line_id
   WHERE t.quantity > pl.quantity - pl.received_qty;
  IF v_cnt > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '到货数量超过未到货数量';
  END IF;

  SET v_receipt_no = CONCAT('GR', DATE_FORMAT(NOW(6), '%Y%m%d%H%i%s%f'));

  INSERT INTO goods_receipt (receipt_no, po_id, supplier_id, received_at,
                             received_by, invoice_no, status, remark)
  VALUES (v_receipt_no, p_po_id, v_supplier, NOW(),
          p_operator_id, p_invoice_no, 'POSTED', NULL);

  SET p_receipt_id = LAST_INSERT_ID();

  DROP TEMPORARY TABLE IF EXISTS tmp_books;
  CREATE TEMPORARY TABLE tmp_books (book_id BIGINT UNSIGNED NOT NULL PRIMARY KEY) ENGINE = MEMORY;

  rcv_loop: BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE cur CURSOR FOR
      SELECT t.po_line_id, t.quantity, pl.book_id, pl.unit_cost, pl.quantity, pl.received_qty
        FROM tmp_rcv t
        JOIN purchase_order_line pl ON pl.po_line_id = t.po_line_id
       ORDER BY pl.book_id;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    lp: LOOP
      FETCH cur INTO v_po_line, v_qty, v_book, v_cost, v_ordered, v_received;
      IF done THEN
        LEAVE lp;
      END IF;

      INSERT INTO goods_receipt_line (receipt_id, po_line_id, book_id, quantity,
                                      unit_cost)
      VALUES (p_receipt_id, v_po_line, v_book, v_qty, v_cost);

      UPDATE purchase_order_line
         SET received_qty = received_qty + v_qty,
             status = CASE WHEN received_qty + v_qty >= quantity THEN 'RECEIVED'
                           ELSE 'PARTIAL' END
       WHERE po_line_id = v_po_line;

      -- 库存行必须存在
      SELECT COUNT(*) INTO v_cnt FROM inventory WHERE book_id = v_book;
      IF v_cnt = 0 THEN
        INSERT INTO inventory (book_id, on_hand_qty, reserved_qty, safety_stock)
        VALUES (v_book, 0, 0, 5);
      END IF;

      SELECT on_hand_qty, reserved_qty INTO v_on_hand, v_reserved
        FROM inventory WHERE book_id = v_book FOR UPDATE;

      UPDATE inventory
         SET on_hand_qty = on_hand_qty + v_qty,
             version = version + 1
       WHERE book_id = v_book;

      INSERT INTO stock_movement (book_id, movement_type, on_hand_delta, reserved_delta,
                                  on_hand_after, reserved_after, reference_type,
                                  reference_id, operator_id, note)
      VALUES (v_book, 'RECEIPT', v_qty, 0,
              v_on_hand + v_qty, v_reserved, 'RECEIPT',
              p_receipt_id, p_operator_id, CONCAT('采购到货 ', v_receipt_no));

      INSERT IGNORE INTO tmp_books (book_id) VALUES (v_book);
    END LOOP;
    CLOSE cur;
  END;

  -- 采购单状态
  SELECT COUNT(*) INTO v_cnt
    FROM purchase_order_line
   WHERE po_id = p_po_id
     AND received_qty < quantity
     AND status <> 'CANCELLED';

  UPDATE purchase_order
     SET status = CASE WHEN v_cnt = 0 THEN 'RECEIVED' ELSE 'PARTIAL' END
   WHERE po_id = p_po_id;

  -- 到货分配：先缺货订单（FIFO），再安全库存
  rcv2: BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE cur CURSOR FOR SELECT book_id FROM tmp_books;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    lp: LOOP
      FETCH cur INTO v_book;
      IF done THEN
        LEAVE lp;
      END IF;
      CALL sp_allocate_backorders(v_book);
    END LOOP;
    CLOSE cur;
  END;

  COMMIT;
END$$

-- =====================================================================
-- 8. sp_ship_order 发货：校验信用、扣库存/预留、结算、生成发货单
--    p_lines_json: [{"order_line_id":88,"quantity":1}, ...]；为空表示全部可发
-- =====================================================================
CREATE PROCEDURE sp_ship_order(
  IN  p_order_id    BIGINT UNSIGNED,
  IN  p_lines_json  JSON,
  IN  p_carrier     VARCHAR(50),
  IN  p_tracking_no VARCHAR(64),
  IN  p_operator_id BIGINT UNSIGNED,
  OUT p_shipment_id BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_status     VARCHAR(20);
  DECLARE v_customer   BIGINT UNSIGNED;
  DECLARE v_ship_no    VARCHAR(40);
  DECLARE v_first      INT DEFAULT 0;
  DECLARE v_charge     DECIMAL(14,2) DEFAULT 0.00;
  DECLARE v_fee        DECIMAL(12,2) DEFAULT 0.00;
  DECLARE v_bal        DECIMAL(12,2);
  DECLARE v_limit      DECIMAL(12,2);
  DECLARE v_cust_status VARCHAR(20);
  DECLARE v_new_bal    DECIMAL(12,2);
  DECLARE v_line_id    BIGINT UNSIGNED;
  DECLARE v_qty        INT;
  DECLARE v_book       BIGINT UNSIGNED;
  DECLARE v_ol_qty     INT;
  DECLARE v_reserved   INT;
  DECLARE v_shipped    INT;
  DECLARE v_price      DECIMAL(10,2);
  DECLARE v_rate       DECIMAL(5,4);
  DECLARE v_on_hand    INT;
  DECLARE v_new_reserved INT;
  DECLARE v_qty_total  INT DEFAULT 0;
  DECLARE v_ship_total INT DEFAULT 0;
  DECLARE v_settled    DECIMAL(14,2);
  DECLARE v_total      DECIMAL(14,2);
  DECLARE v_new_status VARCHAR(20);

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  START TRANSACTION;

  SELECT status, customer_id, shipping_fee INTO v_status, v_customer, v_fee
    FROM sales_order WHERE order_id = p_order_id FOR UPDATE;

  IF v_status IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '订单不存在';
  END IF;
  IF v_status NOT IN ('PENDING','PROCESSING','PARTIALLY_SHIPPED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '当前订单状态不允许发货';
  END IF;

  DROP TEMPORARY TABLE IF EXISTS tmp_ship;
  CREATE TEMPORARY TABLE tmp_ship (
    order_line_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    quantity      INT NOT NULL
  ) ENGINE = MEMORY;

  IF p_lines_json IS NULL OR JSON_LENGTH(p_lines_json) = 0 THEN
    INSERT INTO tmp_ship (order_line_id, quantity)
    SELECT order_line_id, reserved_qty - shipped_qty
      FROM order_line
     WHERE order_id = p_order_id
       AND reserved_qty > shipped_qty
       AND line_status <> 'CANCELLED';
  ELSE
    INSERT INTO tmp_ship (order_line_id, quantity)
    SELECT jt.order_line_id, SUM(jt.quantity)
      FROM JSON_TABLE(p_lines_json, '$[*]' COLUMNS (
             order_line_id BIGINT UNSIGNED PATH '$.order_line_id',
             quantity      INT             PATH '$.quantity'
           )) jt
     GROUP BY jt.order_line_id;
  END IF;

  IF (SELECT COUNT(*) FROM tmp_ship) = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '没有可发货的订单行';
  END IF;

  -- 发货行必须属于本订单、数量合法
  IF EXISTS (
      SELECT 1 FROM tmp_ship t
      LEFT JOIN order_line ol ON ol.order_line_id = t.order_line_id
       WHERE ol.order_id IS NULL
          OR ol.order_id <> p_order_id
          OR t.quantity IS NULL
          OR t.quantity <= 0
          OR t.quantity > ol.reserved_qty - ol.shipped_qty) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '发货行不存在、不属于该订单或超过预留未发数量';
  END IF;

  SELECT COUNT(*) INTO v_first FROM shipment WHERE order_id = p_order_id;

  SET v_ship_no = CONCAT('SH', DATE_FORMAT(NOW(6), '%Y%m%d%H%i%s%f'));

  INSERT INTO shipment (shipment_no, order_id, shipment_date, carrier, tracking_no,
                        status, amount_charged, shipping_fee_charged, operator_id)
  VALUES (v_ship_no, p_order_id, NOW(), p_carrier, p_tracking_no,
          'SHIPPED', 0.00, 0.00, p_operator_id);

  SET p_shipment_id = LAST_INSERT_ID();

  ship_loop: BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE cur CURSOR FOR
      SELECT t.order_line_id, t.quantity
        FROM tmp_ship t
        JOIN order_line ol ON ol.order_line_id = t.order_line_id
       ORDER BY ol.book_id;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    lp: LOOP
      FETCH cur INTO v_line_id, v_qty;
      IF done THEN
        LEAVE lp;
      END IF;

      SELECT book_id, quantity, reserved_qty, shipped_qty, unit_price, discount_rate
        INTO v_book, v_ol_qty, v_reserved, v_shipped, v_price, v_rate
        FROM order_line WHERE order_line_id = v_line_id FOR UPDATE;

      SELECT on_hand_qty INTO v_on_hand FROM inventory WHERE book_id = v_book FOR UPDATE;

      SET v_new_reserved = v_reserved - v_qty;

      UPDATE inventory
         SET on_hand_qty = on_hand_qty - v_qty,
             reserved_qty = reserved_qty - v_qty,
             version = version + 1
       WHERE book_id = v_book;

      -- 触发器 trg_shipment_line_bi 会以订单行快照覆盖单价/折扣并校验数量
      INSERT INTO shipment_line (shipment_id, order_line_id, quantity,
                                 unit_price, discount_rate)
      VALUES (p_shipment_id, v_line_id, v_qty, v_price, v_rate);

      UPDATE order_line
         SET shipped_qty = shipped_qty + v_qty
       WHERE order_line_id = v_line_id;

      INSERT INTO stock_movement (book_id, movement_type, on_hand_delta, reserved_delta,
                                  on_hand_after, reserved_after, reference_type,
                                  reference_id, operator_id, note)
      VALUES (v_book, 'SHIP', -v_qty, -v_qty,
              v_on_hand - v_qty, v_new_reserved, 'SHIPMENT',
              p_shipment_id, p_operator_id, CONCAT('发货 ', v_ship_no));

      SET v_charge = v_charge + ROUND(v_qty * v_price * v_rate, 2);
    END LOOP;
    CLOSE cur;
  END;

  -- 首张发货单一次性收取订单运费
  IF v_first = 0 THEN
    SET v_charge = v_charge + v_fee;
  END IF;

  UPDATE shipment
     SET amount_charged = v_charge,
         shipping_fee_charged = CASE WHEN v_first = 0 THEN v_fee ELSE 0.00 END
   WHERE shipment_id = p_shipment_id;

  -- 信用校验：新余额 >= -COALESCE(透支上限, 无穷)
  SELECT c.status, c.balance, cl.overdraft_limit
    INTO v_cust_status, v_bal, v_limit
    FROM customer c
    JOIN credit_level cl ON cl.credit_level_id = c.credit_level_id
   WHERE c.customer_id = v_customer
   FOR UPDATE;

  IF v_cust_status = 'CLOSED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '客户已注销，不能结算发货';
  END IF;

  SET v_new_bal = v_bal - v_charge;
  IF v_limit IS NOT NULL AND v_new_bal < -v_limit THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '余额不足且超出信用额度，发货被拒绝';
  END IF;

  INSERT INTO account_transaction (customer_id, txn_type, amount, currency,
                                   order_id, shipment_id, operator_id,
                                   idempotency_key, memo)
  VALUES (v_customer, 'ORDER_SETTLE', -v_charge, 'CNY',
          p_order_id, p_shipment_id, p_operator_id,
          CONCAT('SHIP:', v_ship_no), CONCAT('发货结算 ', v_ship_no));

  SELECT COALESCE(SUM(quantity),0), COALESCE(SUM(shipped_qty),0)
    INTO v_qty_total, v_ship_total
    FROM order_line
   WHERE order_id = p_order_id AND line_status <> 'CANCELLED';

  SET v_new_status = CASE
      WHEN v_ship_total >= v_qty_total AND v_qty_total > 0 THEN 'SHIPPED'
      WHEN v_ship_total > 0 THEN 'PARTIALLY_SHIPPED'
      ELSE v_status END;

  SELECT total_amount, settled_amount INTO v_total, v_settled
    FROM sales_order WHERE order_id = p_order_id FOR UPDATE;

  UPDATE sales_order
     SET settled_amount = v_settled + v_charge,
         payment_status = CASE WHEN v_settled + v_charge >= v_total THEN 'SETTLED'
                               WHEN v_settled + v_charge > 0 THEN 'PARTIAL'
                               ELSE 'UNSETTLED' END,
         status = v_new_status
   WHERE order_id = p_order_id;

  INSERT INTO notification (customer_id, type, channel, recipient, subject, content,
                            related_type, related_id, status)
  SELECT v_customer, 'ORDER_SHIPPED', 'INBOX',
         COALESCE(c.email, c.phone, c.login_id),
         '订单已发货',
         CONCAT('发货单 ', v_ship_no, ' 已生成，本次结算 ', v_charge, ' 元'),
         'SHIPMENT', p_shipment_id, 'PENDING'
    FROM customer c WHERE c.customer_id = v_customer;

  COMMIT;
END$$

-- =====================================================================
-- 9. sp_confirm_delivery 确认送达：全部送达且全部发出后完成订单
-- =====================================================================
CREATE PROCEDURE sp_confirm_delivery(
  IN p_shipment_id BIGINT UNSIGNED,
  IN p_operator_id BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_status   VARCHAR(20);
  DECLARE v_order    BIGINT UNSIGNED;
  DECLARE v_pending  INT DEFAULT 0;
  DECLARE v_unshipped INT DEFAULT 0;
  DECLARE v_order_status VARCHAR(20);

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  START TRANSACTION;

  SELECT status, order_id INTO v_status, v_order
    FROM shipment WHERE shipment_id = p_shipment_id FOR UPDATE;

  IF v_status IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '发货单不存在';
  END IF;
  IF v_status NOT IN ('PREPARED','SHIPPED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '当前发货单状态不允许确认送达';
  END IF;

  UPDATE shipment SET status = 'DELIVERED' WHERE shipment_id = p_shipment_id;

  SELECT COUNT(*) INTO v_pending
    FROM shipment
   WHERE order_id = v_order AND status <> 'DELIVERED';

  SELECT COUNT(*) INTO v_unshipped
    FROM order_line
   WHERE order_id = v_order
     AND line_status <> 'CANCELLED'
     AND shipped_qty < quantity;

  IF v_pending = 0 AND v_unshipped = 0 THEN
    SELECT status INTO v_order_status FROM sales_order WHERE order_id = v_order FOR UPDATE;
    IF v_order_status NOT IN ('CANCELLED','COMPLETED') THEN
      UPDATE sales_order
         SET status = 'COMPLETED', completed_at = NOW()
       WHERE order_id = v_order;
    END IF;
  END IF;

  COMMIT;
END$$

-- =====================================================================
-- 10. sp_monthly_credit_review 月度信用评审（按当月消费额自动调级）
-- =====================================================================
CREATE PROCEDURE sp_monthly_credit_review(
  IN p_period CHAR(7)
)
proc: BEGIN
  DECLARE v_customer   BIGINT UNSIGNED;
  DECLARE v_level      TINYINT UNSIGNED;
  DECLARE v_balance    DECIMAL(12,2);
  DECLARE v_spend      DECIMAL(14,2);
  DECLARE v_target     TINYINT UNSIGNED;
  DECLARE v_limit      DECIMAL(12,2);
  DECLARE v_msg        VARCHAR(128);
  DECLARE v_cnt        INT DEFAULT 0;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  IF p_period IS NULL OR p_period NOT REGEXP '^[0-9]{4}-(0[1-9]|1[0-2])$' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '统计期间格式应为 YYYY-MM';
  END IF;

  START TRANSACTION;

  review_loop: BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE cur CURSOR FOR
      SELECT customer_id, credit_level_id, balance
        FROM customer WHERE status = 'ACTIVE' ORDER BY customer_id;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    lp: LOOP
      FETCH cur INTO v_customer, v_level, v_balance;
      IF done THEN
        LEAVE lp;
      END IF;

      SELECT COALESCE(SUM(-amount), 0) INTO v_spend
        FROM account_transaction
       WHERE customer_id = v_customer
         AND txn_type = 'ORDER_SETTLE'
         AND DATE_FORMAT(created_at, '%Y-%m') = p_period;

      SET v_target = CASE
          WHEN v_spend >= 5000.00 THEN 5
          WHEN v_spend >= 2000.00 THEN 4
          WHEN v_spend >= 800.00  THEN 3
          WHEN v_spend >= 200.00  THEN 2
          ELSE 1 END;

      IF v_target <> v_level THEN
        SET v_limit = (SELECT overdraft_limit FROM credit_level
                        WHERE credit_level_id = v_target);

        -- 降级不得突破当前负余额
        IF v_target < v_level AND v_balance < -COALESCE(v_limit, 999999999.99) THEN
          SET v_cnt = v_cnt + 1;   -- 跳过（先收款再降级）
        ELSE
          UPDATE customer SET credit_level_id = v_target WHERE customer_id = v_customer;
          INSERT INTO credit_change_log (customer_id, old_level_id, new_level_id,
                                         change_type, reason, changed_by)
          VALUES (v_customer, v_level, v_target, 'AUTO',
                  CONCAT('月度评审 ', p_period, ' 消费 ', v_spend, ' 元'), NULL);

          INSERT INTO notification (customer_id, type, channel, recipient, subject, content,
                                    related_type, related_id, status)
          SELECT v_customer, 'CREDIT_CHANGED', 'INBOX',
                 COALESCE(c.email, c.phone, c.login_id),
                 '信用等级调整',
                 CONCAT('按 ', p_period, ' 消费情况，信用等级由 ', v_level, ' 级调整为 ', v_target, ' 级'),
                 'CREDIT', v_customer, 'PENDING'
            FROM customer c WHERE c.customer_id = v_customer;

          SET v_cnt = v_cnt + 1;
        END IF;
      END IF;
    END LOOP;
    CLOSE cur;
  END;

  COMMIT;
  SELECT v_cnt AS reviewed_changes, p_period AS period;
END$$

-- =====================================================================
-- 11. sp_generate_low_stock_shortages 低库存批量扫描
-- =====================================================================
CREATE PROCEDURE sp_generate_low_stock_shortages(
  IN p_limit INT
)
proc: BEGIN
  DECLARE v_book    BIGINT UNSIGNED;
  DECLARE v_gap     INT;
  DECLARE v_count   INT DEFAULT 0;
  DECLARE v_batch   INT DEFAULT 0;
  DECLARE v_n       INT;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  SET v_n = CASE WHEN p_limit IS NULL OR p_limit <= 0 THEN 100 ELSE p_limit END;

  scan_loop: BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE cur CURSOR FOR
      SELECT book_id, safety_stock - available_qty
        FROM inventory
       WHERE available_qty < safety_stock
       ORDER BY book_id
       LIMIT v_n;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    lp: LOOP
      FETCH cur INTO v_book, v_gap;
      IF done THEN
        LEAVE lp;
      END IF;

      CALL sp_upsert_shortage(v_book, GREATEST(v_gap, 1), 'AUTO_LOW_STOCK', NULL, NULL);
      SET v_count = v_count + 1;
      SET v_batch = v_batch + 1;

      IF v_batch >= 100 THEN
        COMMIT;
        SET v_batch = 0;
      END IF;
    END LOOP;
    CLOSE cur;
  END;

  COMMIT;
  SELECT v_count AS scanned_books;
END$$

-- =====================================================================
-- 12. sp_send_pending_notifications 发件箱投递（模拟渠道发送）
-- =====================================================================
CREATE PROCEDURE sp_send_pending_notifications(
  IN p_limit INT
)
proc: BEGIN
  DECLARE v_n INT;
  DECLARE v_ok INT DEFAULT 0;
  DECLARE v_fail INT DEFAULT 0;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  SET v_n = CASE WHEN p_limit IS NULL OR p_limit <= 0 THEN 100 ELSE p_limit END;

  START TRANSACTION;

  -- 正常投递
  UPDATE notification
     SET status = 'SENT', sent_at = NOW(), error_msg = NULL
   WHERE status = 'PENDING'
     AND recipient IS NOT NULL AND recipient <> ''
     AND retry_count < 3
   ORDER BY notification_id
   LIMIT v_n;

  SET v_ok = ROW_COUNT();

  -- 无收件人或重试超限：标记失败并累计重试次数
  UPDATE notification
     SET status = 'FAILED',
         retry_count = retry_count + 1,
         error_msg = '收件人不可用或重试超限'
   WHERE status = 'PENDING'
     AND (recipient IS NULL OR recipient = '' OR retry_count >= 3)
   ORDER BY notification_id
   LIMIT v_n;

  SET v_fail = ROW_COUNT();

  COMMIT;

  SELECT v_ok AS sent, v_fail AS failed;
END$$

-- =====================================================================
-- 13. sp_search_books 组合条件检索（分页）
-- =====================================================================
CREATE PROCEDURE sp_search_books(
  IN p_isbn      VARCHAR(20),
  IN p_title     VARCHAR(255),
  IN p_publisher VARCHAR(255),
  IN p_keyword   VARCHAR(64),
  IN p_author    VARCHAR(128),
  IN p_page      INT,
  IN p_size      INT
)
proc: BEGIN
  DECLARE v_page INT DEFAULT 1;
  DECLARE v_size INT DEFAULT 10;
  DECLARE v_off  INT DEFAULT 0;

  SET v_page = CASE WHEN p_page IS NULL OR p_page < 1 THEN 1 ELSE p_page END;
  SET v_size = CASE WHEN p_size IS NULL OR p_size < 1 THEN 10
                    WHEN p_size > 100 THEN 100 ELSE p_size END;
  SET v_off = (v_page - 1) * v_size;

  SELECT COUNT(*) AS total
    FROM v_book_catalog b
   WHERE (p_isbn IS NULL OR p_isbn = '' OR b.isbn = p_isbn)
     AND (p_title IS NULL OR p_title = '' OR b.title LIKE CONCAT('%', p_title, '%'))
     AND (p_publisher IS NULL OR p_publisher = '' OR b.publisher_name LIKE CONCAT('%', p_publisher, '%'))
     AND (p_keyword IS NULL OR p_keyword = '' OR b.keywords LIKE CONCAT('%', p_keyword, '%'))
     AND (p_author IS NULL OR p_author = '' OR b.authors LIKE CONCAT('%', p_author, '%'));

  SELECT b.book_id, b.isbn, b.title, b.subtitle, b.publisher_name, b.authors,
         b.keywords, b.list_price, b.available_qty, b.sale_status
    FROM v_book_catalog b
   WHERE (p_isbn IS NULL OR p_isbn = '' OR b.isbn = p_isbn)
     AND (p_title IS NULL OR p_title = '' OR b.title LIKE CONCAT('%', p_title, '%'))
     AND (p_publisher IS NULL OR p_publisher = '' OR b.publisher_name LIKE CONCAT('%', p_publisher, '%'))
     AND (p_keyword IS NULL OR p_keyword = '' OR b.keywords LIKE CONCAT('%', p_keyword, '%'))
     AND (p_author IS NULL OR p_author = '' OR b.authors LIKE CONCAT('%', p_author, '%'))
   ORDER BY b.book_id
   LIMIT v_off, v_size;
END$$

-- =====================================================================
-- 14. sp_upsert_shortage 内部过程：创建/累加活动缺书及订阅
--     顾客需求累加；低库存自动补货取 GREATEST（不重复累加）
--     不提交，复用调用方事务
-- =====================================================================
CREATE PROCEDURE sp_upsert_shortage(
  IN p_book_id     BIGINT UNSIGNED,
  IN p_qty         INT,
  IN p_source      VARCHAR(20),
  IN p_customer_id BIGINT UNSIGNED,
  IN p_order_id    BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_sid    BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_status VARCHAR(20);

  IF p_qty IS NULL OR p_qty <= 0 THEN
    LEAVE proc;
  END IF;
  IF p_source NOT IN ('DIRECT','AUTO_LOW_STOCK','CUSTOMER_ORDER') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '缺书来源非法';
  END IF;

  SET v_sid = (SELECT shortage_id FROM shortage_request
                WHERE book_id = p_book_id AND status IN ('OPEN','ORDERED')
                LIMIT 1);

  IF v_sid IS NULL THEN
    INSERT INTO shortage_request (book_id, quantity, source, status, remark)
    VALUES (p_book_id, p_qty, p_source, 'OPEN',
            CASE p_source WHEN 'CUSTOMER_ORDER' THEN '顾客下单未满足'
                          WHEN 'AUTO_LOW_STOCK'  THEN '低库存自动生成'
                          ELSE '人工登记' END);
    SET v_sid = LAST_INSERT_ID();
  ELSE
    SET v_status = (SELECT status FROM shortage_request WHERE shortage_id = v_sid);

    IF p_source = 'AUTO_LOW_STOCK' THEN
      -- 自动补货只补安全库存缺口，不重复累加
      UPDATE shortage_request
         SET quantity = GREATEST(quantity, p_qty)
       WHERE shortage_id = v_sid;
    ELSE
      -- 顾客新增需求累加
      UPDATE shortage_request
         SET quantity = quantity + p_qty
       WHERE shortage_id = v_sid;
    END IF;
  END IF;

  -- 订阅登记（同一订单/客户对同一缺书只保留一条）
  IF p_customer_id IS NOT NULL THEN
    INSERT INTO shortage_subscription (shortage_id, customer_id, order_id, quantity, status)
    VALUES (v_sid, p_customer_id, p_order_id, p_qty, 'WAITING')
    ON DUPLICATE KEY UPDATE
      quantity = quantity + VALUES(quantity),
      status = CASE WHEN status = 'CANCELLED' THEN 'WAITING' ELSE status END;
  END IF;
END$$

-- =====================================================================
-- 15. sp_allocate_backorders 内部过程：到货后按订单 FIFO 分配库存
--     只分配未预留量；同步 order_line.reserved_qty / inventory.reserved_qty
--     并写 RESERVE 流水；减少活动缺书数量，清零后置 RECEIVED
--     不提交，复用调用方事务
-- =====================================================================
CREATE PROCEDURE sp_allocate_backorders(
  IN p_book_id BIGINT UNSIGNED
)
proc: BEGIN
  DECLARE v_sid       BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_sqty      INT;
  DECLARE v_available INT DEFAULT 0;
  DECLARE v_on_hand   INT DEFAULT 0;
  DECLARE v_reserved  INT DEFAULT 0;
  DECLARE v_alloc_all INT DEFAULT 0;
  DECLARE v_line      BIGINT UNSIGNED;
  DECLARE v_need      INT;
  DECLARE v_alloc     INT;
  DECLARE v_order     BIGINT UNSIGNED;
  DECLARE v_cust      BIGINT UNSIGNED;
  DECLARE v_left      INT;

  SET v_sid = (SELECT shortage_id FROM shortage_request
                WHERE book_id = p_book_id AND status IN ('OPEN','ORDERED')
                LIMIT 1);
  IF v_sid IS NULL THEN
    LEAVE proc;      -- 没有活动缺书，无需分配
  END IF;

  SET v_sqty = (SELECT quantity FROM shortage_request WHERE shortage_id = v_sid);

  SELECT on_hand_qty, reserved_qty INTO v_on_hand, v_reserved
    FROM inventory WHERE book_id = p_book_id FOR UPDATE;

  IF v_on_hand IS NULL THEN
    LEAVE proc;
  END IF;

  SET v_available = GREATEST(v_on_hand - v_reserved, 0);

  alloc_loop: BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE cur CURSOR FOR
      SELECT ol.order_line_id, ol.quantity - ol.reserved_qty, o.order_id, o.customer_id
        FROM order_line ol
        JOIN sales_order o ON o.order_id = ol.order_id
       WHERE ol.book_id = p_book_id
         AND ol.line_status IN ('BACKORDER','PARTIALLY_RESERVED')
         AND o.status NOT IN ('CANCELLED','COMPLETED')
       ORDER BY o.order_date, o.order_id, ol.line_no;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN cur;
    lp: LOOP
      FETCH cur INTO v_line, v_need, v_order, v_cust;
      IF done THEN
        LEAVE lp;
      END IF;

      IF v_available > 0 AND v_need > 0 THEN
        SET v_alloc = LEAST(v_need, v_available);

        SELECT on_hand_qty, reserved_qty INTO v_on_hand, v_reserved
          FROM inventory WHERE book_id = p_book_id FOR UPDATE;

        UPDATE order_line
           SET reserved_qty = reserved_qty + v_alloc
         WHERE order_line_id = v_line;

        UPDATE inventory
           SET reserved_qty = reserved_qty + v_alloc,
               version = version + 1
         WHERE book_id = p_book_id;

        INSERT INTO stock_movement (book_id, movement_type, on_hand_delta, reserved_delta,
                                    on_hand_after, reserved_after, reference_type,
                                    reference_id, operator_id, note)
        VALUES (p_book_id, 'RESERVE', 0, v_alloc,
                v_on_hand, v_reserved + v_alloc, 'ORDER',
                v_order, NULL, '到货后自动分配缺货订单');

        INSERT INTO notification (customer_id, type, channel, recipient, subject, content,
                                  related_type, related_id, status)
        SELECT v_cust, 'SHORTAGE_ARRIVAL', 'INBOX',
               COALESCE(c.email, c.phone, c.login_id),
               '缺货图书已到货',
               CONCAT('您订购的图书已到货并完成预留，数量 ', v_alloc, ' 本'),
               'ORDER', v_order, 'PENDING'
          FROM customer c WHERE c.customer_id = v_cust;

        SET v_available  = v_available - v_alloc;
        SET v_alloc_all  = v_alloc_all + v_alloc;
      END IF;
    END LOOP;
    CLOSE cur;
  END;

  IF v_alloc_all > 0 THEN
    SET v_left = v_sqty - v_alloc_all;

    IF v_left <= 0 THEN
      -- 需求已全部满足：关闭缺书并通知订阅客户（数量保留历史最小正值）
      UPDATE shortage_request
         SET status = 'RECEIVED', resolved_at = NOW(), quantity = 1
       WHERE shortage_id = v_sid;

      UPDATE shortage_subscription
         SET status = 'NOTIFIED', notified_at = NOW()
       WHERE shortage_id = v_sid AND status = 'WAITING';
    ELSE
      UPDATE shortage_request
         SET quantity = v_left
       WHERE shortage_id = v_sid;
    END IF;
  END IF;
END$$

DELIMITER ;

-- =====================================================================
-- 统计：函数与存储过程数量
-- =====================================================================
SELECT routine_type, COUNT(*) AS cnt
  FROM information_schema.routines
 WHERE routine_schema = 'bookstore'
 GROUP BY routine_type;

