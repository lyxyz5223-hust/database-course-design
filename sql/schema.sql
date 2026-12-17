-- =====================================================================
-- 网上书店管理系统  数据库建表脚本 (schema.sql)
-- 目标 DBMS : MySQL 8.0 (InnoDB, utf8mb4)
-- 依据      : docs/网上书店管理系统-数据库设计报告.md §4 逻辑模型
-- 说明      : 本脚本会先 DROP DATABASE bookstore 再重建，
--             仅适用于教学实验环境，请勿在有生产数据的实例上执行。
-- 执行      : mysql -u experiment -p < sql/schema.sql
-- =====================================================================

DROP DATABASE IF EXISTS bookstore;
CREATE DATABASE bookstore
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;
USE bookstore;

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. 字典与主数据
-- ---------------------------------------------------------------------

CREATE TABLE credit_level (
  credit_level_id TINYINT       NOT NULL COMMENT '信用等级编号 1-5',
  level_name      VARCHAR(20)   NOT NULL COMMENT '等级名称',
  discount_rate   DECIMAL(5,4)  NOT NULL COMMENT '结算折扣率，0.9 表示九折',
  allow_deferred  TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否允许先发货后付款',
  overdraft_limit DECIMAL(12,2) NULL     COMMENT '透支上限，NULL 表示无限',
  description     VARCHAR(200)  NULL     COMMENT '规则说明',
  PRIMARY KEY (credit_level_id),
  CONSTRAINT ck_credit_level_id       CHECK (credit_level_id BETWEEN 1 AND 5),
  CONSTRAINT ck_credit_level_discount CHECK (discount_rate > 0 AND discount_rate <= 1),
  CONSTRAINT ck_credit_level_deferred CHECK (allow_deferred IN (0,1)),
  CONSTRAINT ck_credit_level_rule CHECK (
         (credit_level_id IN (1,2) AND allow_deferred = 0
              AND overdraft_limit IS NOT NULL AND overdraft_limit = 0)
      OR (credit_level_id IN (3,4) AND allow_deferred = 1
              AND overdraft_limit IS NOT NULL AND overdraft_limit > 0)
      OR (credit_level_id = 5 AND allow_deferred = 1 AND overdraft_limit IS NULL)
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='信用等级字典';

CREATE TABLE publisher (
  publisher_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '出版社 ID',
  name         VARCHAR(150)    NOT NULL COMMENT '出版社名称',
  contact_name VARCHAR(100)    NULL,
  phone        VARCHAR(30)     NULL,
  email        VARCHAR(254)    NULL,
  address      VARCHAR(255)    NULL,
  website      VARCHAR(255)    NULL,
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (publisher_id),
  UNIQUE KEY uk_publisher_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='出版社';

CREATE TABLE author (
  author_id   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  name        VARCHAR(100)    NOT NULL,
  nationality VARCHAR(50)     NULL,
  birth_year  SMALLINT        NULL,
  bio         TEXT            NULL,
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (author_id),
  KEY ix_author_name (name),
  CONSTRAINT ck_author_birth_year CHECK (birth_year IS NULL OR birth_year BETWEEN 1800 AND 2100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='作者';

CREATE TABLE keyword (
  keyword_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  keyword    VARCHAR(50)     NOT NULL,
  created_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (keyword_id),
  UNIQUE KEY uk_keyword (keyword)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='关键字';

CREATE TABLE staff (
  staff_id      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  username      VARCHAR(50)     NOT NULL COMMENT '登录名',
  password_hash VARCHAR(255)    NOT NULL,
  real_name     VARCHAR(100)    NOT NULL,
  role_code     VARCHAR(20)     NOT NULL COMMENT 'ADMIN/SALES/PURCHASER/WAREHOUSE/SHIPPER',
  email         VARCHAR(254)    NULL,
  phone         VARCHAR(30)     NULL,
  status        VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
  created_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (staff_id),
  UNIQUE KEY uk_staff_username (username),
  UNIQUE KEY uk_staff_email (email),
  CONSTRAINT ck_staff_role   CHECK (role_code IN ('ADMIN','SALES','PURCHASER','WAREHOUSE','SHIPPER')),
  CONSTRAINT ck_staff_status CHECK (status IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='内部员工';

CREATE TABLE supplier (
  supplier_id  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  supplier_code VARCHAR(30)    NOT NULL COMMENT '供应商编码',
  name         VARCHAR(150)    NOT NULL,
  contact_name VARCHAR(100)    NULL,
  phone        VARCHAR(30)     NULL,
  email        VARCHAR(254)    NULL,
  address      VARCHAR(255)    NULL,
  tax_no       VARCHAR(50)     NULL,
  status       VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
  rating       DECIMAL(3,2)    NULL COMMENT '供应商评级 0-5',
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (supplier_id),
  UNIQUE KEY uk_supplier_code (supplier_code),
  CONSTRAINT ck_supplier_status CHECK (status IN ('ACTIVE','INACTIVE')),
  CONSTRAINT ck_supplier_rating CHECK (rating IS NULL OR (rating >= 0 AND rating <= 5))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='供应商';

-- ---------------------------------------------------------------------
-- 2. 客户与信用
-- ---------------------------------------------------------------------

CREATE TABLE customer (
  customer_id     BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '客户 ID',
  login_id        VARCHAR(50)     NOT NULL COMMENT '网上登录 ID',
  password_hash   VARCHAR(255)    NOT NULL COMMENT '密码哈希',
  name            VARCHAR(100)    NOT NULL COMMENT '客户名称/昵称',
  email           VARCHAR(254)    NULL     COMMENT '通知邮箱',
  phone           VARCHAR(30)     NULL,
  credit_level_id TINYINT         NOT NULL DEFAULT 1,
  balance         DECIMAL(12,2)   NOT NULL DEFAULT 0.00 COMMENT '账户余额，负数为应收',
  total_spent     DECIMAL(14,2)   NOT NULL DEFAULT 0.00 COMMENT '累计购书金额（净退款）',
  status          VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
  registered_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  last_login_at   DATETIME        NULL,
  updated_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  version         INT             NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  PRIMARY KEY (customer_id),
  UNIQUE KEY uk_customer_login (login_id),
  UNIQUE KEY uk_customer_email (email),
  KEY ix_customer_credit_level (credit_level_id),
  KEY ix_customer_status (status),
  CONSTRAINT fk_customer_credit_level FOREIGN KEY (credit_level_id)
      REFERENCES credit_level (credit_level_id),
  CONSTRAINT ck_customer_total_spent CHECK (total_spent >= 0),
  CONSTRAINT ck_customer_status      CHECK (status IN ('ACTIVE','LOCKED','CLOSED')),
  CONSTRAINT ck_customer_balance     CHECK (balance >= -999999999.99)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='客户';

CREATE TABLE customer_address (
  address_id  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  customer_id BIGINT UNSIGNED NOT NULL,
  recipient   VARCHAR(100)    NOT NULL COMMENT '收件人',
  phone       VARCHAR(30)     NOT NULL,
  province    VARCHAR(50)     NOT NULL,
  city        VARCHAR(50)     NOT NULL,
  district    VARCHAR(50)     NULL,
  detail      VARCHAR(255)    NOT NULL COMMENT '详细地址',
  postal_code VARCHAR(20)     NULL,
  is_default  TINYINT(1)      NOT NULL DEFAULT 0,
  default_key BIGINT GENERATED ALWAYS AS
              (CASE WHEN is_default = 1 THEN customer_id END) VIRTUAL
              COMMENT '生成列：每客户最多一个默认地址',
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (address_id),
  UNIQUE KEY uk_address_default (default_key),
  KEY ix_address_customer (customer_id),
  CONSTRAINT fk_address_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
  CONSTRAINT ck_address_is_default CHECK (is_default IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='客户收货地址';

CREATE TABLE credit_change_log (
  change_id    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  customer_id  BIGINT UNSIGNED NOT NULL,
  old_level_id TINYINT         NULL COMMENT '原等级，首次设置为空',
  new_level_id TINYINT         NOT NULL,
  change_type  VARCHAR(20)     NOT NULL COMMENT 'MANUAL/AUTO',
  reason       VARCHAR(255)    NOT NULL,
  changed_by   BIGINT UNSIGNED NULL COMMENT '操作人，自动任务为空',
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (change_id),
  KEY ix_credit_log_customer (customer_id, created_at),
  CONSTRAINT fk_credit_log_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
  CONSTRAINT fk_credit_log_old_level FOREIGN KEY (old_level_id) REFERENCES credit_level (credit_level_id),
  CONSTRAINT fk_credit_log_new_level FOREIGN KEY (new_level_id) REFERENCES credit_level (credit_level_id),
  CONSTRAINT fk_credit_log_staff FOREIGN KEY (changed_by) REFERENCES staff (staff_id),
  CONSTRAINT ck_credit_log_type CHECK (change_type IN ('MANUAL','AUTO'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='信用等级变更日志';

-- ---------------------------------------------------------------------
-- 3. 图书主数据
-- ---------------------------------------------------------------------

CREATE TABLE book (
  book_id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '书目 ID',
  isbn             VARCHAR(20)     NOT NULL COMMENT 'ISBN/书号（销售单元）',
  title            VARCHAR(200)    NOT NULL,
  subtitle         VARCHAR(200)    NULL,
  publisher_id     BIGINT UNSIGNED NOT NULL,
  list_price       DECIMAL(10,2)   NOT NULL COMMENT '定价',
  publication_date DATE            NULL,
  edition          VARCHAR(30)     NULL,
  language         VARCHAR(30)     NOT NULL DEFAULT '中文',
  page_count       INT             NULL,
  cover_url        VARCHAR(500)    NULL COMMENT '封皮地址（可选）',
  toc              TEXT            NULL COMMENT '目录（可选）',
  description      TEXT            NULL,
  book_type        VARCHAR(10)     NOT NULL DEFAULT 'SINGLE' COMMENT 'SINGLE/SET',
  sale_status      VARCHAR(20)     NOT NULL DEFAULT 'ON_SALE',
  created_at       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (book_id),
  UNIQUE KEY uk_book_isbn (isbn),
  KEY ix_book_title (title(100)),
  KEY ix_book_publisher (publisher_id),
  KEY ix_book_sale_status (sale_status),
  KEY ix_book_publication_date (publication_date),
  CONSTRAINT fk_book_publisher FOREIGN KEY (publisher_id) REFERENCES publisher (publisher_id),
  CONSTRAINT ck_book_price      CHECK (list_price >= 0),
  CONSTRAINT ck_book_page_count CHECK (page_count IS NULL OR page_count > 0),
  CONSTRAINT ck_book_type       CHECK (book_type IN ('SINGLE','SET')),
  CONSTRAINT ck_book_sale_status CHECK (sale_status IN ('ON_SALE','OFF_SALE','PREORDER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='书目/可销售单元';

CREATE TABLE book_author (
  book_id      BIGINT UNSIGNED NOT NULL,
  author_id    BIGINT UNSIGNED NOT NULL,
  author_order TINYINT         NOT NULL COMMENT '作者顺序 1-4',
  PRIMARY KEY (book_id, author_order),
  UNIQUE KEY uk_book_author (book_id, author_id),
  KEY ix_book_author_author (author_id),
  CONSTRAINT fk_book_author_book   FOREIGN KEY (book_id)   REFERENCES book (book_id)     ON DELETE CASCADE,
  CONSTRAINT fk_book_author_author FOREIGN KEY (author_id) REFERENCES author (author_id) ON DELETE CASCADE,
  CONSTRAINT ck_book_author_order  CHECK (author_order BETWEEN 1 AND 4)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='书-作者（有序，最多 4 位）';

CREATE TABLE book_keyword (
  book_id       BIGINT UNSIGNED NOT NULL,
  keyword_id    BIGINT UNSIGNED NOT NULL,
  keyword_order TINYINT         NOT NULL COMMENT '关键字顺序 1-10',
  PRIMARY KEY (book_id, keyword_order),
  UNIQUE KEY uk_book_keyword (book_id, keyword_id),
  KEY ix_book_keyword_keyword (keyword_id),
  CONSTRAINT fk_book_keyword_book    FOREIGN KEY (book_id)    REFERENCES book (book_id)       ON DELETE CASCADE,
  CONSTRAINT fk_book_keyword_keyword FOREIGN KEY (keyword_id) REFERENCES keyword (keyword_id) ON DELETE CASCADE,
  CONSTRAINT ck_book_keyword_order   CHECK (keyword_order BETWEEN 1 AND 10)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='书-关键字（最多 10 个）';

CREATE TABLE book_component (
  set_book_id       BIGINT UNSIGNED NOT NULL COMMENT '套装书目',
  component_no      SMALLINT        NOT NULL COMMENT '分册序号',
  component_title   VARCHAR(200)    NOT NULL,
  component_isbn    VARCHAR(20)     NULL,
  component_book_id BIGINT UNSIGNED NULL COMMENT '分册单独建书目时关联',
  note              VARCHAR(255)    NULL,
  PRIMARY KEY (set_book_id, component_no),
  UNIQUE KEY uk_component_isbn (set_book_id, component_isbn),
  KEY ix_component_book (component_book_id),
  CONSTRAINT fk_component_set       FOREIGN KEY (set_book_id)       REFERENCES book (book_id),
  CONSTRAINT fk_component_book      FOREIGN KEY (component_book_id) REFERENCES book (book_id),
  CONSTRAINT ck_component_no        CHECK (component_no > 0),
  CONSTRAINT ck_component_not_self  CHECK (component_book_id IS NULL OR component_book_id <> set_book_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='套装分册';

-- ---------------------------------------------------------------------
-- 4. 库存
-- ---------------------------------------------------------------------

CREATE TABLE inventory (
  book_id          BIGINT UNSIGNED NOT NULL,
  on_hand_qty      INT             NOT NULL DEFAULT 0 COMMENT '现存量',
  reserved_qty     INT             NOT NULL DEFAULT 0 COMMENT '已预留量',
  available_qty    INT GENERATED ALWAYS AS (on_hand_qty - reserved_qty) VIRTUAL
                   COMMENT '可用量=现存量-预留量',
  safety_stock     INT             NOT NULL DEFAULT 5 COMMENT '安全库存/最低存书量',
  location_code    VARCHAR(50)     NULL COMMENT '库位编码',
  last_stocktake_at DATETIME       NULL,
  updated_at       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  version          INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (book_id),
  KEY ix_inventory_available (available_qty),
  KEY ix_inventory_safety (safety_stock),
  CONSTRAINT fk_inventory_book FOREIGN KEY (book_id) REFERENCES book (book_id),
  CONSTRAINT ck_inventory_on_hand   CHECK (on_hand_qty >= 0),
  CONSTRAINT ck_inventory_reserved  CHECK (reserved_qty >= 0),
  CONSTRAINT ck_inventory_relation  CHECK (reserved_qty <= on_hand_qty),
  CONSTRAINT ck_inventory_safety    CHECK (safety_stock >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='库存（一书一行）';

CREATE TABLE stock_movement (
  movement_id    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  book_id        BIGINT UNSIGNED NOT NULL,
  movement_type  VARCHAR(20)     NOT NULL COMMENT 'RECEIPT/RESERVE/RELEASE/SHIP/ADJUST/RETURN',
  on_hand_delta  INT             NOT NULL,
  reserved_delta INT             NOT NULL,
  on_hand_after  INT             NOT NULL,
  reserved_after INT             NOT NULL,
  reference_type VARCHAR(20)     NULL COMMENT 'ORDER/PO/RECEIPT/SHIPMENT/MANUAL/RETURN',
  reference_id   BIGINT UNSIGNED NULL,
  operator_id    BIGINT UNSIGNED NULL,
  note           VARCHAR(255)    NULL,
  created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (movement_id),
  KEY ix_movement_book (book_id, created_at),
  KEY ix_movement_ref (reference_type, reference_id),
  CONSTRAINT fk_movement_book FOREIGN KEY (book_id) REFERENCES book (book_id),
  CONSTRAINT fk_movement_staff FOREIGN KEY (operator_id) REFERENCES staff (staff_id),
  CONSTRAINT ck_movement_type   CHECK (movement_type IN ('RECEIPT','RESERVE','RELEASE','SHIP','ADJUST','RETURN')),
  CONSTRAINT ck_movement_ref    CHECK (reference_type IS NULL OR reference_type IN ('ORDER','PO','RECEIPT','SHIPMENT','MANUAL','RETURN')),
  CONSTRAINT ck_movement_delta  CHECK (on_hand_delta <> 0 OR reserved_delta <> 0),
  CONSTRAINT ck_movement_after  CHECK (on_hand_after >= 0 AND reserved_after >= 0),
  CONSTRAINT ck_movement_relation CHECK (reserved_after <= on_hand_after)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='库存流水，只增不改';

-- ---------------------------------------------------------------------
-- 5. 供应商供货目录
-- ---------------------------------------------------------------------

CREATE TABLE supplier_book (
  supplier_book_id  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  supplier_id       BIGINT UNSIGNED NOT NULL,
  book_id           BIGINT UNSIGNED NOT NULL,
  supplier_book_code VARCHAR(50)    NULL COMMENT '供应商自己的书号',
  supply_price      DECIMAL(10,2)   NOT NULL COMMENT '供货价',
  lead_time_days    INT             NULL COMMENT '预计交期（天）',
  min_order_qty     INT             NOT NULL DEFAULT 1,
  is_preferred      TINYINT(1)      NOT NULL DEFAULT 0,
  preferred_key     BIGINT GENERATED ALWAYS AS
                    (CASE WHEN is_preferred = 1 THEN book_id END) VIRTUAL
                    COMMENT '生成列：每书最多一个首选供应商',
  status            VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
  updated_at        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (supplier_book_id),
  UNIQUE KEY uk_supplier_book (supplier_id, book_id),
  UNIQUE KEY uk_supplier_book_code (supplier_id, supplier_book_code),
  UNIQUE KEY uk_supplier_book_preferred (preferred_key),
  KEY ix_supplier_book_book (book_id),
  CONSTRAINT fk_supplier_book_supplier FOREIGN KEY (supplier_id) REFERENCES supplier (supplier_id),
  CONSTRAINT fk_supplier_book_book     FOREIGN KEY (book_id)     REFERENCES book (book_id),
  CONSTRAINT ck_supplier_book_price    CHECK (supply_price >= 0),
  CONSTRAINT ck_supplier_book_lead     CHECK (lead_time_days IS NULL OR lead_time_days >= 0),
  CONSTRAINT ck_supplier_book_moq      CHECK (min_order_qty >= 1),
  CONSTRAINT ck_supplier_book_pref     CHECK (is_preferred IN (0,1)),
  CONSTRAINT ck_supplier_book_status   CHECK (status IN ('ACTIVE','INACTIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='供应商供货目录';

-- ---------------------------------------------------------------------
-- 6. 采购
-- ---------------------------------------------------------------------

CREATE TABLE purchase_order (
  po_id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  po_no         VARCHAR(30)     NOT NULL,
  supplier_id   BIGINT UNSIGNED NOT NULL,
  status        VARCHAR(20)     NOT NULL DEFAULT 'DRAFT',
  order_date    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  expected_date DATE            NULL,
  subtotal      DECIMAL(12,2)   NOT NULL DEFAULT 0.00,
  shipping_fee  DECIMAL(12,2)   NOT NULL DEFAULT 0.00,
  total_amount  DECIMAL(12,2) GENERATED ALWAYS AS (subtotal + shipping_fee) VIRTUAL,
  created_by    BIGINT UNSIGNED NOT NULL,
  remark        VARCHAR(255)    NULL,
  created_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (po_id),
  UNIQUE KEY uk_po_no (po_no),
  KEY ix_po_supplier_date (supplier_id, order_date),
  KEY ix_po_status (status),
  CONSTRAINT fk_po_supplier FOREIGN KEY (supplier_id) REFERENCES supplier (supplier_id),
  CONSTRAINT fk_po_staff    FOREIGN KEY (created_by)  REFERENCES staff (staff_id),
  CONSTRAINT ck_po_status   CHECK (status IN ('DRAFT','SUBMITTED','PARTIAL','RECEIVED','CANCELLED')),
  CONSTRAINT ck_po_subtotal CHECK (subtotal >= 0),
  CONSTRAINT ck_po_shipping CHECK (shipping_fee >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='采购单';

CREATE TABLE purchase_order_line (
  po_line_id  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  po_id       BIGINT UNSIGNED NOT NULL,
  line_no     INT             NOT NULL,
  book_id     BIGINT UNSIGNED NOT NULL,
  quantity    INT             NOT NULL,
  received_qty INT            NOT NULL DEFAULT 0,
  unit_cost   DECIMAL(10,2)   NOT NULL,
  line_amount DECIMAL(12,2) GENERATED ALWAYS AS (quantity * unit_cost) VIRTUAL,
  status      VARCHAR(20)     NOT NULL DEFAULT 'OPEN',
  PRIMARY KEY (po_line_id),
  UNIQUE KEY uk_po_line_no (po_id, line_no),
  UNIQUE KEY uk_po_line_book (po_id, book_id),
  KEY ix_po_line_book (book_id),
  CONSTRAINT fk_po_line_po   FOREIGN KEY (po_id)   REFERENCES purchase_order (po_id),
  CONSTRAINT fk_po_line_book FOREIGN KEY (book_id) REFERENCES book (book_id),
  CONSTRAINT ck_po_line_no       CHECK (line_no > 0),
  CONSTRAINT ck_po_line_qty      CHECK (quantity > 0),
  CONSTRAINT ck_po_line_received CHECK (received_qty >= 0 AND received_qty <= quantity),
  CONSTRAINT ck_po_line_cost     CHECK (unit_cost >= 0),
  CONSTRAINT ck_po_line_status   CHECK (status IN ('OPEN','PARTIAL','RECEIVED','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='采购明细';

-- ---------------------------------------------------------------------
-- 7. 销售订单
-- ---------------------------------------------------------------------

CREATE TABLE sales_order (
  order_id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  order_no              VARCHAR(30)     NOT NULL,
  customer_id           BIGINT UNSIGNED NOT NULL,
  order_date            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  status                VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
  subtotal              DECIMAL(12,2)   NOT NULL DEFAULT 0.00 COMMENT '商品原价小计',
  discount_amount       DECIMAL(12,2)   NOT NULL DEFAULT 0.00,
  shipping_fee          DECIMAL(12,2)   NOT NULL DEFAULT 0.00,
  total_amount          DECIMAL(12,2) GENERATED ALWAYS AS
                        (subtotal - discount_amount + shipping_fee) VIRTUAL,
  settled_amount        DECIMAL(12,2)   NOT NULL DEFAULT 0.00,
  payment_status        VARCHAR(20)     NOT NULL DEFAULT 'UNSETTLED',
  credit_level_id       TINYINT         NOT NULL COMMENT '下单时信用等级快照',
  discount_rate         DECIMAL(5,4)    NOT NULL COMMENT '下单时折扣率快照',
  address_id            BIGINT UNSIGNED NULL,
  shipping_recipient    VARCHAR(100)    NOT NULL,
  shipping_phone        VARCHAR(30)     NOT NULL,
  shipping_address      VARCHAR(500)    NOT NULL,
  shipping_postal_code  VARCHAR(20)     NULL,
  customer_remark       VARCHAR(500)    NULL,
  cancel_reason         VARCHAR(255)    NULL,
  completed_at          DATETIME        NULL,
  created_at            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  version               INT             NOT NULL DEFAULT 0,
  PRIMARY KEY (order_id),
  UNIQUE KEY uk_order_no (order_no),
  KEY ix_order_customer_date (customer_id, order_date),
  KEY ix_order_status (status),
  KEY ix_order_date (order_date),
  CONSTRAINT fk_order_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
  CONSTRAINT fk_order_credit   FOREIGN KEY (credit_level_id) REFERENCES credit_level (credit_level_id),
  CONSTRAINT fk_order_address  FOREIGN KEY (address_id) REFERENCES customer_address (address_id)
      ON DELETE SET NULL,
  CONSTRAINT ck_order_status    CHECK (status IN ('PENDING','PROCESSING','PARTIALLY_SHIPPED','SHIPPED','COMPLETED','CANCELLED')),
  CONSTRAINT ck_order_payment   CHECK (payment_status IN ('UNSETTLED','PARTIAL','SETTLED')),
  CONSTRAINT ck_order_subtotal  CHECK (subtotal >= 0),
  CONSTRAINT ck_order_discount  CHECK (discount_amount >= 0 AND discount_amount <= subtotal),
  CONSTRAINT ck_order_shipping  CHECK (shipping_fee >= 0),
  CONSTRAINT ck_order_settled   CHECK (settled_amount >= 0 AND settled_amount <= total_amount),
  CONSTRAINT ck_order_rate      CHECK (discount_rate > 0 AND discount_rate <= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='销售订单头';

CREATE TABLE order_line (
  order_line_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  order_id      BIGINT UNSIGNED NOT NULL,
  line_no       INT             NOT NULL,
  book_id       BIGINT UNSIGNED NOT NULL,
  quantity      INT             NOT NULL,
  unit_price    DECIMAL(10,2)   NOT NULL COMMENT '下单时定价快照',
  discount_rate DECIMAL(5,4)    NOT NULL COMMENT '下单时折扣率快照',
  line_amount   DECIMAL(12,2) GENERATED ALWAYS AS
                (ROUND(quantity * unit_price * discount_rate, 2)) VIRTUAL,
  reserved_qty  INT             NOT NULL DEFAULT 0,
  shipped_qty   INT             NOT NULL DEFAULT 0,
  line_status   VARCHAR(20)     NOT NULL DEFAULT 'BACKORDER',
  PRIMARY KEY (order_line_id),
  UNIQUE KEY uk_order_line_no (order_id, line_no),
  UNIQUE KEY uk_order_line_book (order_id, book_id),
  KEY ix_order_line_book (book_id),
  KEY ix_order_line_status (line_status),
  CONSTRAINT fk_order_line_order FOREIGN KEY (order_id) REFERENCES sales_order (order_id),
  CONSTRAINT fk_order_line_book  FOREIGN KEY (book_id)  REFERENCES book (book_id),
  CONSTRAINT ck_order_line_no       CHECK (line_no > 0),
  CONSTRAINT ck_order_line_qty      CHECK (quantity > 0),
  CONSTRAINT ck_order_line_price    CHECK (unit_price >= 0),
  CONSTRAINT ck_order_line_rate     CHECK (discount_rate > 0 AND discount_rate <= 1),
  CONSTRAINT ck_order_line_reserved CHECK (reserved_qty >= 0 AND reserved_qty <= quantity),
  CONSTRAINT ck_order_line_shipped  CHECK (shipped_qty >= 0 AND shipped_qty <= reserved_qty),
  CONSTRAINT ck_order_line_status   CHECK (line_status IN ('BACKORDER','PARTIALLY_RESERVED','RESERVED','PARTIAL_SHIPPED','SHIPPED','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='订单明细';

-- ---------------------------------------------------------------------
-- 8. 缺书
-- ---------------------------------------------------------------------

CREATE TABLE shortage_request (
  shortage_id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  book_id                BIGINT UNSIGNED NOT NULL,
  quantity               INT             NOT NULL COMMENT '建议采购/待满足数量',
  source                 VARCHAR(20)     NOT NULL COMMENT 'DIRECT/AUTO_LOW_STOCK/CUSTOMER_ORDER',
  status                 VARCHAR(20)     NOT NULL DEFAULT 'OPEN',
  registered_at          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  resolved_at            DATETIME        NULL,
  purchase_order_line_id BIGINT UNSIGNED NULL,
  remark                 VARCHAR(255)    NULL,
  active_book_key        BIGINT UNSIGNED GENERATED ALWAYS AS
                         (CASE WHEN status IN ('OPEN','ORDERED') THEN book_id END) VIRTUAL
                         COMMENT '生成列：活动缺书按书目唯一',
  PRIMARY KEY (shortage_id),
  UNIQUE KEY uk_shortage_active_book (active_book_key),
  KEY ix_shortage_status_book (status, book_id),
  KEY ix_shortage_po_line (purchase_order_line_id),
  CONSTRAINT fk_shortage_book FOREIGN KEY (book_id) REFERENCES book (book_id),
  CONSTRAINT fk_shortage_po_line FOREIGN KEY (purchase_order_line_id)
      REFERENCES purchase_order_line (po_line_id) ON DELETE SET NULL,
  CONSTRAINT ck_shortage_qty    CHECK (quantity > 0),
  CONSTRAINT ck_shortage_source CHECK (source IN ('DIRECT','AUTO_LOW_STOCK','CUSTOMER_ORDER')),
  CONSTRAINT ck_shortage_status CHECK (status IN ('OPEN','ORDERED','RECEIVED','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='缺书主记录';

CREATE TABLE shortage_subscription (
  subscription_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  shortage_id     BIGINT UNSIGNED NOT NULL,
  customer_id     BIGINT UNSIGNED NULL,
  order_id        BIGINT UNSIGNED NULL,
  quantity        INT             NOT NULL,
  status          VARCHAR(20)     NOT NULL DEFAULT 'WAITING',
  subscription_key VARCHAR(80) GENERATED ALWAYS AS
                   (CASE WHEN order_id IS NOT NULL THEN CONCAT('O:', order_id)
                         WHEN customer_id IS NOT NULL THEN CONCAT('C:', customer_id)
                    END) VIRTUAL COMMENT '生成列：同缺书下订单/客户唯一',
  notified_at     DATETIME        NULL,
  created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (subscription_id),
  UNIQUE KEY uk_subscription (shortage_id, subscription_key),
  KEY ix_subscription_customer (customer_id),
  KEY ix_subscription_order (order_id),
  CONSTRAINT fk_subscription_shortage FOREIGN KEY (shortage_id) REFERENCES shortage_request (shortage_id) ON DELETE CASCADE,
  CONSTRAINT fk_subscription_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
  CONSTRAINT fk_subscription_order    FOREIGN KEY (order_id)    REFERENCES sales_order (order_id),
  CONSTRAINT ck_subscription_qty    CHECK (quantity > 0),
  CONSTRAINT ck_subscription_status CHECK (status IN ('WAITING','NOTIFIED','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='缺书订阅（哪些客户/订单在等书）';

-- ---------------------------------------------------------------------
-- 9. 到货
-- ---------------------------------------------------------------------

CREATE TABLE goods_receipt (
  receipt_id  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  receipt_no  VARCHAR(30)     NOT NULL,
  po_id       BIGINT UNSIGNED NOT NULL,
  supplier_id BIGINT UNSIGNED NOT NULL COMMENT '供应商快照，须与采购单一致',
  received_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  received_by BIGINT UNSIGNED NOT NULL,
  invoice_no  VARCHAR(50)     NULL,
  status      VARCHAR(20)     NOT NULL DEFAULT 'POSTED',
  remark      VARCHAR(255)    NULL,
  PRIMARY KEY (receipt_id),
  UNIQUE KEY uk_receipt_no (receipt_no),
  KEY ix_receipt_po (po_id),
  KEY ix_receipt_time (received_at),
  CONSTRAINT fk_receipt_po       FOREIGN KEY (po_id)       REFERENCES purchase_order (po_id),
  CONSTRAINT fk_receipt_supplier FOREIGN KEY (supplier_id) REFERENCES supplier (supplier_id),
  CONSTRAINT fk_receipt_staff    FOREIGN KEY (received_by) REFERENCES staff (staff_id),
  CONSTRAINT ck_receipt_status   CHECK (status IN ('POSTED','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='到货单';

CREATE TABLE goods_receipt_line (
  receipt_line_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  receipt_id      BIGINT UNSIGNED NOT NULL,
  po_line_id      BIGINT UNSIGNED NOT NULL,
  book_id         BIGINT UNSIGNED NOT NULL,
  quantity        INT             NOT NULL,
  unit_cost       DECIMAL(10,2)   NOT NULL,
  line_amount     DECIMAL(12,2) GENERATED ALWAYS AS (quantity * unit_cost) VIRTUAL,
  PRIMARY KEY (receipt_line_id),
  UNIQUE KEY uk_receipt_line (receipt_id, po_line_id),
  KEY ix_receipt_line_book (book_id),
  CONSTRAINT fk_receipt_line_receipt FOREIGN KEY (receipt_id) REFERENCES goods_receipt (receipt_id),
  CONSTRAINT fk_receipt_line_po_line FOREIGN KEY (po_line_id) REFERENCES purchase_order_line (po_line_id),
  CONSTRAINT fk_receipt_line_book    FOREIGN KEY (book_id)    REFERENCES book (book_id),
  CONSTRAINT ck_receipt_line_qty  CHECK (quantity > 0),
  CONSTRAINT ck_receipt_line_cost CHECK (unit_cost >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='到货明细';

-- ---------------------------------------------------------------------
-- 10. 发货
-- ---------------------------------------------------------------------

CREATE TABLE shipment (
  shipment_id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  shipment_no         VARCHAR(30)     NOT NULL,
  order_id            BIGINT UNSIGNED NOT NULL,
  shipment_date       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  carrier             VARCHAR(50)     NOT NULL,
  tracking_no         VARCHAR(50)     NULL,
  status              VARCHAR(20)     NOT NULL DEFAULT 'PREPARED',
  amount_charged      DECIMAL(12,2)   NOT NULL DEFAULT 0.00,
  shipping_fee_charged DECIMAL(12,2)  NOT NULL DEFAULT 0.00,
  operator_id         BIGINT UNSIGNED NOT NULL,
  remark              VARCHAR(255)    NULL,
  created_at          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (shipment_id),
  UNIQUE KEY uk_shipment_no (shipment_no),
  KEY ix_shipment_order (order_id, shipment_date),
  KEY ix_shipment_tracking (tracking_no),
  CONSTRAINT fk_shipment_order FOREIGN KEY (order_id) REFERENCES sales_order (order_id),
  CONSTRAINT fk_shipment_staff FOREIGN KEY (operator_id) REFERENCES staff (staff_id),
  CONSTRAINT ck_shipment_status CHECK (status IN ('PREPARED','SHIPPED','DELIVERED','FAILED')),
  CONSTRAINT ck_shipment_amount CHECK (amount_charged >= 0),
  CONSTRAINT ck_shipment_fee    CHECK (shipping_fee_charged >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='发货单';

CREATE TABLE shipment_line (
  shipment_line_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  shipment_id      BIGINT UNSIGNED NOT NULL,
  order_line_id    BIGINT UNSIGNED NOT NULL,
  quantity         INT             NOT NULL,
  unit_price       DECIMAL(10,2)   NOT NULL,
  discount_rate    DECIMAL(5,4)    NOT NULL,
  amount           DECIMAL(12,2) GENERATED ALWAYS AS
                   (ROUND(quantity * unit_price * discount_rate, 2)) VIRTUAL,
  PRIMARY KEY (shipment_line_id),
  UNIQUE KEY uk_shipment_line (shipment_id, order_line_id),
  KEY ix_shipment_line_order_line (order_line_id),
  CONSTRAINT fk_shipment_line_shipment FOREIGN KEY (shipment_id) REFERENCES shipment (shipment_id),
  CONSTRAINT fk_shipment_line_order_line FOREIGN KEY (order_line_id) REFERENCES order_line (order_line_id),
  CONSTRAINT ck_shipment_line_qty  CHECK (quantity > 0),
  CONSTRAINT ck_shipment_line_price CHECK (unit_price >= 0),
  CONSTRAINT ck_shipment_line_rate CHECK (discount_rate > 0 AND discount_rate <= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='发货明细';

-- ---------------------------------------------------------------------
-- 11. 资金
-- ---------------------------------------------------------------------

CREATE TABLE payment (
  payment_id      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  payment_no      VARCHAR(30)     NOT NULL,
  customer_id     BIGINT UNSIGNED NOT NULL,
  order_id        BIGINT UNSIGNED NULL COMMENT '为空表示普通充值',
  amount          DECIMAL(12,2)   NOT NULL,
  method          VARCHAR(20)     NOT NULL,
  external_txn_no VARCHAR(64)     NULL COMMENT '外部支付流水号，幂等键',
  status          VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
  paid_at         DATETIME        NULL,
  operator_id     BIGINT UNSIGNED NULL,
  remark          VARCHAR(255)    NULL,
  created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (payment_id),
  UNIQUE KEY uk_payment_no (payment_no),
  UNIQUE KEY uk_payment_external (external_txn_no),
  KEY ix_payment_customer (customer_id, created_at),
  KEY ix_payment_order (order_id),
  CONSTRAINT fk_payment_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
  CONSTRAINT fk_payment_order    FOREIGN KEY (order_id)    REFERENCES sales_order (order_id),
  CONSTRAINT fk_payment_staff    FOREIGN KEY (operator_id) REFERENCES staff (staff_id),
  CONSTRAINT ck_payment_amount  CHECK (amount > 0),
  CONSTRAINT ck_payment_method  CHECK (method IN ('ALIPAY','WECHAT','BANK','CASH')),
  CONSTRAINT ck_payment_status  CHECK (status IN ('PENDING','SUCCESS','FAILED','REFUNDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='支付/充值';

CREATE TABLE account_transaction (
  txn_id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  customer_id     BIGINT UNSIGNED NOT NULL,
  txn_type        VARCHAR(20)     NOT NULL,
  amount          DECIMAL(12,2)   NOT NULL COMMENT '有符号金额，正入账负出账',
  balance_before  DECIMAL(12,2)   NOT NULL,
  balance_after   DECIMAL(12,2)   NOT NULL,
  currency        CHAR(3)         NOT NULL DEFAULT 'CNY',
  payment_id      BIGINT UNSIGNED NULL,
  order_id        BIGINT UNSIGNED NULL,
  shipment_id     BIGINT UNSIGNED NULL,
  operator_id     BIGINT UNSIGNED NULL,
  idempotency_key VARCHAR(64)     NULL COMMENT '幂等键',
  memo            VARCHAR(255)    NULL,
  created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (txn_id),
  UNIQUE KEY uk_txn_idempotency (idempotency_key),
  KEY ix_txn_customer (customer_id, created_at),
  KEY ix_txn_order (order_id),
  KEY ix_txn_shipment (shipment_id),
  CONSTRAINT fk_txn_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
  CONSTRAINT fk_txn_payment  FOREIGN KEY (payment_id)  REFERENCES payment (payment_id),
  CONSTRAINT fk_txn_order    FOREIGN KEY (order_id)    REFERENCES sales_order (order_id),
  CONSTRAINT fk_txn_shipment FOREIGN KEY (shipment_id) REFERENCES shipment (shipment_id),
  CONSTRAINT fk_txn_staff    FOREIGN KEY (operator_id) REFERENCES staff (staff_id),
  CONSTRAINT ck_txn_type    CHECK (txn_type IN ('DEPOSIT','ORDER_SETTLE','REFUND','ADJUST')),
  CONSTRAINT ck_txn_amount  CHECK (amount <> 0),
  CONSTRAINT ck_txn_balance CHECK (balance_after = balance_before + amount),
  CONSTRAINT ck_txn_currency CHECK (currency = 'CNY')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='账户流水，余额变化的唯一入口';

-- ---------------------------------------------------------------------
-- 12. 支撑表
-- ---------------------------------------------------------------------

CREATE TABLE order_status_log (
  log_id     BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  order_id   BIGINT UNSIGNED NOT NULL,
  old_status VARCHAR(20)     NULL,
  new_status VARCHAR(20)     NOT NULL,
  changed_by BIGINT UNSIGNED NULL,
  changed_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  remark     VARCHAR(255)    NULL,
  PRIMARY KEY (log_id),
  KEY ix_status_log_order (order_id, changed_at),
  CONSTRAINT fk_status_log_order FOREIGN KEY (order_id) REFERENCES sales_order (order_id),
  CONSTRAINT fk_status_log_staff FOREIGN KEY (changed_by) REFERENCES staff (staff_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='订单状态日志';

CREATE TABLE notification (
  notification_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  customer_id     BIGINT UNSIGNED NULL,
  type            VARCHAR(30)     NOT NULL,
  channel         VARCHAR(20)     NOT NULL DEFAULT 'EMAIL',
  recipient       VARCHAR(254)    NOT NULL,
  subject         VARCHAR(200)    NULL,
  content         TEXT            NOT NULL,
  related_type    VARCHAR(20)     NULL,
  related_id      BIGINT UNSIGNED NULL,
  status          VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
  retry_count     INT             NOT NULL DEFAULT 0,
  error_msg       VARCHAR(500)    NULL,
  created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  sent_at         DATETIME        NULL,
  PRIMARY KEY (notification_id),
  KEY ix_notification_status (status, created_at),
  KEY ix_notification_customer (customer_id),
  CONSTRAINT fk_notification_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id)
      ON DELETE SET NULL,
  CONSTRAINT ck_notification_type CHECK (type IN ('SHORTAGE_ARRIVAL','ORDER_CONFIRMED','ORDER_SHIPPED','PAYMENT_RECEIVED','CREDIT_CHANGED')),
  CONSTRAINT ck_notification_channel CHECK (channel IN ('EMAIL','SMS','INBOX')),
  CONSTRAINT ck_notification_status CHECK (status IN ('PENDING','SENT','FAILED','CANCELLED')),
  CONSTRAINT ck_notification_retry CHECK (retry_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='通知发件箱';

-- =====================================================================
-- 建表完成：30 张表
-- =====================================================================
SELECT COUNT(*) AS table_count
FROM information_schema.tables
WHERE table_schema = 'bookstore' AND table_type = 'BASE TABLE';
