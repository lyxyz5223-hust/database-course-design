package bookstore.web;

import bookstore.common.Auth;
import bookstore.common.Db;
import bookstore.common.Db.Row;
import bookstore.common.Fmt;
import bookstore.service.CustomerService;
import bookstore.service.OrderService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 顾客网上书店（B/S 端）：全站服务端渲染，HTTP 服务内嵌于本进程（JDK HttpServer）。
 * 访问 http://localhost:8080/store/
 */
public final class WebServer {
    private static final ThreadLocal<Map<String, String>> PER_REQUEST = new ThreadLocal<>();

    private static final int DEFAULT_PORT = 8080;
    private static final String SESSION_COOKIE = "BOOKSTORE_SID";
    private static final DecimalFormat N2 = new DecimalFormat("#,##0.00");
    private static final Map<String, Session> SESSIONS = new ConcurrentHashMap<>();

    private static HttpServer server;

    private WebServer() {
    }

    public static synchronized int start() throws IOException {
        if (server != null) return server.getAddress().getPort();
        int port = DEFAULT_PORT;
        HttpServer s = null;
        for (int attempt = 0; attempt < 3 && s == null; attempt++) {
            try {
                s = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 64);
            } catch (IOException e) {
                port++;
            }
        }
        if (s == null) return -1;
        s.createContext("/store/", WebServer::handle);
        s.createContext("/", WebServer::handle);
        s.createContext("/store", WebServer::handleIndex);
        s.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(8));
        s.start();
        server = s;
        return port;
    }

    private static void handleIndex(HttpExchange x) throws IOException {
        redirect(x, "/store/");
    }

    private static void handle(HttpExchange x) throws IOException {
        loadRequestParams(x);
        try {
            String path = x.getRequestURI().getPath();
            switch (path) {
                case "/":
                case "/store/":
                case "/store/index.html":
                    home(x);
                    return;
                case "/store/assets/store.css":
                    sendCss(x);
                    return;
                case "/store/detail":
                    detail(x);
                    return;
                case "/store/login":
                    if ("POST".equalsIgnoreCase(x.getRequestMethod())) loginPost(x); else login(x);
                    return;
                case "/store/register":
                    if ("POST".equalsIgnoreCase(x.getRequestMethod())) registerPost(x); else register(x);
                    return;
                case "/store/logout":
                    logout(x);
                    return;
                case "/store/cart":
                    cart(x);
                    return;
                case "/store/cart/add":
                    addCart(x);
                    return;
                case "/store/cart/remove":
                    removeCart(x);
                    return;
                case "/store/cart/update":
                    updateCart(x);
                    return;
                case "/store/checkout":
                    checkout(x);
                    return;
                case "/store/orders":
                    orders(x);
                    return;
                case "/store/pay":
                    pay(x);
                    return;
                default:
                    error(x, 404, "页面不存在", "你访问的页面走丢了，<a href=\"/store/\">返回首页</a>。");
            }
        } catch (SQLException e) {
            e.printStackTrace();
            error(x, 500, "数据库错误", esc(e.getMessage()));
        } catch (Exception e) {
            error(x, 500, "系统错误", esc(String.valueOf(e.getMessage())));
        } finally {
            PER_REQUEST.remove();
        }
    }

    // ------------------------------------------------------------------ 页面

    private static void home(HttpExchange x) throws Exception {
        Session s = session(x);
        String q = param(x, "q");
        List<Row> books = queryBooks(q);

        StringBuilder chips = new StringBuilder();
        chips.append(chip("/store/", "全部", blank(q)))
                .append(chip("/store/?q=文学", "文学", "文学".equals(q)))
                .append(chip("/store/?q=历史", "人文社科", "历史".equals(q)))
                .append(chip("/store/?q=计算机", "计算机与技术", "计算机".equals(q)))
                .append(chip("/store/?q=经济", "经管与励志", "经济".equals(q)))
                .append(chip("/store/?q=儿童", "少儿读物", "儿童".equals(q)))
                .append(chip("/store/?q=物理", "科技与学术", "物理".equals(q)));

        StringBuilder grid = new StringBuilder();
        if (books.isEmpty()) {
            grid.append("<div class=\"empty\">没有找到相关图书，换个关键词试试。</div>");
        }
        for (Row b : books) {
            grid.append(bookCard(b));
        }

        String feature = books.isEmpty() ? ""
                : "<aside class=\"feature\"><div class=\"feature-cover\">"
                + esc(shortTitle(books.get(0).str("title"))) + "</div>"
                + "<div class=\"feature-body\"><span class=\"kicker\">本期精选 / FEATURED</span>"
                + "<h3>" + esc(books.get(0).str("title")) + "</h3>"
                + "<p>" + esc(books.get(0).str("author", "")) + " · ¥"
                + money(books.get(0).money("list_price")) + "</p>"
                + "<a class=\"text-link\" href=\"/store/detail?id=" + books.get(0).lng("book_id")
                + "\">阅读详情 →</a></div></aside>";

        String body = "<section class=\"hero\"><div><span class=\"kicker\">YUNSHANG BOOKSTORE · 云上书阁</span>"
                + "<h1>开一卷书，借一寸光</h1><p>文学、社科、计算机、经管、少儿与学术图书，正品保障，支持在线支付与快速配送。</p>"
                + "<form class=\"search\" action=\"/store/\" method=\"get\"><input name=\"q\" value=\"" + esc(q)
                + "\" placeholder=\"搜索书名 / ISBN / 作者\"><button>搜索</button></form>"
                + "<div class=\"stats\"><span>正版精选<b>SELECTED</b></span><span>安心支付<b>SECURE</b></span>"
                + "<span>快捷配送<b>DELIVERY</b></span></div></div>" + feature + "</section>"
                + "<section class=\"section\">"
                + sectionHead("THE SHELF / 01", "书架精选", "每一本都值得慢慢读")
                + "<div class=\"chips\">" + chips + "</div>"
                + "<div class=\"grid\">" + grid + "</div></section>";
        send(x, 200, page("云上书阁 · 网上书店", s, body));
    }

    private static void detail(HttpExchange x) throws Exception {
        Session s = session(x);
        long id = longParam(x, "id");

        Row b = Db.one("SELECT b.*, p.name AS publisher_name FROM book b LEFT JOIN publisher p ON p.publisher_id=b.publisher_id"
                + " WHERE b.book_id=?", id);
        if (b == null) {
            error(x, 404, "图书不存在", "<a href=\"/store/\">返回首页</a>");
            return;
        }
        List<Row> authors = Db.query("SELECT a.name AS author_name FROM book_author ba JOIN author a ON a.author_id=ba.author_id"
                + " WHERE ba.book_id=? ORDER BY ba.author_order", id);
        List<Row> keywords = Db.query("SELECT k.keyword FROM book_keyword bk JOIN keyword k ON k.keyword_id=bk.keyword_id"
                + " WHERE bk.book_id=? LIMIT 10", id);
        List<Row> parts = Db.query("SELECT component_no, component_title, component_book_id FROM book_component"
                + " WHERE set_book_id=? ORDER BY component_no", id);
        Object stockObj = Db.scalar("SELECT COALESCE(SUM(available_qty),0) FROM inventory WHERE book_id=?", id);
        int stock = stockObj == null ? 0 : ((Number) stockObj).intValue();

        StringBuilder auth = new StringBuilder();
        for (Row a : authors) auth.append(auth.length() == 0 ? "" : " · ").append(a.str("author_name"));
        StringBuilder kw = new StringBuilder();
        for (Row k : keywords) kw.append("<span class=\"tag\">").append(esc(k.str("keyword"))).append("</span>");
        StringBuilder comp = new StringBuilder();
        for (Row p : parts) comp.append("<li>").append(esc(p.str("component_title"))).append("</li>");

        boolean onSale = "ON_SALE".equals(b.str("sale_status"));
        String addedFlash = "1".equals(param(x, "added"))
                ? "<div class=\"flash\">已加入购物车。<a href=\"/store/cart\">去购物车结算 →</a></div>" : "";
        String body = "<div class=\"crumb\"><a href=\"/store/\">首页</a> / <span>" + esc(b.str("title")) + "</span></div>"
                + addedFlash
                + "<div class=\"detail\"><div class=\"detail-cover\">"
                + "<span class=\"ct\">" + esc(shortTitle(b.str("title"))) + "</span>"
                + "<i class=\"cover-foot\">YUNSHANG · BOOKS</i></div>"
                + "<div class=\"detail-info\"><h1>" + esc(b.str("title")) + "</h1>"
                + "<div class=\"sub\">" + esc(b.str("subtitle", "")) + "</div>"
                + "<div class=\"meta\"><span>作者</span>" + esc(auth.toString()) + "</div>"
                + "<div class=\"meta\"><span>出版社</span>" + esc(b.str("publisher_name", "")) + "</div>"
                + "<div class=\"meta\"><span>ISBN</span>" + esc(b.str("isbn")) + "</div>"
                + "<div class=\"meta\"><span>库存</span>" + (onSale ? stockLabel(stock) : "<span class=\"off\">暂不销售</span>") + "</div>"
                + (parts.isEmpty() ? "" : "<div class=\"meta\"><span>套装包含</span><ul class=\"comp\">" + comp + "</ul></div>")
                + "<div class=\"tags\">" + kw + "</div>"
                + "<div class=\"meta\" style=\"margin-top:18px\"><span>定价</span><b class=\"price large\">¥"
                + money(b.money("list_price")) + "</b></div>"
                + (onSale
                ? "<form class=\"buy\" action=\"/store/cart/add\" method=\"post\"><input type=\"hidden\" name=\"book_id\" value=\""
                + id + "\"><input type=\"number\" name=\"qty\" value=\"1\" min=\"1\" class=\"qty\" aria-label=\"数量\">"
                + "<button class=\"btn primary\">加入购物车</button></form>"
                : "<div class=\"off-tip\">该图书暂时下架，敬请期待。</div>")
                + "<div class=\"desc\">" + esc(b.str("description", "暂无简介。")) + "</div>"
                + "</div></div>";
        send(x, 200, page(esc(b.str("title")) + " · 云上书阁", s, body));
    }

    private static void login(HttpExchange x) throws Exception {
        String body = "<div class=\"auth\"><div class=\"auth-card\">"
                + "<span class=\"kicker\">MEMBER ACCESS</span><h2>欢迎回来</h2>"
                + "<p class=\"auth-sub\">登录云上书阁，继续你的阅读旅程</p>"
                + "<form method=\"post\" action=\"/store/login\">"
                + field("登录账号", "<input name=\"login_id\" required placeholder=\"请输入账号\">")
                + field("密码", "<input name=\"password\" type=\"password\" required placeholder=\"请输入密码\">")
                + "<div class=\"hint\">演示账号：demo / demo123（也可自行注册新用户，默认密码 demo123）</div>"
                + "<button class=\"wide\">登 录</button></form>"
                + "<div class=\"alt\">还没有账号？<a href=\"/store/register\">立即注册</a></div></div></div>";
        send(x, 200, page("顾客登录 · 云上书阁", session(x), body));
    }

    private static void loginPost(HttpExchange x) throws IOException, SQLException {
        String loginId = param(x, "login_id");
        String pw = param(x, "password");
        Row c = Db.one("SELECT customer_id, name, login_id, password_hash FROM customer WHERE login_id=?", loginId);
        if (c == null || !Auth.verify(c.str("password_hash"), pw)) {
            error(x, 401, "登录失败", "账号或密码不正确。<a href=\"/store/login\">重试</a>");
            return;
        }
        Session s = session(x);
        if (s == null) s = newSession();
        s.customerId = c.lng("customer_id");
        s.loginId = c.str("login_id");
        s.name = c.str("name");
        SESSIONS.put(s.id, s);
        redirectWithCookie(x, "/store/", SESSION_COOKIE + "=" + s.id + "; Path=/store; HttpOnly");
    }

    private static void register(HttpExchange x) throws Exception {
        String body = "<div class=\"auth\"><div class=\"auth-card\">"
                + "<span class=\"kicker\">NEW MEMBER</span><h2>创建账号</h2>"
                + "<p class=\"auth-sub\">注册后即可在线购书、在线支付并查看自己的订单</p>"
                + "<form method=\"post\" action=\"/store/register\">"
                + "<div class=\"two\">" + field("登录账号 *", "<input name=\"login_id\" required>")
                + field("密码 *", "<input name=\"password\" type=\"password\" required minlength=\"6\">") + "</div>"
                + "<div class=\"two\">" + field("姓名 *", "<input name=\"name\" required>")
                + field("手机号", "<input name=\"phone\">") + "</div>"
                + "<div class=\"two\">" + field("邮箱", "<input name=\"email\">")
                + field("邮编", "<input name=\"postal_code\">") + "</div>"
                + "<div class=\"sec\">收货信息</div>"
                + "<div class=\"two\">" + field("收货人 *", "<input name=\"recipient\" required>")
                + field("收货电话 *", "<input name=\"addr_phone\" required>") + "</div>"
                + "<div class=\"three\">" + field("省 *", "<input name=\"province\" required>")
                + field("市 *", "<input name=\"city\" required>")
                + field("区/县", "<input name=\"district\" required>") + "</div>"
                + field("详细地址 *", "<input name=\"detail\" required>")
                + "<button class=\"wide\">注 册</button></form>"
                + "<div class=\"alt\">已有账号？<a href=\"/store/login\">直接登录</a></div></div></div>";
        send(x, 200, page("顾客注册 · 云上书阁", session(x), body));
    }

    private static void registerPost(HttpExchange x) throws IOException, SQLException {
        try {
            String loginId = param(x, "login_id");
            String password = param(x, "password");
            Row exists = Db.one("SELECT customer_id FROM customer WHERE login_id=?", loginId);
            if (exists != null) {
                error(x, 400, "注册失败", "该登录账号已被注册，<a href=\"/store/register\">换一个</a>");
                return;
            }
            long id = CustomerService.register(loginId, param(x, "name"), param(x, "email"), param(x, "phone"),
                    param(x, "recipient"), param(x, "addr_phone"), param(x, "province"), param(x, "city"),
                    param(x, "district"), param(x, "detail"), param(x, "postal_code"));
            if (password != null && password.length() >= 6) {
                Db.update("UPDATE customer SET password_hash=? WHERE customer_id=?", Auth.sha256(password), id);
            }
            Session s = session(x);
            if (s == null) s = newSession();
            s.customerId = id;
            s.loginId = loginId;
            s.name = Db.one("SELECT name FROM customer WHERE customer_id=?", id).str("name");
            SESSIONS.put(s.id, s);
            redirectWithCookie(x, "/store/", SESSION_COOKIE + "=" + s.id + "; Path=/store; HttpOnly");
        } catch (SQLException e) {
            error(x, 400, "注册失败", esc(String.valueOf(e.getMessage())));
        }
    }

    private static void logout(HttpExchange x) throws IOException {
        Session s = session(x);
        if (s != null) SESSIONS.remove(s.id);
        redirect(x, "/store/");
    }

    private static void cart(HttpExchange x) throws Exception {
        Session s = session(x);
        String body = cartHtml(s);
        send(x, 200, page("购物车 · 云上书阁", s, body));
    }

    private static String cartHtml(Session s) throws SQLException {
        if (s == null || s.customerId == null) {
            return "<div class=\"empty-box\"><h2>购物车</h2><p>请先登录后再浏览购物车。</p>"
                    + "<p><a class=\"btn primary\" href=\"/store/login\">去登录</a></p></div>";
        }
        if (s.cart.isEmpty()) {
            return "<div class=\"empty-box\"><h2>购物车</h2><p>购物车还是空的，去挑几本好书吧。</p>"
                    + "<p><a class=\"btn primary\" href=\"/store/\">去逛逛</a></p></div>";
        }
        StringBuilder rows = new StringBuilder();
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> e : s.cart.entrySet()) {
            Row b = Db.one("SELECT book_id, title, list_price AS price FROM book WHERE book_id=?", e.getKey());
            if (b == null) continue;
            BigDecimal lineTotal = b.money("price").multiply(BigDecimal.valueOf(e.getValue()));
            total = total.add(lineTotal);
            rows.append("<tr><td><a href=\"/store/detail?id=").append(b.lng("book_id")).append("\">")
                    .append(esc(b.str("title"))).append("</a></td>")
                    .append("<td>¥").append(money(b.money("price"))).append("</td>")
                    .append("<td class=\"qcell\"><form method=\"post\" action=\"/store/cart/update\">"
                            + "<input type=\"hidden\" name=\"book_id\" value=\"" + b.lng("book_id") + "\">"
                            + "<input type=\"number\" name=\"qty\" value=\"" + e.getValue()
                            + "\" min=\"1\" max=\"99\" class=\"qty-s\"><button class=\"qty-btn\">更新</button></form></td>")
                    .append("<td>¥").append(money(lineTotal)).append("</td>")
                    .append("<td class=\"op\"><a href=\"/store/cart/remove?book_id=").append(b.lng("book_id"))
                    .append("\">移除</a></td></tr>");
        }
        List<Row> addrs = Db.query("SELECT * FROM customer_address WHERE customer_id=? ORDER BY is_default DESC",
                s.customerId);
        StringBuilder addrOpts = new StringBuilder();
        for (Row a : addrs) {
            addrOpts.append("<option value=\"").append(a.lng("address_id")).append("\">")
                    .append(esc(a.str("province") + a.str("city") + a.str("district") + " " + a.str("detail")))
                    .append(" — ").append(esc(a.str("recipient"))).append("</option>");
        }
        return "<section class=\"section\">" + sectionHead("CHECKOUT / 02", "我的购物车", "结账时将按客户等级自动计算折扣")
                + "<table class=\"tbl\"><tr><th>图书</th><th>单价</th><th>数量</th><th>小计</th><th></th></tr>"
                + rows + "<tr class=\"sum\"><td colspan=\"3\">订单小计</td><td class=\"total\">¥"
                + money(total) + "</td><td></td></tr></table>"
                + "<form class=\"checkout paper\" method=\"post\" action=\"/store/checkout\">"
                + "<div class=\"sec\">收货地址</div>"
                + (addrs.isEmpty() ? "<div class=\"hint\">暂无收货地址，请在下方填写新地址。</div>"
                : field("已有地址", "<select name=\"address_id\">" + addrOpts + "</select>"))
                + "<div class=\"sec\">或填写新地址</div>"
                + "<div class=\"two\">" + field("收货人", "<input name=\"recipient\" placeholder=\"请输入姓名\">")
                + field("收货电话", "<input name=\"addr_phone\" placeholder=\"请输入手机号\">") + "</div>"
                + "<div class=\"three\">" + field("省", "<input name=\"province\" placeholder=\"省\">")
                + field("市", "<input name=\"city\" placeholder=\"市\">")
                + field("区/县", "<input name=\"district\" placeholder=\"区/县\">") + "</div>"
                + field("详细地址", "<input name=\"detail\" placeholder=\"街道、门牌号\">")
                + field("订单备注", "<textarea name=\"remark\" placeholder=\"可选\"></textarea>")
                + "<button class=\"wide\">提交订单</button></form></section>";
    }

    private static void addCart(HttpExchange x) throws Exception {
        Session s = session(x);
        if (s == null) s = newSession();
        long bookId = longParam(x, "book_id");
        int qty = Math.max(1, intParam(x, "qty", 1));
        s.cart.merge(bookId, qty, Integer::sum);
        SESSIONS.put(s.id, s);
        String target = "/store/cart";
        if (x.getRequestHeaders().getFirst("Referer") != null && !blank(param(x, "book_id"))) {
            target = "/store/detail?id=" + bookId + "&added=1";
        }
        redirectWithCookie(x, target, SESSION_COOKIE + "=" + s.id + "; Path=/store; HttpOnly");
    }

    /** 修改购物车中某本书的数量（数量≤0 视为移除，上限 99）。 */
    private static void updateCart(HttpExchange x) throws Exception {
        Session s = session(x);
        if (s != null) {
            long bookId = longParam(x, "book_id");
            int qty = intParam(x, "qty", 0);
            if (s.cart.containsKey(bookId)) {
                if (qty <= 0) {
                    s.cart.remove(bookId);
                } else {
                    s.cart.put(bookId, Math.min(qty, 99));
                }
            }
            SESSIONS.put(s.id, s);
        }
        redirect(x, "/store/cart");
    }

    private static void removeCart(HttpExchange x) throws Exception {
        Session s = session(x);
        if (s != null) {
            s.cart.remove(longParam(x, "book_id"));
            SESSIONS.put(s.id, s);
        }
        redirect(x, "/store/cart");
    }

    private static void checkout(HttpExchange x) throws Exception {
        Session s = session(x);
        if (s == null || s.customerId == null) {
            redirect(x, "/store/login");
            return;
        }
        if (s.cart.isEmpty()) {
            redirect(x, "/store/cart");
            return;
        }
        Long addressId = longOrNull(param(x, "address_id"));
        String recipient = param(x, "recipient");
        if (addressId == null && !blank(recipient)) {
            try {
                addressId = CustomerService.createAddress(s.customerId, recipient, param(x, "addr_phone"),
                        param(x, "province"), param(x, "city"), param(x, "district"), param(x, "detail"),
                        param(x, "postal_code"), true);
            } catch (SQLException ignored) {
                // 地址创建失败时，若已有地址则回退到默认地址
                List<Row> addrs = Db.query("SELECT address_id FROM customer_address WHERE customer_id=?"
                        + " ORDER BY is_default DESC, address_id LIMIT 1", s.customerId);
                if (!addrs.isEmpty()) addressId = Long.parseLong(String.valueOf(addrs.get(0).get("address_id")));
            }
        }
        if (addressId == null) {
            error(x, 400, "缺少收货地址", "请选择或填写收货地址后重新提交。<a href=\"/store/cart\">返回购物车</a>");
            return;
        }
        List<long[]> items = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : s.cart.entrySet()) {
            items.add(new long[]{e.getKey(), e.getValue()});
        }
        long orderId = OrderService.place(s.customerId, addressId, items, param(x, "remark"));
        s.cart.clear();
        redirect(x, "/store/orders?ok=" + orderId);
    }

    private static void orders(HttpExchange x) throws Exception {
        Session s = session(x);
        if (s == null || s.customerId == null) {
            redirect(x, "/store/login");
            return;
        }
        List<Row> os = Db.query("SELECT o.*, (SELECT COALESCE(SUM(p.amount),0) FROM payment p" +
                " WHERE p.order_id=o.order_id AND p.status='SUCCESS') AS paid_amount" +
                " FROM v_order_summary o WHERE o.customer_id=? ORDER BY o.order_id DESC", s.customerId);
        Row cust = Db.one("SELECT balance, overdraft_limit FROM v_customer_account WHERE customer_id=?", s.customerId);
        String balanceNote = cust == null ? "" : "<p class=\"muted\">账户余额 ¥" + money(cust.money("balance"))
                + " · 可透支 ¥" + money(cust.money("overdraft_limit")) + "</p>";
        String flash = "";
        if (!blank(param(x, "ok"))) {
            Row created = Db.one("SELECT order_no FROM sales_order WHERE order_id=? AND customer_id=?",
                    longParam(x, "ok"), s.customerId);
            if (created != null) {
                flash = "<div class=\"flash\">下单成功！订单号 <b>" + esc(created.str("order_no"))
                        + "</b>，请在下方完成支付。</div>";
            }
        } else if ("1".equals(param(x, "paid"))) {
            flash = "<div class=\"flash\">支付成功！款项已计入账户余额，书店发货时自动结算。</div>";
        }
        StringBuilder html = new StringBuilder(sectionHead("MY ORDERS / 03", "我的订单", "订单状态与支付记录一目了然"))
                .append(flash)
                .append(balanceNote == null || balanceNote.isEmpty() ? "" : "<div class=\"paper\">" + balanceNote + "</div>");
        if (os.isEmpty()) {
            html.append("<div class=\"empty\">还没有订单，<a href=\"/store/\">去挑几本书</a>。</div>");
        }
        for (Row o : os) {
            long oid = o.lng("order_id");
            String status = o.str("status");
            boolean cancelled = "CANCELLED".equals(status);
            boolean isSettled = "SETTLED".equals(o.str("payment_status"));
            BigDecimal paid = o.money("paid_amount");
            boolean paidEnough = paid.signum() > 0 && paid.compareTo(o.money("total_amount")) >= 0;
            boolean payable = !cancelled && !isSettled && !paidEnough
                    && o.money("unsettled_amount").signum() > 0;
            String payBadge = payable
                    ? "<form method=\"post\" action=\"/store/pay\"><input type=\"hidden\" name=\"order_id\" value=\""
                            + oid + "\"><select name=\"method\"><option value=\"ALIPAY\">支付宝</option>"
                            + "<option value=\"WECHAT\">微信支付</option><option value=\"BANK\">银行转账</option></select>"
                            + "<button class=\"btn small\">去支付</button></form>"
                            + "<button class=\"btn small\">去支付</button></form>"
                    : (!cancelled && !isSettled && paidEnough
                            ? "<span class=\"badge info\">已支付 · 待发货</span>"
                            : (isSettled && !cancelled ? "<span class=\"badge ok\">已结清</span>" : ""));
            html.append("<div class=\"order\"><div class=\"order-head\">")
                    .append("<b>").append(esc(o.str("order_no"))).append("</b>")
                    .append("<span class=\"badge ").append(badgeClass(status)).append("\">")
                    .append(esc(Fmt.label(status))).append("</span>")
                    .append("<span class=\"muted\">").append(esc(Fmt.date(o.get("order_date")))).append("</span></div>")
                    .append(orderLines(oid))
                    .append(shipmentLines(oid))
                    .append("<div class=\"order-foot\"><span>应付：<b>¥").append(money(o.money("unsettled_amount")))
                    .append("</b></span><span class=\"muted\">订单总额 ¥").append(money(o.money("total_amount")))
                    .append(" · 已结算 ¥").append(money(o.money("settled_amount"))).append("</span>")
                    .append(payBadge)
                    .append("</div></div>");
        }
        send(x, 200, page("我的订单 · 云上书阁", s, html.toString()));
    }

    /** 订单的发货单信息（承运商、运单号、金额）。 */
    private static String shipmentLines(long orderId) throws SQLException {
        List<Row> ships = Db.query("SELECT shipment_no, carrier, tracking_no, shipment_date, status, amount_charged"
                + " FROM shipment WHERE order_id=? ORDER BY shipment_id", orderId);
        if (ships.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("<div class=\"ships\">");
        for (Row sh : ships) {
            String tracking = blank(sh.str("tracking_no")) ? "" : " · 运单 " + esc(sh.str("tracking_no"));
            sb.append("<div class=\"ship\"><span class=\"ship-tag\">发货</span>")
                    .append("<span>发货单 <b>").append(esc(sh.str("shipment_no"))).append("</b></span>")
                    .append("<span>").append(esc(sh.str("carrier"))).append(tracking).append("</span>")
                    .append("<span class=\"badge info\">").append(esc(Fmt.label(sh.str("status")))).append("</span>")
                    .append("<span class=\"muted\">").append(esc(Fmt.date(sh.get("shipment_date"))))
                    .append(" · 本次结算 ¥").append(money(sh.money("amount_charged"))).append("</span></div>");
        }
        sb.append("</div>");
        return sb.toString();
    }

    private static String orderLines(long orderId) throws SQLException {
        List<Row> lines = Db.query("SELECT ol.quantity, ol.line_amount, b.title, b.list_price AS price FROM order_line ol"
                + " JOIN book b ON b.book_id=ol.book_id WHERE ol.order_id=? ORDER BY ol.line_no", orderId);
        StringBuilder sb = new StringBuilder("<div class=\"lines\">");
        for (Row l : lines) {
            sb.append("<div class=\"line\"><span class=\"lt\">").append(esc(l.str("title"))).append("</span>")
                    .append("<span class=\"lq\">× ").append(l.integer("quantity")).append("</span>")
                    .append("<span class=\"lp\">¥").append(money(l.money("line_amount"))).append("</span></div>");
        }
        sb.append("</div>");
        return sb.toString();
    }

    private static void pay(HttpExchange x) throws Exception {
        Session s = session(x);
        if (s == null || s.customerId == null) {
            redirect(x, "/store/login");
            return;
        }
        long orderId = longParam(x, "order_id");
        Row o = Db.one("SELECT * FROM v_order_summary WHERE order_id=? AND customer_id=?", orderId, s.customerId);
        if (o == null) {
            error(x, 404, "订单不存在", "<a href=\"/store/orders\">返回我的订单</a>");
            return;
        }
        BigDecimal amount = o.money("unsettled_amount");
        if (amount.signum() <= 0) {
            redirect(x, "/store/orders");
            return;
        }
        String method = blank(param(x, "method")) ? "ALIPAY" : param(x, "method");
        CustomerService.pay(s.customerId, orderId, amount, method, "WEB-" + System.currentTimeMillis(), 2L);
        redirect(x, "/store/orders?paid=1");
    }

    // ------------------------------------------------------------------ 数据

    private static List<Row> queryBooks(String q) throws SQLException {
        StringBuilder sql = new StringBuilder(
                "SELECT b.book_id, b.title, b.subtitle, b.isbn, b.list_price, b.sale_status, b.book_type,"
                        + " p.name AS publisher_name,"
                        + " (SELECT a.name FROM book_author ba JOIN author a ON a.author_id=ba.author_id"
                        + " WHERE ba.book_id=b.book_id ORDER BY ba.author_order LIMIT 1) AS author,"
                        + " (SELECT GROUP_CONCAT(k.keyword SEPARATOR ' · ') FROM book_keyword bk"
                        + " JOIN keyword k ON k.keyword_id=bk.keyword_id WHERE bk.book_id=b.book_id) AS cats,"
                        + " (SELECT COALESCE(SUM(available_qty),0) FROM inventory i WHERE i.book_id=b.book_id) AS stock"
                        + " FROM book b LEFT JOIN publisher p ON p.publisher_id=b.publisher_id"
                        + " WHERE b.sale_status='ON_SALE'");
        List<Object> args = new ArrayList<>();
        if (!blank(q)) {
            sql.append(" AND (b.title LIKE ? OR b.isbn LIKE ? OR b.subtitle LIKE ?"
                    + " OR EXISTS (SELECT 1 FROM book_author ba JOIN author a ON a.author_id=ba.author_id"
                    + " WHERE ba.book_id=b.book_id AND a.name LIKE ?)"
                    + " OR EXISTS (SELECT 1 FROM book_keyword bk JOIN keyword k ON k.keyword_id=bk.keyword_id"
                    + " WHERE bk.book_id=b.book_id AND k.keyword LIKE ?))");
            String like = "%" + q.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append(" ORDER BY b.book_id");
        return Db.query(sql.toString(), args.toArray());
    }

    // ------------------------------------------------------------------ 基础设施

    private static String page(String title, Session s, String body) {
        String cartCount = s == null || s.cart.isEmpty() ? "" : "<span class=\"count\">" + totalQty(s) + "</span>";
        String user = s != null && s.customerId != null
                ? "<span class=\"hello\">你好，" + esc(s.name) + "</span><a href=\"/store/logout\">退出</a>"
                : "<a href=\"/store/login\">登录</a><a href=\"/store/register\">注册</a>";
        String head = "<header><a class=\"brand\" href=\"/store/\"><span class=\"logo\">书</span>"
                + "<span><b>云上书阁</b><small>YUNSHANG BOOKSTORE</small></span></a>"
                + "<nav><a href=\"/store/\">首页</a><a href=\"/store/cart\">购物车" + cartCount + "</a>"
                + "<a href=\"/store/orders\">我的订单</a>" + user + "</nav></header>";
        String foot = "<footer>云上书阁 · 网上书店管理系统（数据库系统原理课程设计）"
                + "　|　内部业务采用 C/S（员工客户端），顾客端采用 B/S（本网页）</footer>";
        return "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>" + title + "</title>"
                + "<link rel=\"stylesheet\" href=\"/store/assets/store.css\"></head><body>"
                + head + "<main>" + body + "</main>" + foot + "</body></html>";
    }

    /** 统一的分栏标题：小号英文标签 + 中文标题 + 可选的右侧说明。 */
    private static String sectionHead(String kicker, String title, String aside) {
        return "<div class=\"section-head\"><div><span class=\"kicker\">" + kicker + "</span>"
                + "<h2>" + title + "</h2></div>"
                + (blank(aside) ? "" : "<p>" + aside + "</p>") + "</div>";
    }

    /** 书架卡片：服务端只输出语义结构，表现完全交给 store.css。 */
    private static String bookCard(Row b) {
        return "<a class=\"card\" href=\"/store/detail?id=" + b.lng("book_id") + "\">"
                + "<div class=\"cover\"><span class=\"ct\">"
                + esc(shortTitle(b.str("title")))
                + "</span><i class=\"cover-foot\">云上书阁 · BOOK</i></div>"
                + "<div class=\"card-body\"><div class=\"cat\">" + esc(b.str("cats", "")) + "</div>"
                + "<div class=\"title\">" + esc(b.str("title")) + "</div>"
                + "<div class=\"sub\">" + esc(b.str("author", "")) + " · "
                + esc(b.str("publisher_name", "")) + "</div>"
                + "<div class=\"price-row\"><span class=\"price\">¥" + money(b.money("list_price"))
                + "</span><span class=\"stock\">" + stockLabel(b.integer("stock")) + "</span></div>"
                + "</div></a>";
    }

    /** 表单字段：标签与控件成对输出，避免各页面重复样板。 */
    private static String field(String label, String input) {
        return "<label class=\"field\"><span>" + label + "</span>" + input + "</label>";
    }

    private static String chip(String href, String label, boolean active) {
        return "<a class=\"chip" + (active ? " on" : "") + "\" href=\"" + href + "\">" + label + "</a>";
    }

    private static String stockLabel(int stock) {
        if (stock <= 0) return "<span class=\"off\">暂时缺货</span>";
        return "<span class=\"ok\">现货 " + stock + " 册</span>";
    }

    private static int totalQty(Session s) {
        int n = 0;
        for (int v : s.cart.values()) n += v;
        return n;
    }

    private static String badgeClass(String status) {
        if ("PENDING".equals(status) || "BACKORDER".equals(status)) return "warn";
        if ("CANCELLED".equals(status)) return "off";
        if ("SHIPPED".equals(status) || "PARTIALLY_SHIPPED".equals(status)
                || "PROCESSING".equals(status)) return "info";
        return "ok";
    }

    private static void error(HttpExchange x, int code, String title, String detail) throws IOException {
        String body = "<div class=\"empty-box\"><h2>" + esc(title) + "</h2><p>" + detail + "</p></div>";
        send(x, code, page(title + " · 云上书阁", null, body));
    }

    private static void send(HttpExchange x, int code, String html) throws IOException {
        byte[] data = html.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        x.sendResponseHeaders(code, data.length);
        try (OutputStream os = x.getResponseBody()) {
            os.write(data);
        }
    }

    private static void sendCss(HttpExchange x) throws IOException {
        byte[] data = STORE_CSS.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "text/css; charset=UTF-8");
        x.getResponseHeaders().set("Cache-Control", "no-cache");
        x.sendResponseHeaders(200, data.length);
        try (OutputStream os = x.getResponseBody()) {
            os.write(data);
        }
    }

    private static void redirect(HttpExchange x, String location) throws IOException {
        redirectWithCookie(x, location, null);
    }

    private static void redirectWithCookie(HttpExchange x, String location, String cookie) throws IOException {
        x.getResponseHeaders().set("Location", location);
        if (cookie != null) x.getResponseHeaders().add("Set-Cookie", cookie);
        x.sendResponseHeaders(302, -1);
        x.close();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> params(HttpExchange x) {
        Map<String, String> m = PER_REQUEST.get();
        if (m == null) {
            m = new LinkedHashMap<>();
            parseForm(x.getRequestURI().getRawQuery(), m);
        }
        return m;
    }

    private static void loadRequestParams(HttpExchange x) {
        Map<String, String> params = new LinkedHashMap<>();
        parseForm(x.getRequestURI().getRawQuery(), params);
        if ("POST".equalsIgnoreCase(x.getRequestMethod())) {
            try {
                parseForm(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), params);
            } catch (IOException e) {
                System.err.println("body read error: " + e);
            }
        }
        PER_REQUEST.set(params);
    }
    private static String param(HttpExchange x, String name) {
        return params(x).get(name);
    }

    private static long longParam(HttpExchange x, String name) {
        return longOrNull(param(x, name)) == null ? 0L : longOrNull(param(x, name));
    }

    private static int intParam(HttpExchange x, String name, int dflt) {
        try {
            return Integer.parseInt(param(x, name).trim());
        } catch (Exception e) {
            return dflt;
        }
    }

    private static void parseForm(String src, Map<String, String> out) {
        if (src == null || src.isEmpty()) return;
        for (String pair : src.split("&")) {
            int i = pair.indexOf('=');
            String k = i < 0 ? pair : pair.substring(0, i);
            String v = i < 0 ? "" : pair.substring(i + 1);
            try {
                out.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
            } catch (Exception ignored) {
            }
        }
    }

    private static Long longOrNull(String v) {
        try {
            return Long.parseLong(v.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static Session session(HttpExchange x) {
        String cookie = x.getRequestHeaders().getFirst("Cookie");
        if (cookie == null) return null;
        for (String part : cookie.split(";")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length == 2 && SESSION_COOKIE.equals(kv[0])) {
                return SESSIONS.get(kv[1]);
            }
        }
        return null;
    }

    private static Session newSession() {
        Session s = new Session();
        s.id = UUID.randomUUID().toString().replace("-", "");
        SESSIONS.put(s.id, s);
        return s;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String shortTitle(String t) {
        if (t == null) return "";
        String x = t.replaceAll("（.*", "").replaceAll("\\(.*", "").trim();
        return x.length() > 8 ? x.substring(0, 8) : x;
    }

    private static String money(BigDecimal v) {
        return N2.format(v == null ? BigDecimal.ZERO : v);
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    /** 会话。 */
    private static final class Session {
        String id;
        Long customerId;
        String loginId;
        String name;
        final Map<Long, Integer> cart = new LinkedHashMap<>();
    }


    private static final String STORE_CSS = loadStoreCss();

    private static String loadStoreCss() {
        try (java.io.InputStream in = WebServer.class.getResourceAsStream("/web/store.css")) {
            if (in == null) throw new IOException("store.css not found");
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "body{font-family:sans-serif}";
        }
    }
}
