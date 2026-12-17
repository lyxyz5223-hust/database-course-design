# 网上书店管理系统 —— 数据库实现与验收测试

> 实验15《数据库设计》交付物：与 `docs/网上书店管理系统-数据库设计报告.md` 配套的**可运行数据库实现**。
> 设计文档为“半成品”设计稿（30 表 / 14 视图 / 15 存储过程 / 触发器清单 / 测试清单），本目录把它落成
> MySQL 8.0 上真实可建、可跑、可测的 SQL 工程。

## 1. 目录结构

```
online-book-store-management-system/
├─ app/                 # 实验17 应用层（Swing C/S 客户端 + 内嵌 Java Web 顾客商城）
│  ├─ src/              # Java 源码
│  ├─ lib/              # MySQL JDBC 驱动
│  ├─ build.ps1         # 编译脚本
│  └─ run-app.ps1       # 启动脚本（客户端 + Web 8080）
├─ docs/
│  └─ 网上书店管理系统-数据库设计报告.md   # 设计报告（设计基线）
├─ sql/
│  ├─ schema.sql        # 建库建表：30 张表、CHECK/UNIQUE/FK、生成列
│  ├─ views.sql         # 14 个视图（12 业务 + 2 安全/公共）
│  ├─ triggers.sql      # 16 个触发器（单表不变量 + 行状态重算）
│  ├─ procedures.sql    # 15 个存储过程 + 2 个存储函数
│  ├─ seed.sql          # 初始化数据（信用等级/图书/库存/客户/供应商…）
│  ├─ tests.sql         # T01–T14 验收测试（T03 并发见 tests_t03.ps1）
│  ├─ tests_t03.ps1     # 双会话并发抢购测试脚本（可选，需 PowerShell）
│  └─ reset.ps1         # 一键重建数据库（schema→…→seed）
└─ tmp/                 # 开发期临时文件（冒烟脚本、输出日志，可随时清空）
```

## 2. 环境与初始化

- MySQL **8.0.46**（本机实验账号 `experiment`，密码同用户名，库名 `bookstore`）
- 字符集统一 `utf8mb4`，金额一律 `DECIMAL`，禁止浮点
- 初始化顺序（**必须按序**）：

```bat
cd /d E:\hust\2026秋\数据库系统原理\实验\online-book-store-management-system
mysql -u experiment -p --default-character-set=utf8mb4 < sql\schema.sql
mysql -u experiment -p --default-character-set=utf8mb4 < sql\views.sql
mysql -u experiment -p --default-character-set=utf8mb4 < sql\triggers.sql
mysql -u experiment -p --default-character-set=utf8mb4 < sql\procedures.sql
mysql -u experiment -p --default-character-set=utf8mb4 < sql\seed.sql
mysql -u experiment -p --force --default-character-set=utf8mb4 < sql\tests.sql
```

> `tests.sql` 故意触发错误用例，**必须带 `--force`**；它会修改数据，重跑前先重新执行前 5 步。
> 并发用例（T03）在测试脚本之后单独执行：`powershell -File sql\tests_t03.ps1`。

## 3. 实现要点

### 3.1 表（30 张）

14 张主数据表、9 张单据/流水表、5 张业务辅助表（套装分册、供应商目录、缺书订阅、
通知、状态日志）、2 张日志表（信用变更、状态流水）。关键设计：

- **生成列**承担可推导字段，杜绝手工维护不一致：
  `order_line.line_amount`、`shipment_line.amount`、`sales_order.total_amount`、
  `purchase_order.total_amount`、`inventory.available_qty` 等；
- **余额唯一入口**：`account_transaction` 的 BEFORE INSERT 触发器负责
  `customer.balance = balance + amount` 并做信用校验，余额永远等于流水之和；
- **历史快照**：订单行保存下单时定价/折扣，改价不影响历史订单；
- **信用模型**：折扣率 + 是否可账期 + 透支上限（5 级无限）三要素，发货时统一校验
  `新余额 >= -COALESCE(透支上限, ∞)`；
- **缺书去重**：同一书目只允许一条 `OPEN/ORDERED` 活动缺书（生成列 + 唯一索引），
  低库存取 `GREATEST`，顾客需求累加，到货后按 FIFO 分配给缺书订单。

### 3.2 视图（14 个）

`v_book_catalog`、`v_public_book`（安全视图，隐藏成本）、`v_book_stock_alert`、
`v_order_summary`、`v_order_detail`、`v_shipment_detail`、`v_purchase_progress`、
`v_supplier_catalog`、`v_customer_account`、`v_receivable_risk`、`v_open_shortage`、
`v_pending_notification`、`v_sales_by_book`、`v_customer_self_order`（行级安全视图，
经 `fn_current_customer()` 绑定会话客户）。

### 3.3 存储过程（15 个）+ 存储函数（2 个）

| 过程 | 作用 |
| --- | --- |
| `sp_register_customer` | 注册客户（默认 1 级、可选默认地址） |
| `sp_record_payment` | 记录支付成功并入账（充值，外部流水号幂等） |
| `sp_change_credit_level` | 人工调整信用等级（降级校验余额） |
| `sp_place_order` | 下单：锁库存、预留、自动缺书、价格/折扣快照 |
| `sp_cancel_order` | 取消未发货订单：释放预留、回退缺书 |
| `sp_create_purchase_order` | 采购单（缺省取供货价、回写缺书状态） |
| `sp_receive_purchase_order` | 到货验收：入库、行状态、FIFO 分配缺货订单 |
| `sp_ship_order` | 发货：扣减库存、信用校验、结算、状态与通知 |
| `sp_confirm_delivery` | 确认送达 |
| `sp_monthly_credit_review` | 月度消费自动评级（阈值 200/800/2000/5000） |
| `sp_generate_low_stock_shortages` | 扫描低库存并生成/合并自动缺书 |
| `sp_send_pending_notifications` | 发送待发通知（成功/失败/重试） |
| `sp_search_books` | 多条件分页检索（返回总数 + 分页） |
| `sp_upsert_shortage` | 内部：缺书登记/合并/订阅 |
| `sp_allocate_backorders` | 内部：到货按 FIFO 分配缺书订单 |

函数：`fn_customer_effective_price`（客户实际价）、`fn_current_customer`（会话客户，供安全视图）。

### 3.4 触发器（16 个）

与报告附录 C 的“13 个触发器事件”相比多出 3 个，原因是 **MySQL 每个表每个触发时机
每个事件只能有一个触发器**：订单行、采购行、支付三个“插入 + 更新”场景拆成独立触发器
（`trg_order_line_bi/bu`、`trg_purchase_order_line_bi/bu`、`trg_payment_bi/bu`）。
语义与设计一致：

1. 账户流水：信用校验、余额维护、禁止改删；
2. 库存流水：禁止改删；
3. 低库存 → 自动缺书（去重、GREATEST）；
4. 订单行：数量关系校验 + 行状态自动重算；
5. 发货行：校验数量、回填订单快照单价/折扣、重算行状态；
6. 采购行：校验在途/到货数量；
7. 订单状态变更写 `order_status_log`；
8. 支付：成功必须有外部流水号、状态迁移合法。

## 4. 验收测试结果（本机实测）

> 初始状态：`schema → views → triggers → procedures → seed` 全新初始化。
> 期望值来自报告 §9；观测值为实际运行结果。

| 编号 | 场景 | 期望 | 实际观测 |
| --- | --- | --- | --- |
| T01 | 第 5 位作者 | 拒绝 | `ERROR 3819 ck_book_author_order`，作者仍 4 行 ✅ |
| T02 | 第 11 个关键字 | 拒绝 | `ERROR 3819 ck_book_keyword_order`，关键字仍 10 行 ✅ |
| T03 | 双会话抢最后 1 册 | 一单成功一单缺书 | 订单一 `RESERVED`、订单二 `BACKORDER`，预留=1，无死锁 ✅ |
| T04 | 1 级余额 100，发货 180 | 拒绝 | `ERROR 1644 余额不足且超出信用额度`，余额 100、预留 1 ✅ |
| T05 | 3 级余额 0 上限 500：发 500，再发 | 先成后拒 | 首次 `SHIPPED` 余额 −500；第二单 `ERROR 1644`，余额仍 −500 ✅ |
| T06 | 5 级无限透支发 10000 | 允许 | `SHIPPED`，余额 −10000，`SETTLED` ✅ |
| T07 | 两次低库存扫描 | 活动缺书不重复 | 始终 1 条，数量 3 → 5（取 GREATEST）✅ |
| T08 | 到货 10 本分给两笔各缺 4 本 | FIFO 分配 | 两单各 `RESERVED` 4；库存 10/8/2；缺书 11→3；采购单 `RECEIVED` ✅ |
| T09 | 分两次发货 | PARTIALLY → SHIPPED | 85.65（含运费）→ `PARTIALLY_SHIPPED/PARTIAL`；75.65 → `SHIPPED/SETTLED`，合计 161.30 ✅ |
| T10 | 取消未发货订单 | 释放预留、回退缺书 | 订单 `CANCELLED`，预留 3→0；缺书 5→10→5 ✅ |
| T11 | 改定价 | 历史订单不变 | 改价 999 后订单行单价仍 79.00、总额仍 77.15 ✅ |
| T12 | 同一外部支付号两次入账 | 只入账一次 | 两次返回同一 payment_id，余额只 +100 ✅ |
| T13 | 篡改账户流水 | 拒绝 | UPDATE/DELETE 均 `ERROR 45000` ✅ |
| T14 | 删除有业务数据的客户/图书 | RESTRICT | 两次 `ERROR 1451` ✅ |

一致性总检（tests.sql 末尾）：

- `customer.balance = SUM(account_transaction.amount)`：9 个客户全部通过；
- 订单行金额与“数量 × 单价 × 折扣”重算一致：无不一致行；
- 库存非负、预留不超过现存：0 条违规；
- 库存预留量 = 未完结订单行预留量：全部一致；
- 结构计数：表 30、视图 14、过程 15、函数 2、触发器 16。

## 5. 与设计报告的口径差异（需在报告定稿时统一）

1. **触发器数量**：13 个触发器事件 → 实际 16 个触发器对象（原因见 §3.4），
   建议报告附录 C 改为“16 个触发器（13 类事件）”。
2. **视图清单**：报告正文按 14 个视图描述，实测 14 个（含 2 个安全视图），一致。
3. **T05 复核金额**：报告写“再发 0.01 元被拒”，实现中“0.01 元订单”会先触碰
   10 元运费规则、语义不纯；测试改为“再发 500 元订单被拒”，结论等价且更贴近
   真实越界场景。
4. **通知通道**：`sp_send_pending_notifications` 仅模拟发送（置 SENT/FAILED），
   真实邮件/短信网关不在本实验范围。
5. **总价公式**：统一为 `总额 = 小计 − 折扣 + 运费`，折扣率取订单快照的信用折扣。

## 6. 后续可扩展

- 销售统计报表（按月/品类/出版社）、客户消费画像；
- 套装书拆分扣减库存、退货/换货流程；
- 订单超时自动取消、库存盘点任务；
- 前端演示见 `app/` 与 `app/README.md`（实验17 应用层已实现，含 C/S 内部业务端与 B/S 顾客商城）。
