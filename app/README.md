# 网上书店管理系统 —— 应用层（实验17）

基于实验15 设计的 `bookstore` 数据库（30 表 / 14 视图 / 15 存储过程 / 16 触发器），实现
**内部业务 C/S 客户端（Java Swing + JDBC）** 与 **顾客网上商城 B/S（内嵌 HTTP 服务）**。
所有业务规则（库存、信用、支付、结算、采购收货、缺货订阅）全部下沉到数据库端存储过程中，
应用层只负责界面与参数传递，满足"尽量将业务规则放在中间层或数据库服务器一端"的设计要求。

## 一、目录结构

```
app/
├── src/bookstore/
│   ├── Main.java                 入口：同时启动 Swing 登录窗与内嵌 Web 商城（8080）
│   ├── common/                   Db（连接池式 JDBC）、Session、Auth、Fmt、Json、Ui
│   ├── service/                  CatalogService / InventoryService / PurchaseService /
│   │                             OrderService / CustomerService / SupplierService
│   ├── ui/                       Swing 界面：登录、主框架、六大模块及各类对话框
│   ├── web/WebServer.java        B/S 顾客商城（HTML + 表单，session cookie）
│   └── tools/ScreenshotTool.java 文档截图工具（离屏渲染 C/S 各界面）
├── build.ps1                     编译到 app/build/classes
└── run-app.ps1                   编译并启动客户端 + Web 商城
```

## 二、运行

前置：MySQL 8.0 中已按 `sql/` 目录顺序建好库（`sql/reset.ps1` 可一键重建并灌入种子数据）。

```powershell
# 1) 重建数据库（可选，恢复干净示范数据）
powershell -File sql/reset.ps1

# 2) 编译并运行
powershell -File app/run-app.ps1
```

- 连接参数默认 `jdbc:mysql://127.0.0.1:3306/bookstore`，账号 `experiment / experiment`，
  可用 `-Dbookstore.url`、`-Dbookstore.user`、`-Dbookstore.password` 覆盖。
- 客户端打开登录窗；Web 商城监听 `http://localhost:8080/store/`（端口被占用时自动顺延）。
- **演示账号**：口令统一为 `demo123`
  - 内部员工：`admin`（管理员）、`sales01`、`buyer01`、`wh01`、`ship01`
  - 顾客：在 Web 商城自助注册（注册时自动开通账户与默认地址）。

## 三、功能对照（实验17 要求）

| 要求 | 实现位置 |
|---|---|
| 1 供书目录及库存管理 | 供书目录：图书增改、作者/关键字、套装组成；库存：现存量/预留量/可用量/安全库存、库存流水 |
| 2 采购管理 | 采购单（新建/审批/取消）、到货收货（`sp_receive_purchase_order`）、缺书单与订阅处理（`sp_upsert_shortage` / `sp_allocate_backorders`） |
| 3 客户管理 | 客户档案、地址、订单与交易流水、充值（`sp_record_payment`）、审批客户升级/风控 |
| 4 顾客订单与发货管理 | 订单：建档/预留库存/信用校验、作废；发货：`sp_ship_order`（占用预留、扣减库存、写发货单与应收，支持部分发货/首单运费）；应收核销 |
| 5 供应商管理 | 供应商档案、供书报价（`supplier_book`）、采购联动 |
| 6 网上浏览管理 | Web 商城：首页/搜索/详情/购物车/下单/支付/订单追踪 |

## 四、关键业务语义

- **支付 ≠ 结算**：Web 端"支付"走 `sp_record_payment`（写 payment + 充值流水的 DEPOSIT 入余额），
  订单的 `payment_status/settled_amount` 在发货时才按"本次发货金额"结算（BR-17）。
  订单页对已支付未发货订单显示"已支付 · 待发货"。
- **库存**：`available_qty = on_hand_qty - reserved_qty`（生成列）；下单优先预留，不足则进入缺货订阅，
  到货后 `process_shortage_subscriptions` 自动补单。
- **信用**：可用信用 = 账面余额 + 透支上限 − 未清应收；发货前二次校验（`sp_ship_order`）。

## 五、演示与截图

- 完整演示脚本、功能验收矩阵与排错见 **`docs/实验17-应用验收与演示指南.md`**；
- 重新生成 C/S 界面截图（需先建好数据库、关闭正在运行的应用）：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File app\build.ps1
java -cp "app\build\classes;app\build\classes\mysql-connector-j-8.4.0.jar" `
     bookstore.tools.ScreenshotTool docs\screenshots
```

- B/S 商城已有 6 张截图位于 `docs/screenshots/`（03~07 及 07b 已发货订单页）。

## 六、已知限制

- Web 端为教学演示级：明文表单、无 CSRF/HTTPS、无并发会话管理；仅用于实验演示。
- Swing 客户端使用 JDK 17+ 编译（本机实测 Temurin 25）；MySQL Connector/J 8.4.0 随附于 `build/classes`。
- 数据库需先建好；客户端不负责建库。
