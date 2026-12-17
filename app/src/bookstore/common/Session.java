package bookstore.common;

/** 当前登录员工（桌面端 C/S）。 */
public final class Session {

    public static long staffId;
    public static String username = "";
    public static String realName = "";
    public static String role = "";

    private Session() {
    }

    public static void signIn(long id, String login, String name, String roleCode) {
        staffId = id;
        username = login;
        realName = name;
        role = roleCode;
    }

    public static boolean isAdmin() {
        return "ADMIN".equals(role);
    }

    public static boolean can(String feature) {
        if (isAdmin()) return true;
        switch (feature) {
            case "catalog":   return true;
            case "inventory": return "WAREHOUSE".equals(role) || "PURCHASER".equals(role);
            case "purchase":  return "PURCHASER".equals(role) || "WAREHOUSE".equals(role);
            case "customers": return "SALES".equals(role);
            case "orders":    return "SALES".equals(role) || "SHIPPER".equals(role);
            case "suppliers": return "PURCHASER".equals(role);
            default:          return false;
        }
    }
}
