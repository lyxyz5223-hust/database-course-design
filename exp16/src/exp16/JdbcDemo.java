package exp16;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 实验16 数据库应用开发实验 —— JDBC 最小示例（可独立运行，不依赖 Swing / Web）。
 *
 * 覆盖指导书要求的 JDBC 八步：
 *   1. 导入驱动 jar（由 classpath 提供 mysql-connector-j-8.4.0.jar）
 *   2. 注册驱动 Class.forName
 *   3. 获取连接 DriverManager.getConnection
 *   4. 定义 SQL 语句（Statement / PreparedStatement / CallableStatement）
 *   5. 获取执行 SQL 的对象
 *   6. 执行 SQL 并接收返回结果
 *   7. 处理结果（ResultSet / 影响行数）
 *   8. 释放资源（try-with-resources 自动关闭）
 *
 * 默认操作独立库 exp16_demo（表 websites，与指导书示例一致），
 * 最后附加读取实验15 的 bookstore 视图与存储过程，演示与课程设计的衔接。
 *
 * 运行：
 *   powershell -NoProfile -ExecutionPolicy Bypass -File exp16/run-jdbc-demo.ps1
 * 可用 -Dexp16.host / -Dexp16.port / -Dexp16.user / -Dexp16.password 覆盖连接参数。
 */
public final class JdbcDemo {

    private static final String HOST = System.getProperty("exp16.host", "127.0.0.1");
    private static final String PORT = System.getProperty("exp16.port", "3306");
    private static final String USER = System.getProperty("exp16.user", "experiment");
    private static final String PASS = System.getProperty("exp16.password", "experiment");
    private static final String DEMO_DB = "exp16_demo";
    private static final String BOOKSTORE_DB = "bookstore";

    /** MySQL 8 连接参数：关闭 SSL、允许公钥检索、指定时区与 UTF-8。 */
    private static final String PARAMS =
            "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai"
                    + "&characterEncoding=UTF-8&useCursorFetch=true";

    private JdbcDemo() {
    }

    public static void main(String[] args) {
        try {
            banner("步骤 1-2：注册 JDBC 驱动");
            Class.forName("com.mysql.cj.jdbc.Driver");
            System.out.println("驱动类加载成功：com.mysql.cj.jdbc.Driver");

            banner("步骤 3-4：获取连接，建库建表");
            createDatabaseAndTable();

            banner("步骤 5-7：增删改查（PreparedStatement 批量写入）");
            resetAndSeed();
            queryAll("初始数据");

            banner("条件查询：PreparedStatement 按国家筛选（country = CN）");
            try (Connection conn = open(DEMO_DB);
                 PreparedStatement ps = conn.prepareStatement(
                         "SELECT id, name, url, alexa FROM websites WHERE country = ? ORDER BY alexa")) {
                ps.setString(1, "CN");
                try (ResultSet rs = ps.executeQuery()) {
                    printResultSet(rs, "country=CN 的站点");
                }
            }

            banner("更新与删除：PreparedStatement 参数绑定");
            try (Connection conn = open(DEMO_DB);
                 PreparedStatement upd = conn.prepareStatement(
                         "UPDATE websites SET alexa = ? WHERE name = ?");
                 PreparedStatement del = conn.prepareStatement(
                         "DELETE FROM websites WHERE name = ?")) {
                upd.setInt(1, 5);
                upd.setString(2, "淘宝");
                System.out.println("UPDATE 影响行数：" + upd.executeUpdate());

                del.setString(1, "Facebook");
                System.out.println("DELETE 影响行数：" + del.executeUpdate());
            }
            queryAll("更新/删除后");

            banner("步骤 8：事务提交与回滚（Connection.setAutoCommit(false)）");
            transactionDemo();

            banner("附加：读取实验15 bookstore 的视图与存储过程（CallableStatement）");
            bookstoreIntegration();

            System.out.println();
            System.out.println("== 实验16 JDBC 最小示例执行完成 ==");
        } catch (ClassNotFoundException e) {
            System.err.println("找不到 JDBC 驱动类，请确认 mysql-connector-j-8.4.0.jar 在 classpath 中。");
            e.printStackTrace();
        } catch (SQLException e) {
            System.err.println("数据库操作失败：" + e.getMessage());
            System.err.println("错误码=" + e.getErrorCode() + "，SQLSTATE=" + e.getSQLState());
            e.printStackTrace();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static Connection open(String database) throws SQLException {
        String url = "jdbc:mysql://" + HOST + ":" + PORT + "/" + database + PARAMS;
        return DriverManager.getConnection(url, USER, PASS);
    }

    private static void createDatabaseAndTable() throws SQLException {
        // 先连到服务器（不指定库），创建实验库
        String serverUrl = "jdbc:mysql://" + HOST + ":" + PORT + "/" + PARAMS;
        try (Connection conn = DriverManager.getConnection(serverUrl, USER, PASS);
             Statement st = conn.createStatement()) {
            st.executeUpdate("CREATE DATABASE IF NOT EXISTS " + DEMO_DB
                    + " DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
            System.out.println("数据库已就绪：" + DEMO_DB);
        }

        try (Connection conn = open(DEMO_DB);
             Statement st = conn.createStatement()) {
            st.executeUpdate("DROP TABLE IF EXISTS websites");
            st.executeUpdate(
                    "CREATE TABLE websites ("
                            + " id INT NOT NULL AUTO_INCREMENT PRIMARY KEY,"
                            + " name VARCHAR(50) NOT NULL COMMENT '站点名称',"
                            + " url VARCHAR(255) NOT NULL DEFAULT '',"
                            + " alexa INT NOT NULL DEFAULT 0 COMMENT 'Alexa 排名',"
                            + " country VARCHAR(20) NOT NULL DEFAULT '' COMMENT '国家'"
                            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='实验16 示例表'");
            System.out.println("表已创建：websites（id, name, url, alexa, country）");
        }
    }

    private static void resetAndSeed() throws SQLException {
        String sql = "INSERT INTO websites (name, url, alexa, country) VALUES (?, ?, ?, ?)";
        Object[][] rows = {
                {"Google", "https://www.google.com/", 1, "USA"},
                {"淘宝", "https://www.taobao.com/", 13, "CN"},
                {"菜鸟教程", "http://www.runoob.com", 5892, "CN"},
                {"微博", "http://weibo.com/", 20, "CN"},
                {"Facebook", "https://www.facebook.com/", 3, "USA"}
        };
        try (Connection conn = open(DEMO_DB);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            conn.setAutoCommit(false);
            // 幂等：先清空再写入
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("DELETE FROM websites");
            }
            for (Object[] r : rows) {
                ps.setString(1, (String) r[0]);
                ps.setString(2, (String) r[1]);
                ps.setInt(3, (Integer) r[2]);
                ps.setString(4, (String) r[3]);
                ps.addBatch();
            }
            int[] counts = ps.executeBatch();
            conn.commit();
            System.out.println("批量插入完成，影响行数：" + java.util.Arrays.toString(counts));
            conn.setAutoCommit(true);
        }
    }

    private static void queryAll(String label) throws SQLException {
        try (Connection conn = open(DEMO_DB);
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, name, url, alexa, country FROM websites ORDER BY id")) {
            printResultSet(rs, label);
        }
    }

    private static void transactionDemo() throws SQLException {
        try (Connection conn = open(DEMO_DB)) {
            int before = countWebsites(conn);
            System.out.println("事务前总行数：" + before);

            // ① 插入后回滚：行数应保持不变
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO websites (name, url, alexa, country) VALUES (?, ?, ?, ?)")) {
                ps.setString(1, "回滚测试站");
                ps.setString(2, "https://rollback.example/");
                ps.setInt(3, 99999);
                ps.setString(4, "TEST");
                ps.executeUpdate();
            }
            conn.rollback();
            int afterRollback = countWebsites(conn);
            System.out.println("① 插入后 ROLLBACK -> 当前总行数：" + afterRollback
                    + "（应仍为 " + before + "）");

            // ② 插入后提交：行数 +1
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO websites (name, url, alexa, country) VALUES (?, ?, ?, ?)")) {
                ps.setString(1, "提交测试站");
                ps.setString(2, "https://commit.example/");
                ps.setInt(3, 88888);
                ps.setString(4, "TEST");
                ps.executeUpdate();
            }
            conn.commit();
            int afterCommit = countWebsites(conn);
            System.out.println("② 插入后 COMMIT -> 当前总行数：" + afterCommit
                    + "（应为 " + (before + 1) + "）");
            conn.setAutoCommit(true);
        }
    }

    private static int countWebsites(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM websites")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /**
     * 与实验15 数据库衔接：读取 v_book_catalog 视图、调用 sp_search_books 存储过程。
     * 若 bookstore 库不存在则跳过（不影响实验16 主体）。
     */
    private static void bookstoreIntegration() {
        try (Connection conn = open(BOOKSTORE_DB)) {
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT isbn, title, list_price, available_qty FROM v_book_catalog ORDER BY book_id LIMIT 3")) {
                printResultSet(rs, "视图 v_book_catalog 前 3 本");
            }

            String call = "{CALL sp_search_books(?, ?, ?, ?, ?, ?, ?)}";
            try (java.sql.CallableStatement cs = conn.prepareCall(call)) {
                cs.setString(1, "");       // isbn
                cs.setString(2, "算法");    // title 模糊
                cs.setString(3, "");       // publisher
                cs.setString(4, "");       // keyword
                cs.setString(5, "");       // author
                cs.setInt(6, 1);           // page
                cs.setInt(7, 5);           // size
                boolean hasResult = cs.execute();
                int index = 1;
                while (true) {
                    if (hasResult) {
                        try (ResultSet rs = cs.getResultSet()) {
                            printResultSet(rs, "存储过程 sp_search_books 结果集 #" + (index++));
                        }
                    } else {
                        int updateCount = cs.getUpdateCount();
                        if (updateCount == -1) {
                            break;
                        }
                    }
                    hasResult = cs.getMoreResults();
                }
            }
        } catch (SQLException e) {
            System.out.println("（未检测到 bookstore 库或调用失败，跳过衔接演示：" + e.getMessage() + "）");
        }
    }

    private static void printResultSet(ResultSet rs, String label) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        int cols = meta.getColumnCount();
        System.out.println("-- " + label + " --");
        StringBuilder head = new StringBuilder();
        for (int i = 1; i <= cols; i++) {
            if (i > 1) head.append(" | ");
            head.append(meta.getColumnLabel(i));
        }
        System.out.println(head);
        int rows = 0;
        while (rs.next()) {
            StringBuilder line = new StringBuilder();
            for (int i = 1; i <= cols; i++) {
                if (i > 1) line.append(" | ");
                String v = rs.getString(i);
                line.append(v == null ? "NULL" : v);
            }
            System.out.println(line);
            rows++;
        }
        if (rows == 0) {
            System.out.println("（无数据）");
        }
    }

    private static void banner(String title) {
        System.out.println();
        System.out.println("================ " + title + " ================");
    }
}
