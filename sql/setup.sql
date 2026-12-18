-- =====================================================================
-- 课程设计环境初始化（一次性，需用 root / 管理员账号执行）
--
-- 作用：
--   1. 创建实验账号 experiment / experiment（本机与 127.0.0.1 均可登录）；
--   2. 授予 bookstore.* 全部权限（供实验15 建库、实验17 应用连接）；
--   3. 授予 exp16_demo.* 全部权限（供实验16 JDBC 最小实验建库）；
--   4. 允许在开启 binlog 的实例上创建存储函数（log_bin_trust_function_creators）。
--
-- 执行：
--   mysql -u root -p --default-character-set=utf8mb4 < sql/setup.sql
--
-- 说明：若实验环境使用其他账号，可修改本文件中的用户名/密码，
--       并通过 -Dbookstore.user / -Dbookstore.password 传入应用。
-- =====================================================================

CREATE USER IF NOT EXISTS 'experiment'@'localhost'  IDENTIFIED BY 'experiment';
CREATE USER IF NOT EXISTS 'experiment'@'127.0.0.1' IDENTIFIED BY 'experiment';
CREATE USER IF NOT EXISTS 'experiment'@'%'          IDENTIFIED BY 'experiment';

GRANT ALL PRIVILEGES ON bookstore.*  TO 'experiment'@'localhost';
GRANT ALL PRIVILEGES ON bookstore.*  TO 'experiment'@'127.0.0.1';
GRANT ALL PRIVILEGES ON bookstore.*  TO 'experiment'@'%';

GRANT ALL PRIVILEGES ON exp16_demo.* TO 'experiment'@'localhost';
GRANT ALL PRIVILEGES ON exp16_demo.* TO 'experiment'@'127.0.0.1';
GRANT ALL PRIVILEGES ON exp16_demo.* TO 'experiment'@'%';

-- 创建存储函数（views/procedures 里的 FUNCTION）需要该权限或关闭 binlog 校验
GRANT SUPER, PROCESS ON *.* TO 'experiment'@'localhost';
GRANT SUPER, PROCESS ON *.* TO 'experiment'@'127.0.0.1';
GRANT SUPER, PROCESS ON *.* TO 'experiment'@'%';

SET GLOBAL log_bin_trust_function_creators = 1;

FLUSH PRIVILEGES;

SELECT user, host FROM mysql.user WHERE user = 'experiment';
SHOW GRANTS FOR 'experiment'@'localhost';
