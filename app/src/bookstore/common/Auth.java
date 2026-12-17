package bookstore.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 认证工具。数据库中 password_hash 为演示占位值时（argon2id-demo-*），
 * 统一使用演示口令 demo123；其余情况按 SHA-256 摘要比对。
 * 真实部署应替换为 Argon2id/bcrypt（报告 BR-25）。
 */
public final class Auth {

    public static final String DEMO_PASSWORD = "demo123";
    public static final String DEMO_PREFIX = "argon2id-demo-";

    private Auth() {
    }

    public static boolean verify(String storedHash, String password) {
        if (storedHash == null || password == null) return false;
        if (storedHash.startsWith(DEMO_PREFIX)) return DEMO_PASSWORD.equals(password);
        return storedHash.equalsIgnoreCase(sha256(password));
    }

    public static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
