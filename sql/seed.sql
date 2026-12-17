-- =====================================================================
-- 网上书店管理系统  初始化数据 (seed.sql)
-- 说明：
--   * 使用显式主键，保证测试可复现；
--   * 信用等级严格按设计报告附录 A；
--   * 客户初始余额直接写入（演示数据，生产环境应通过充值流水形成）；
--   * 执行顺序：schema → views → triggers → procedures → seed → tests
-- =====================================================================

USE bookstore;
SET NAMES utf8mb4;

SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE account_transaction;
TRUNCATE TABLE stock_movement;
TRUNCATE TABLE notification;
TRUNCATE TABLE order_status_log;
TRUNCATE TABLE credit_change_log;
TRUNCATE TABLE goods_receipt_line;
TRUNCATE TABLE goods_receipt;
TRUNCATE TABLE shipment_line;
TRUNCATE TABLE shipment;
TRUNCATE TABLE payment;
TRUNCATE TABLE order_line;
TRUNCATE TABLE sales_order;
TRUNCATE TABLE shortage_subscription;
TRUNCATE TABLE shortage_request;
TRUNCATE TABLE purchase_order_line;
TRUNCATE TABLE purchase_order;
TRUNCATE TABLE customer_address;
TRUNCATE TABLE customer;
TRUNCATE TABLE inventory;
TRUNCATE TABLE book_component;
TRUNCATE TABLE book_keyword;
TRUNCATE TABLE book_author;
TRUNCATE TABLE book;
TRUNCATE TABLE supplier_book;
TRUNCATE TABLE supplier;
TRUNCATE TABLE keyword;
TRUNCATE TABLE author;
TRUNCATE TABLE publisher;
TRUNCATE TABLE staff;
TRUNCATE TABLE credit_level;
SET FOREIGN_KEY_CHECKS = 1;

-- ---------------------------------------------------------------------
-- 信用等级（附录 A）
-- ---------------------------------------------------------------------
INSERT INTO credit_level (credit_level_id, level_name, discount_rate, allow_deferred, overdraft_limit, description) VALUES
(1, '一级', 0.9000, 0, 0.00,    '新客户，无账期'),
(2, '二级', 0.8500, 0, 0.00,    '普通会员，无账期'),
(3, '三级', 0.8500, 1, 500.00,  '银卡会员，可透支 500'),
(4, '四级', 0.8000, 1, 2000.00, '金卡会员，可透支 2000'),
(5, '五级', 0.7500, 1, NULL,    '钻石会员，透支无上限');

-- ---------------------------------------------------------------------
-- 出版社
-- ---------------------------------------------------------------------
INSERT INTO publisher (publisher_id, name, contact_name, phone, email, address, website) VALUES
(1, '机械工业出版社', '王编辑', '010-88361066', 'editor@cmpbook.com', '北京市西城区百万庄大街22号', 'http://www.cmpbook.com'),
(2, '人民邮电出版社', '李编辑', '010-81055256', 'service@ptpress.com.cn', '北京市丰台区成寿寺路11号', 'https://www.ptpress.com.cn'),
(3, '电子工业出版社', '赵编辑', '010-88254888', 'info@phei.com.cn', '北京市海淀区万寿路173信箱', 'https://www.phei.com.cn'),
(4, '清华大学出版社', '钱编辑', '010-62770175', 'tup@tsinghua.edu.cn', '北京市海淀区清华大学学研大厦', 'http://www.tup.com.cn'),
(5, '高等教育出版社', '孙编辑', '010-58581118', 'hep@hep.com.cn', '北京市西城区德外大街4号', 'https://www.hep.com.cn');

-- ---------------------------------------------------------------------
-- 作者
-- ---------------------------------------------------------------------
INSERT INTO author (author_id, name, nationality, birth_year, bio) VALUES
(1,  'Abraham Silberschatz', '美国', 1947, '数据库系统概念作者'),
(2,  'Henry F. Korth',       '美国', 1954, '数据库系统概念作者'),
(3,  'S. Sudarshan',        '印度', 1961, '数据库系统概念作者'),
(4,  'Thomas H. Cormen',    '美国', 1956, '算法导论作者'),
(5,  'Charles E. Leiserson','美国', 1953, '算法导论作者'),
(6,  'Ronald L. Rivest',    '美国', 1947, '算法导论作者'),
(7,  'Clifford Stein',      '美国', 1965, '算法导论作者'),
(8,  'Randal E. Bryant',    '美国', 1952, '深入理解计算机系统作者'),
(9,  'David R. O''Hallaron','美国', 1960, '深入理解计算机系统作者'),
(10, '姜承尧',              '中国', 1980, 'MySQL 技术专家');

-- ---------------------------------------------------------------------
-- 关键字（20 个）
-- ---------------------------------------------------------------------
INSERT INTO keyword (keyword_id, keyword) VALUES
(1,'数据库'),(2,'计算机科学'),(3,'算法'),(4,'操作系统'),(5,'计算机网络'),
(6,'软件工程'),(7,'编译原理'),(8,'人工智能'),(9,'Python'),(10,'MySQL'),
(11,'大数据'),(12,'数学'),(13,'概率论'),(14,'线性代数'),(15,'数据结构'),
(16,'分布式系统'),(17,'机器学习'),(18,'Web 开发'),(19,'网络安全'),(20,'经典教材');

-- ---------------------------------------------------------------------
-- 员工
-- ---------------------------------------------------------------------
INSERT INTO staff (staff_id, username, password_hash, real_name, role_code, email, phone, status) VALUES
(1, 'admin',     'argon2id-demo-admin',     '系统管理员', 'ADMIN',     'admin@bookstore.local', '13800000001', 'ACTIVE'),
(2, 'sales01',   'argon2id-demo-sales',     '张销售',     'SALES',     'sales@bookstore.local', '13800000002', 'ACTIVE'),
(3, 'buyer01',   'argon2id-demo-buyer',     '李采购',     'PURCHASER', 'buyer@bookstore.local', '13800000003', 'ACTIVE'),
(4, 'wh01',      'argon2id-demo-warehouse', '王库管',     'WAREHOUSE', 'wh@bookstore.local',    '13800000004', 'ACTIVE'),
(5, 'ship01',    'argon2id-demo-shipper',   '赵发货',     'SHIPPER',   'ship@bookstore.local',  '13800000005', 'ACTIVE');

-- ---------------------------------------------------------------------
-- 供应商
-- ---------------------------------------------------------------------
INSERT INTO supplier (supplier_id, supplier_code, name, contact_name, phone, email, address, tax_no, status, rating) VALUES
(1, 'SUP001', '北方图书发行有限公司', '陈经理', '010-64001111', 'chen@northbook.com', '北京市朝阳区图书批发市场A区', '91110105MA001X1', 'ACTIVE', 4.5),
(2, 'SUP002', '华东教材供应中心',     '刘经理', '021-65002222', 'liu@eastbook.com',  '上海市普陀区教材仓储中心',   '91310107MA002X2', 'ACTIVE', 4.2),
(3, 'SUP003', '中科技术图书专营店',   '周经理', '020-38003333', 'zhou@techbook.com', '广州市天河区科技书店路8号',  '91440101MA003X3', 'ACTIVE', 4.8);

-- ---------------------------------------------------------------------
-- 客户（1 级 / 3 级 / 5 级用于信用测试）
-- ---------------------------------------------------------------------
INSERT INTO customer (customer_id, login_id, password_hash, name, email, phone, credit_level_id, balance, total_spent, status) VALUES
(1, 'demo',    'argon2id-demo-1', '演示客户',    'demo@example.com',   '13900000001', 2, 0.00, 0.00, 'ACTIVE'),
(2, 'c_t04',   'argon2id-demo-2', '一级客户',    'c04@example.com',    '13900000002', 1, 0.00, 0.00, 'ACTIVE'),
(3, 'c_t05',   'argon2id-demo-3', '三级客户',    'c05@example.com',    '13900000003', 3, 0.00, 0.00, 'ACTIVE'),
(4, 'c_t06',   'argon2id-demo-4', '五级客户',    'c06@example.com',    '13900000004', 5, 0.00, 0.00, 'ACTIVE'),
(5, 'c_t08a',  'argon2id-demo-5', '缺书客户甲',  'c08a@example.com',   '13900000005', 2, 0.00, 0.00, 'ACTIVE'),
(6, 'c_t08b',  'argon2id-demo-6', '缺书客户乙',  'c08b@example.com',   '13900000006', 2, 0.00, 0.00, 'ACTIVE'),
(7, 'c_t09',   'argon2id-demo-7', '分批发货客户','c09@example.com',    '13900000007', 2, 0.00, 0.00, 'ACTIVE'),
(8, 'c_t10',   'argon2id-demo-8', '取消订单客户','c10@example.com',    '13900000008', 2, 0.00, 0.00, 'ACTIVE'),
(9, 'c_t11',   'argon2id-demo-9', '历史订单客户','c11@example.com',    '13900000009', 2, 0.00, 0.00, 'ACTIVE');

INSERT INTO customer_address (address_id, customer_id, recipient, phone, province, city, district, detail, postal_code, is_default) VALUES
(1, 1, '演示客户',   '13900000001', '湖北省', '武汉市', '洪山区', '珞喻路1037号 东九楼101', '430074', 1),
(2, 2, '一级客户',   '13900000002', '湖北省', '武汉市', '洪山区', '珞喻路1037号 东九楼102', '430074', 1),
(3, 3, '三级客户',   '13900000003', '湖北省', '武汉市', '洪山区', '珞喻路1037号 东九楼103', '430074', 1),
(4, 4, '五级客户',   '13900000004', '湖北省', '武汉市', '洪山区', '珞喻路1037号 东九楼104', '430074', 1),
(5, 5, '缺书客户甲', '13900000005', '湖北省', '武汉市', '洪山区', '珞喻路1037号 东九楼105', '430074', 1),
(6, 6, '缺书客户乙', '13900000006', '湖北省', '武汉市', '洪山区', '珞喻路1037号 东九楼106', '430074', 1),
(7, 7, '分批发货客户','13900000007','湖北省', '武汉市', '洪山区', '珞喻路1037号 东九楼107', '430074', 1),
(8, 8, '取消订单客户','13900000008','湖北省', '武汉市', '洪山区', '珞喻路1037号 东九楼108', '430074', 1),
(9, 9, '历史订单客户','13900000009','湖北省', '武汉市', '洪山区', '珞喻路1037号 东九楼109', '430074', 1);

-- ---------------------------------------------------------------------
-- 期初余额：通过 DEPOSIT 流水形成（余额只能由账户流水维护，保证
-- customer.balance = SUM(account_transaction.amount) 恒成立）
-- ---------------------------------------------------------------------
INSERT INTO account_transaction (customer_id, txn_type, amount, currency, operator_id,
                                 idempotency_key, memo) VALUES
(1, 'DEPOSIT', 2000.00, 'CNY', 1, 'SEED-OPEN-1', '期初余额'),
(2, 'DEPOSIT',  100.00, 'CNY', 1, 'SEED-OPEN-2', '期初余额'),
(7, 'DEPOSIT', 5000.00, 'CNY', 1, 'SEED-OPEN-7', '期初余额'),
(8, 'DEPOSIT', 5000.00, 'CNY', 1, 'SEED-OPEN-8', '期初余额'),
(9, 'DEPOSIT', 5000.00, 'CNY', 1, 'SEED-OPEN-9', '期初余额');

-- ---------------------------------------------------------------------
-- 图书（20 本常用 + 3 本测试专用价格）
-- ---------------------------------------------------------------------
INSERT INTO book (book_id, isbn, title, subtitle, publisher_id, list_price, publication_date, edition, language, page_count, book_type, sale_status, description) VALUES
(1,  '9787111608001', '数据库系统概念', 'Database System Concepts', 1, 198.00, '2021-03-01', 7, '中文', 1120, 'SINGLE', 'ON_SALE', '数据库系统经典教材'),
(2,  '9787111608002', '算法导论', 'Introduction to Algorithms', 2, 188.00, '2022-01-01', 4, '中文', 1050, 'SINGLE', 'ON_SALE', '算法领域权威教材'),
(3,  '9787111608003', 'MySQL 8.0 权威指南', NULL, 1, 149.00, '2023-05-01', 1, '中文', 620, 'SINGLE', 'ON_SALE', 'MySQL 8.0 实战指南'),
(4,  '9787111608004', '深入理解计算机系统', NULL, 3, 139.00, '2020-09-01', 3, '中文', 760, 'SINGLE', 'ON_SALE', 'CSAPP 经典'),
(5,  '9787111608005', '计算机网络', NULL, 2, 89.00,  '2021-08-01', 5, '中文', 540, 'SINGLE', 'ON_SALE', '自顶向下方法配套'),
(6,  '9787111608006', '数据结构与算法分析', NULL, 1, 79.00,  '2019-06-01', 2, '中文', 480, 'SINGLE', 'ON_SALE', 'C 语言描述'),
(7,  '9787111608007', '操作系统导论', 'Operating Systems: Three Easy Pieces', 3, 99.00, '2022-11-01', 1, '中文', 620, 'SINGLE', 'ON_SALE', 'OSTEP 中文版'),
(8,  '9787111608008', '数据库系统实现', NULL, 1, 69.00,  '2018-04-01', 2, '中文', 430, 'SINGLE', 'ON_SALE', '数据库内核实现'),
(9,  '9787111608009', '计算机科学经典四册', '套装', 4, 599.00, '2023-09-01', 1, '中文', 3200, 'SET', 'ON_SALE', '四本经典套装'),
(10, '9787111608010', '现代操作系统', NULL, 3, 109.00, '2021-12-01', 4, '中文', 580, 'SINGLE', 'ON_SALE', 'Tanenbaum 经典'),
(11, '9787111608011', '编译原理', NULL, 2, 128.00, '2020-07-01', 2, '中文', 720, 'SINGLE', 'ON_SALE', '龙书'),
(12, '9787111608012', '人工智能：现代方法', NULL, 4, 168.00, '2023-01-01', 4, '中文', 1100, 'SINGLE', 'ON_SALE', 'AI 经典教材'),
(13, '9787111608013', '软件工程', NULL, 5, 78.00,  '2019-03-01', 3, '中文', 520, 'SINGLE', 'ON_SALE', '工程化方法'),
(14, '9787111608014', '离散数学', NULL, 5, 59.00,  '2018-09-01', 2, '中文', 400, 'SINGLE', 'ON_SALE', '计算机数学基础'),
(15, '9787111608015', '概率论与数理统计', NULL, 2, 45.00,  '2017-08-01', 4, '中文', 360, 'SINGLE', 'ON_SALE', '公共数学课教材'),
(16, '9787111608016', '线性代数', NULL, 5, 39.00,  '2016-06-01', 5, '中文', 280, 'SINGLE', 'ON_SALE', '公共数学课教材'),
(17, '9787111608017', 'Python 编程：从入门到实践', NULL, 4, 89.00, '2022-06-01', 3, '中文', 460, 'SINGLE', 'ON_SALE', 'Python 入门经典'),
(18, '9787111608018', '深入理解 MySQL', NULL, 1, 128.00, '2021-10-01', 1, '中文', 560, 'SINGLE', 'ON_SALE', 'InnoDB 内核'),
(19, '9787111608019', '大数据技术原理与应用', NULL, 3, 99.00, '2023-02-01', 3, '中文', 500, 'SINGLE', 'ON_SALE', '大数据课程教材'),
(20, '9787111608020', '计算机网络：自顶向下方法', NULL, 2, 89.00, '2020-01-01', 7, '中文', 600, 'SINGLE', 'ON_SALE', '网络经典教材'),
-- 测试专用价格书（T04/T05/T06 精确构造结算金额）
(21, '9787111608021', '价格测试书 200', NULL, 1, 200.00,    '2024-01-01', 1, '中文', 100, 'SINGLE', 'ON_SALE', 'T04 用'),
(22, '9787111608022', '价格测试书 588.24', NULL, 1, 588.24, '2024-01-01', 1, '中文', 100, 'SINGLE', 'ON_SALE', 'T05 用'),
(23, '9787111608023', '价格测试书 13333.33', NULL, 1, 13333.33,'2024-01-01', 1, '中文', 100, 'SINGLE', 'ON_SALE', 'T06 用');

-- 作者关联（书 2 有 4 位作者，用于 T01 插入第 5 位）
INSERT INTO book_author (book_id, author_id, author_order) VALUES
(1, 1, 1), (1, 2, 2), (1, 3, 3),
(2, 4, 1), (2, 5, 2), (2, 6, 3), (2, 7, 4),
(3, 10, 1),
(4, 8, 1), (4, 9, 2),
(5, 1, 1), (6, 4, 1), (7, 7, 1), (8, 1, 1), (8, 2, 2);

-- 关键字关联（书 1 有 10 个关键字，用于 T02 插入第 11 个）
INSERT INTO book_keyword (book_id, keyword_id, keyword_order) VALUES
(1, 1, 1), (1, 2, 2), (1, 3, 3), (1, 5, 4), (1, 6, 5),
(1, 10, 6), (1, 15, 7), (1, 16, 8), (1, 19, 9), (1, 20, 10),
(2, 2, 1), (2, 3, 2), (2, 15, 3),
(3, 1, 1), (3, 10, 2),
(4, 2, 1), (4, 4, 2),
(9, 2, 1), (9, 20, 2);

-- ---------------------------------------------------------------------
-- 供应商供货目录
-- ---------------------------------------------------------------------
INSERT INTO supplier_book (supplier_id, book_id, supplier_book_code, supply_price, lead_time_days, min_order_qty, is_preferred, status) VALUES
(1,  1, 'SB-0001', 128.00, 5, 1, 1, 'ACTIVE'),
(1,  2, 'SB-0002', 120.00, 5, 1, 1, 'ACTIVE'),
(1,  3, 'SB-0003',  96.00, 3, 1, 1, 'ACTIVE'),
(1,  4, 'SB-0004',  90.00, 5, 1, 1, 'ACTIVE'),
(2,  5, 'SB-0005',  58.00, 4, 1, 1, 'ACTIVE'),
(2,  6, 'SB-0006',  50.00, 4, 1, 1, 'ACTIVE'),
(3,  7, 'SB-0007',  62.00, 6, 1, 1, 'ACTIVE'),
(3,  8, 'SB-0008',  44.00, 6, 1, 1, 'ACTIVE'),
(3,  9, 'SB-0009', 380.00, 7, 1, 1, 'ACTIVE'),
(2, 10, 'SB-0010',  70.00, 4, 1, 1, 'ACTIVE'),
(2, 11, 'SB-0011',  82.00, 4, 1, 1, 'ACTIVE'),
(3, 12, 'SB-0012', 105.00, 6, 1, 1, 'ACTIVE'),
(3, 13, 'SB-0013',  48.00, 6, 1, 1, 'ACTIVE'),
(1, 14, 'SB-0014',  38.00, 5, 1, 1, 'ACTIVE'),
(2, 15, 'SB-0015',  28.00, 4, 1, 1, 'ACTIVE'),
(1, 16, 'SB-0016',  24.00, 5, 1, 1, 'ACTIVE'),
(3, 17, 'SB-0017',  56.00, 6, 1, 1, 'ACTIVE'),
(1, 18, 'SB-0018',  82.00, 5, 1, 1, 'ACTIVE'),
(3, 19, 'SB-0019',  62.00, 6, 1, 1, 'ACTIVE'),
(2, 20, 'SB-0020',  58.00, 4, 1, 1, 'ACTIVE'),
(1, 21, 'SB-0021', 130.00, 3, 1, 1, 'ACTIVE'),
(1, 22, 'SB-0022', 380.00, 3, 1, 1, 'ACTIVE'),
(1, 23, 'SB-0023', 8800.00,3, 1, 1, 'ACTIVE');

-- ---------------------------------------------------------------------
-- 库存（书 3/16 低库存，书 4/7 缺货，用于自动缺书与到货分配测试）
-- ---------------------------------------------------------------------
INSERT INTO inventory (book_id, on_hand_qty, reserved_qty, safety_stock, location_code, last_stocktake_at) VALUES
(1, 20, 0, 5, 'A-01-01', CURDATE()),
(2, 100, 0, 5, 'A-01-02', CURDATE()),
(3, 2, 0, 5, 'A-01-03', CURDATE()),
(4, 0, 0, 3, 'B-02-01', CURDATE()),
(5, 200, 0, 10, 'A-01-04', CURDATE()),
(6, 50, 0, 5, 'A-01-05', CURDATE()),
(7, 0, 0, 3, 'B-02-02', CURDATE()),
(8, 30, 0, 5, 'A-01-06', CURDATE()),
(9, 10, 0, 2, 'C-03-01', CURDATE()),
(10, 40, 0, 5, 'A-01-07', CURDATE()),
(11, 25, 0, 5, 'A-01-08', CURDATE()),
(12, 15, 0, 3, 'A-01-09', CURDATE()),
(13, 60, 0, 5, 'A-01-10', CURDATE()),
(14, 80, 0, 5, 'A-01-11', CURDATE()),
(15, 120, 0, 10, 'A-01-12', CURDATE()),
(16, 0, 0, 5, 'A-01-13', CURDATE()),
(17, 35, 0, 5, 'A-01-14', CURDATE()),
(18, 8, 0, 3, 'A-01-15', CURDATE()),
(19, 12, 0, 3, 'A-01-16', CURDATE()),
(20, 18, 0, 5, 'A-01-17', CURDATE()),
(21, 10, 0, 2, 'D-04-01', CURDATE()),
(22, 10, 0, 2, 'D-04-02', CURDATE()),
(23, 10, 0, 2, 'D-04-03', CURDATE());

-- ---------------------------------------------------------------------
-- 套装分册示例（书 9 包含书 1 和书 2 作为分册链接）
-- ---------------------------------------------------------------------
INSERT INTO book_component (set_book_id, component_no, component_title, component_isbn, component_book_id, note) VALUES
(9, 1, '数据库系统概念', '9787111608001', 1, '套装分册一'),
(9, 2, '算法导论',       '9787111608002', 2, '套装分册二');

-- ---------------------------------------------------------------------
-- 校验
-- ---------------------------------------------------------------------
SELECT 'credit_level' AS t, COUNT(*) AS n FROM credit_level
UNION ALL SELECT 'publisher', COUNT(*) FROM publisher
UNION ALL SELECT 'author', COUNT(*) FROM author
UNION ALL SELECT 'keyword', COUNT(*) FROM keyword
UNION ALL SELECT 'staff', COUNT(*) FROM staff
UNION ALL SELECT 'supplier', COUNT(*) FROM supplier
UNION ALL SELECT 'supplier_book', COUNT(*) FROM supplier_book
UNION ALL SELECT 'book', COUNT(*) FROM book
UNION ALL SELECT 'inventory', COUNT(*) FROM inventory
UNION ALL SELECT 'customer', COUNT(*) FROM customer
UNION ALL SELECT 'customer_address', COUNT(*) FROM customer_address
UNION ALL SELECT 'book_author', COUNT(*) FROM book_author
UNION ALL SELECT 'book_keyword', COUNT(*) FROM book_keyword
UNION ALL SELECT 'book_component', COUNT(*) FROM book_component;
