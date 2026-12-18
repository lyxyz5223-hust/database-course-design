# 实验16 数据库应用开发实验（JDBC / ODBC 最小示例）

本目录是实验16 的**独立最小实验**，与实验15 数据库、实验17 应用层解耦，用于演示
“驱动加载 → 建立连接 → 执行 SQL → 处理结果 → 释放资源”的完整流程。

## 文件

| 文件 | 说明 |
|---|---|
| `src/exp16/JdbcDemo.java` | JDBC 控制台示例：建库建表、批量插入、条件查询、更新/删除、事务回滚与提交、调用 `bookstore` 视图与存储过程 |
| `run-jdbc-demo.ps1` | 编译并运行 `JdbcDemo`（自动定位 JDK 与 `app/lib/mysql-connector-j-8.4.0.jar`） |
| `odbc_demo.c` | Windows 64 位 ODBC C 示例：`SQLAllocHandle` / `SQLConnect` / `SQLExecDirect` / `SQLBindParameter` / `SQLFetch` |

## JDBC 运行

前置：
1. MySQL 8.0 已启动；
2. 已用 root 执行一次 `sql/setup.sql`（创建 `experiment` 账号并授予 `exp16_demo.*` 与 `bookstore.*` 权限）；
3. 已安装 JDK 17+（本机实测 Temurin 25）。

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File exp16/run-jdbc-demo.ps1
```

可选参数：`-DbHost 127.0.0.1 -Port 3306 -DbUser experiment -DbPassword experiment`。

预期输出见 `docs/实验16-数据库应用开发实验.md` §4。

## ODBC 运行（需安装驱动，本机当前未安装）

1. 安装 64 位 `mysql-connector-odbc-8.2.0-winx64.msi`；
2. 「ODBC 数据源(64 位)」→ 系统 DSN → 添加 **MySQL ODBC 8.2 Unicode Driver**：
   - Data Source Name：`bookstore_odbc`
   - TCP/IP Server：`127.0.0.1`，Port：`3306`
   - User：`experiment`，Password：`experiment`，Database：`bookstore`
   - Details → Character Set：`gb2312`（中文乱码时）或 `utf8mb4`
3. 编译并运行 `odbc_demo.c`：

```bat
cl /nologo /W3 odbc_demo.c odbc32.lib
odbc_demo.exe
:: 或 MinGW： gcc -Wall -o odbc_demo.exe odbc_demo.c -lodbc32
```

详细步骤与思考题答案见 `docs/实验16-数据库应用开发实验.md`。
