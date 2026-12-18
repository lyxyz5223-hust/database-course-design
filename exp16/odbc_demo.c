/* =====================================================================
 * 实验16 数据库应用开发实验 —— ODBC 最小示例（Windows, 64 位）
 *
 * 前置条件：
 *   1. 安装 MySQL Connector/ODBC 8.2（64 位）驱动；
 *   2. 在「ODBC 数据源(64 位)」的「系统 DSN」中新建 MySQL ODBC 8.2 Unicode Driver 数据源：
 *        Data Source Name : bookstore_odbc
 *        TCP/IP Server    : 127.0.0.1
 *        Port             : 3306
 *        User             : experiment
 *        Password         : experiment
 *        Database         : bookstore
 *        Details -> Character Set : gb2312（中文乱码时修改；UTF-8 环境可保持 utf8mb4）
 *   3. 先用 sql/setup.sql + sql/reset.ps1 建好 bookstore 库。
 *
 * 编译（任选其一）：
 *   MSVC：  cl /nologo /W3 odbc_demo.c odbc32.lib
 *   MinGW： gcc -Wall -o odbc_demo.exe odbc_demo.c -lodbc32
 * 运行：
 *   odbc_demo.exe
 *
 * 对照指导书：SQLAllocHandle -> SQLSetEnvAttr -> SQLConnect -> SQLExecDirect
 *             -> SQLFetch -> SQLFreeHandle；并演示 SQLPrepare/SQLBindParameter 参数化查询。
 * ===================================================================== */
#include <windows.h>
#include <stdio.h>
#include <string.h>
#include <sql.h>
#include <sqlext.h>

static void printDiag(SQLSMALLINT handleType, SQLHANDLE handle, const char *where) {
    SQLCHAR sqlState[6] = {0};
    SQLCHAR msg[512] = {0};
    SQLINTEGER nativeError = 0;
    SQLSMALLINT msgLen = 0;
    SQLSMALLINT i = 1;
    printf("[%s] 错误诊断：\n", where);
    while (SQLGetDiagRecA(handleType, handle, i, sqlState, &nativeError,
                          msg, (SQLSMALLINT)sizeof(msg), &msgLen) != SQL_NO_DATA) {
        printf("  SQLSTATE=%s native=%d message=%s\n", sqlState, (int)nativeError, msg);
        i++;
    }
}

int main(void) {
    SQLHENV henv = SQL_NULL_HENV;
    SQLHDBC hdbc = SQL_NULL_HDBC;
    SQLHSTMT hstmt = SQL_NULL_HSTMT;
    SQLRETURN ret;

    /* 1. 分配环境句柄并设置 ODBC 版本 */
    ret = SQLAllocHandle(SQL_HANDLE_ENV, SQL_NULL_HANDLE, &henv);
    if (!SQL_SUCCEEDED(ret)) { printf("SQLAllocHandle(ENV) failed\n"); return 1; }
    SQLSetEnvAttr(henv, SQL_ATTR_ODBC_VERSION, (SQLPOINTER)SQL_OV_ODBC3, 0);

    /* 2. 分配连接句柄并连接 DSN（SQLConnect） */
    ret = SQLAllocHandle(SQL_HANDLE_DBC, henv, &hdbc);
    if (!SQL_SUCCEEDED(ret)) { printDiag(SQL_HANDLE_ENV, henv, "alloc dbc"); return 1; }

    ret = SQLConnectA(hdbc,
                      (SQLCHAR *)"bookstore_odbc", SQL_NTS,
                      (SQLCHAR *)"experiment", SQL_NTS,
                      (SQLCHAR *)"experiment", SQL_NTS);
    if (!SQL_SUCCEEDED(ret)) {
        printDiag(SQL_HANDLE_DBC, hdbc, "SQLConnect");
        printf("请检查 ODBC 64 位系统 DSN「bookstore_odbc」是否已配置，以及 MySQL 服务是否启动。\n");
        SQLFreeHandle(SQL_HANDLE_DBC, hdbc);
        SQLFreeHandle(SQL_HANDLE_ENV, henv);
        return 1;
    }
    printf("ODBC 连接成功：DSN=bookstore_odbc\n");

    /* 3. 直接执行查询（SQLExecDirect） */
    SQLAllocHandle(SQL_HANDLE_STMT, hdbc, &hstmt);
    ret = SQLExecDirectA(hstmt,
        (SQLCHAR *)"SELECT isbn, title, list_price, available_qty FROM v_book_catalog ORDER BY book_id LIMIT 5",
        SQL_NTS);
    if (!SQL_SUCCEEDED(ret)) {
        printDiag(SQL_HANDLE_STMT, hstmt, "SQLExecDirect");
    } else {
        SQLCHAR isbn[32];
        SQLLEN lenIsbn;
        SQLINTEGER available;
        SQLLEN lenAvailable;
        /* 中文列名/内容在多字节驱动下直接按字节取出，UTF-8 控制台可正常显示 */
        SQLCHAR title[256];
        SQLLEN lenTitle;
        SQLDOUBLE price;
        SQLLEN lenPrice;

        SQLBindCol(hstmt, 1, SQL_C_CHAR, isbn, sizeof(isbn), &lenIsbn);
        SQLBindCol(hstmt, 2, SQL_C_CHAR, title, sizeof(title), &lenTitle);
        SQLBindCol(hstmt, 3, SQL_C_DOUBLE, &price, 0, &lenPrice);
        SQLBindCol(hstmt, 4, SQL_C_SLONG, &available, 0, &lenAvailable);

        printf("\n-- 视图 v_book_catalog 前 5 本 --\n");
        printf("isbn | title | list_price | available_qty\n");
        while ((ret = SQLFetch(hstmt)) != SQL_NO_DATA) {
            if (!SQL_SUCCEEDED(ret)) { printDiag(SQL_HANDLE_STMT, hstmt, "SQLFetch"); break; }
            printf("%s | %s | %.2f | %d\n",
                   isbn,
                   (lenTitle == SQL_NULL_DATA) ? "(null)" : (char *)title,
                   (lenPrice == SQL_NULL_DATA) ? 0.0 : price,
                   (lenAvailable == SQL_NULL_DATA) ? 0 : (int)available);
        }
    }
    SQLFreeHandle(SQL_HANDLE_STMT, hstmt);

    /* 4. 参数化查询（SQLPrepare + SQLBindParameter） */
    SQLAllocHandle(SQL_HANDLE_STMT, hdbc, &hstmt);
    ret = SQLPrepareA(hstmt,
        (SQLCHAR *)"SELECT name, balance FROM customer WHERE login_id = ?", SQL_NTS);
    SQLCHAR loginId[] = "demo";
    SQLINTEGER idLen = SQL_NTS;
    if (SQL_SUCCEEDED(ret)) {
        SQLBindParameter(hstmt, 1, SQL_PARAM_INPUT, SQL_C_CHAR, SQL_VARCHAR,
                         sizeof(loginId), 0, loginId, 0, &idLen);
        ret = SQLExecute(hstmt);
        if (SQL_SUCCEEDED(ret)) {
            SQLCHAR name[128];
            SQLLEN lenName, lenBalance;
            SQLDOUBLE balance;
            SQLBindCol(hstmt, 1, SQL_C_CHAR, name, sizeof(name), &lenName);
            SQLBindCol(hstmt, 2, SQL_C_DOUBLE, &balance, 0, &lenBalance);
            printf("\n-- 参数化查询：customer WHERE login_id = '%s' --\n", loginId);
            while ((ret = SQLFetch(hstmt)) != SQL_NO_DATA) {
                printf("name=%s | balance=%.2f\n", (char *)name,
                       (lenBalance == SQL_NULL_DATA) ? 0.0 : balance);
            }
        } else {
            printDiag(SQL_HANDLE_STMT, hstmt, "SQLExecute");
        }
    } else {
        printDiag(SQL_HANDLE_STMT, hstmt, "SQLPrepare");
    }
    SQLFreeHandle(SQL_HANDLE_STMT, hstmt);

    /* 5. 断开连接并释放句柄 */
    SQLDisconnect(hdbc);
    SQLFreeHandle(SQL_HANDLE_DBC, hdbc);
    SQLFreeHandle(SQL_HANDLE_ENV, henv);
    printf("\nODBC 示例执行完成，已完成连接释放。\n");
    return 0;
}
