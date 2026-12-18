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
            grid.append("<a class=\"card\" href=\"/store/detail?id=").append(b.lng("book_id")).append("\">")
                    .append("<div class=\"cover\"><span class=\"ct\">")
                    .append(esc(shortTitle(b.str("title"))))
                    .append("</span><i class=\"cover-foot\">云上书阁 · BOOK</i></div>")
                    .append("<div class=\"card-body\"><div class=\"cat\">").append(esc(b.str("cats", "")))
                    .append("</div><div class=\"title\">").append(esc(b.str("title"))).append("</div>")
                    .append("<div class=\"sub\">").append(esc(b.str("author", ""))).append(" · ")
                    .append(esc(b.str("publisher_name", ""))).append("</div>")
                    .append("<div class=\"price-row\"><span class=\"price\">¥").append(money(b.money("list_price")))
                    .append("</span><span class=\"stock\">").append(stockLabel(b.integer("stock"))).append("</span></div>")
                    .append("</div></a>");
        }

        String body = "<section class=\"hero\"><div class=\"hero-txt\"><div class=\"eyebrow\">YUNSHANG BOOKSTORE · 云上书阁</div>"
                + "<h1>开一卷书，借一寸光</h1><p>文学、社科、计算机、经管、少儿与学术图书，正品保障，支持在线支付与快速配送。</p>"
                + "<form class=\"search\" action=\"/store/\" method=\"get\"><input name=\"q\" value=\"" + esc(q)
                + "\" placeholder=\"搜索书名 / ISBN / 作者\"><button>搜索</button></form>"
                + "<div class=\"stats\"><span>正版精选<b>SELECTED</b></span><span>安心支付<b>SECURE</b></span>"
                + "<span>快捷配送<b>DELIVERY</b></span></div></div></section>"
                + "<div class=\"section-head\"><h2>书架精选</h2><p>每一本都值得慢慢读</p></div>"
                + "<div class=\"chips\">" + chips + "</div>"
                + "<div class=\"grid\">" + grid + "</div>";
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
        String body = "<div class=\"crumb\"><a href=\"/store/\">首页</a> / " + esc(b.str("title")) + "</div>"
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
                + "<h2>欢迎回来</h2><p class=\"auth-sub\">登录云上书阁，继续你的阅读旅程</p>"
                + "<form method=\"post\" action=\"/store/login\">"
                + "<label>登录账号<input name=\"login_id\" required placeholder=\"请输入账号\"></label>"
                + "<label>密码<input name=\"password\" type=\"password\" required placeholder=\"请输入密码\"></label>"
                + "<div class=\"hint\">演示账号：zhangsan / demo123（注册新用户后默认密码 demo123）</div>"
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
                + "<h2>创建账号</h2><p class=\"auth-sub\">注册后即可在线购书、在线支付并查看自己的订单</p>"
                + "<form method=\"post\" action=\"/store/register\">"
                + "<div class=\"two\"><label>登录账号 *<input name=\"login_id\" required></label>"
                + "<label>密码 *<input name=\"password\" type=\"password\" required minlength=\"6\"></label></div>"
                + "<div class=\"two\"><label>姓名 *<input name=\"name\" required></label>"
                + "<label>手机号<input name=\"phone\"></label></div>"
                + "<div class=\"two\"><label>邮箱<input name=\"email\"></label>"
                + "<label>邮编<input name=\"postal_code\"></label></div>"
                + "<div class=\"sec\">收货信息</div>"
                + "<div class=\"two\"><label>收货人 *<input name=\"recipient\" required></label>"
                + "<label>收货电话 *<input name=\"addr_phone\" required></label></div>"
                + "<div class=\"three\"><label>省 *<input name=\"province\" required></label>"
                + "<label>市 *<input name=\"city\" required></label>"
                + "<label>区/县<input name=\"district\" required></label></div>"
                + "<label>详细地址 *<input name=\"detail\" required></label>"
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
                    .append("<td>").append(e.getValue()).append("</td>")
                    .append("<td>¥").append(money(lineTotal)).append("</td>")
                    .append("<td class=\"op\"><a href=\"/store/cart/remove?book_id=").append(b.lng("book_id"))
                    .append("\">移除</a></td></tr>");
        }
        List<Row> addrs = Db.query("SELECT * FROM customer_address WHERE customer_id=? ORDER BY is_default DESC",
                s.customerId);
        StringBuilder addrOpts = new StringBuilder();
        for (Row a : addrs) {
            addrOpts.append("<option value=\"").append(a.lng("address_id")).append("\">")
                    .append(esc(a.str("province") + a.str("city") + a.str("district") + a.str("detail_address")))
                    .append(" — ").append(esc(a.str("recipient"))).append("</option>");
        }
        return "<div class=\"section-head\"><h2>我的购物车</h2><p>结账时将按客户等级自动计算折扣</p></div>"
                + "<table class=\"tbl\"><tr><th>图书</th><th>单价</th><th>数量</th><th>小计</th><th></th></tr>"
                + rows + "<tr class=\"sum\"><td colspan=\"3\">订单小计</td><td class=\"total\">¥"
                + money(total) + "</td><td></td></tr></table>"
                + "<form class=\"checkout paper\" method=\"post\" action=\"/store/checkout\">"
                + "<div class=\"sec\">收货地址</div>"
                + (addrs.isEmpty() ? "<div class=\"hint\">暂无收货地址，请在下方填写新地址。</div>"
                : "<select name=\"address_id\">" + addrOpts + "</select>")
                + "<div class=\"sec\">或填写新地址</div>"
                + "<div class=\"two\"><input name=\"recipient\" placeholder=\"收货人\"><input name=\"addr_phone\" placeholder=\"收货电话\"></div>"
                + "<div class=\"three\"><input name=\"province\" placeholder=\"省\"><input name=\"city\" placeholder=\"市\">"
                + "<input name=\"district\" placeholder=\"区/县\"></div>"
                + "<input name=\"detail\" placeholder=\"详细地址\">"
                + "<textarea name=\"remark\" placeholder=\"订单备注（可选）\"></textarea>"
                + "<button class=\"wide\">提交订单</button></form>";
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
            target = "/store/detail?id=" + bookId;
        }
        redirectWithCookie(x, target, SESSION_COOKIE + "=" + s.id + "; Path=/store; HttpOnly");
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
        StringBuilder html = new StringBuilder("<div class=\"section-head\"><h2>我的订单</h2>"
                + "<p>订单状态与支付记录一目了然</p></div>")
                .append(balanceNote == null || balanceNote.isEmpty() ? "" : "<div class=\"paper\">" + balanceNote + "</div>");
        if (os.isEmpty()) {
            html.append("<div class=\"empty\">还没有订单，<a href=\"/store/\">去挑几本书</a>。</div>");
        }
        for (Row o : os) {
            long oid = o.lng("order_id");
            BigDecimal paid = o.money("paid_amount");
            boolean settled = paid.signum() > 0 && paid.compareTo(o.money("total_amount")) >= 0;
            boolean payable = !settled && o.money("unsettled_amount").signum() > 0
                    && !"CANCELLED".equals(o.str("status"));
            html.append("<div class=\"order\"><div class=\"order-head\">")
                    .append("<b>").append(esc(o.str("order_no"))).append("</b>")
                    .append("<span class=\"badge ").append(badgeClass(o.str("status"))).append("\">")
                    .append(esc(Fmt.label(o.str("status")))).append("</span>")
                    .append("<span class=\"muted\">").append(esc(o.str("order_date").toString())).append("</span></div>")
                    .append(orderLines(oid))
                    .append("<div class=\"order-foot\"><span>应付：<b>¥").append(money(o.money("unsettled_amount")))
                    .append("</b></span><span class=\"muted\">订单总额 ¥").append(money(o.money("total_amount")))
                    .append(" · 已结算 ¥").append(money(o.money("settled_amount"))).append("</span>")
                    .append(payable ? "<form method=\"post\" action=\"/store/pay\"><input type=\"hidden\" name=\"order_id\" value=\""
                            + oid + "\"><select name=\"method\"><option value=\"ALIPAY\">支付宝</option>"
                            + "<option value=\"WECHAT\">微信支付</option><option value=\"BANK\">银行转账</option></select>"
                            + "<button class=\"btn small\">去支付</button></form>"
                            : settled ? "<span class=\"badge info\">已支付 · 待发货</span>" : "")
                    .append("</div></div>");
        }
        send(x, 200, page("我的订单 · 云上书阁", s, html.toString()));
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
        redirect(x, "/store/orders");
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
                + "<title>" + title + "</title><style>" + CSS + "</style></head><body>"
                + head + "<main>" + body + "</main>" + foot + "</body></html>";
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
        if ("PENDING_PAYMENT".equals(status) || "AWAITING_STOCK".equals(status) || "BACKORDER".equals(status)) return "warn";
        if ("CANCELLED".equals(status)) return "off";
        if ("SHIPPED".equals(status)) return "info";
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

    private static final String CSS = String.join("",
            ":root{--ink:#17241f;--green:#1d6b54;--green-d:#145442;--muted:#66736e;--line:#e3e8e5;--surface:#f7f9f8}",
            "*{box-sizing:border-box}html{scroll-behavior:smooth}",
            "body{margin:0;min-height:100vh;background:#fff;color:var(--ink);font:14px/1.7 -apple-system,BlinkMacSystemFont,'Segoe UI','PingFang SC','Microsoft YaHei',sans-serif}",
            "a{color:inherit;text-decoration:none}a:hover{color:var(--green)}",
            "header{position:sticky;top:0;z-index:20;display:flex;align-items:center;justify-content:space-between;gap:20px;min-height:62px;padding:0 clamp(18px,5vw,56px);background:#fff;border-bottom:1px solid var(--line)}",
            ".brand{display:flex;align-items:center;gap:10px}",
            ".logo{width:30px;height:30px;border:1px solid var(--green);color:var(--green);display:grid;place-items:center;font:17px 'Songti SC',Georgia,serif}",
            ".brand b{display:block;font:500 16px/1.3 'Songti SC',Georgia,serif;letter-spacing:1px}",
            ".brand small{display:block;font-size:8px;letter-spacing:2px;color:var(--muted)}",
            "nav{display:flex;align-items:center;gap:2px;flex-wrap:wrap}",
            "nav a{padding:8px 12px;font-size:13px;color:var(--ink)}",
            "nav a:hover{color:var(--green)}",
            ".hello{color:var(--muted);font-size:12px;padding-left:4px}",
            ".count{display:inline-grid;place-items:center;min-width:17px;height:17px;padding:0 4px;margin-left:4px;border-radius:50%;background:var(--green);color:#fff;font-size:10px;vertical-align:1px}",
            "main{max-width:1180px;margin:0 auto;padding:40px 24px 72px}",
            ".hero{padding:56px 52px;border:1px solid var(--line);background:#fff}",
            ".eyebrow{display:block;font-size:11px;letter-spacing:3px;color:var(--green);margin-bottom:18px}",
            ".hero h1{margin:0 0 16px;font:500 clamp(30px,4vw,42px)/1.3 'Songti SC',Georgia,serif;letter-spacing:2px}",
            ".hero p{margin:0 0 28px;color:var(--muted);font-size:14px;max-width:620px;line-height:1.9}",
            ".search{display:flex;max-width:520px;border:1px solid var(--line)}",
            ".search input{flex:1;min-width:0;border:0;background:#fff;padding:12px 14px;font-size:14px;color:var(--ink);outline:none}",
            ".search input:focus{outline:1px solid var(--green);outline-offset:-1px}",
            ".search button{border:0;padding:12px 28px;background:var(--green);color:#fff;font-size:14px;cursor:pointer}",
            ".search button:hover{background:var(--green-d);color:#fff}",
            ".stats{display:flex;gap:40px;margin-top:36px;padding-top:18px;border-top:1px solid var(--line);flex-wrap:wrap}",
            ".stats span{font-size:11px;letter-spacing:1px;color:var(--muted)}",
            ".stats b{display:block;margin-top:2px;font:500 17px Georgia,serif;color:var(--ink);letter-spacing:1px}",
            ".section-head{display:flex;align-items:baseline;justify-content:space-between;gap:16px;margin:48px 0 18px}",
            ".section-head h2{margin:0;font:500 22px 'Songti SC',Georgia,serif;letter-spacing:1px}",
            ".section-head p{margin:0;color:var(--muted);font-size:12px}",
            ".chips{display:flex;gap:8px;flex-wrap:wrap;margin-bottom:24px}",
            ".chip{padding:7px 16px;border:1px solid var(--line);background:#fff;color:var(--muted);font-size:12px}",
            ".chip:hover{border-color:var(--green);color:var(--green)}",
            ".chip.on{background:var(--green);color:#fff;border-color:var(--green)}",
            ".grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(190px,1fr));gap:24px}",
            ".card{display:block;background:#fff;border:1px solid var(--line);color:var(--ink);overflow:hidden}",
            ".card:hover{border-color:var(--green);color:var(--ink)}",
            ".cover{position:relative;height:208px;display:flex;align-items:center;justify-content:center;padding:22px;background:var(--surface);border-bottom:1px solid var(--line)}",
            ".ct{font:500 18px/1.6 'Songti SC',Georgia,serif;letter-spacing:1px;text-align:center;color:var(--green)}",
            ".cover-foot{position:absolute;bottom:14px;left:0;right:0;font:normal 9px Georgia,serif;letter-spacing:2px;text-align:center;color:var(--muted)}",
            ".card-body{padding:16px}",
            ".cat{display:inline-block;font-size:10px;letter-spacing:1px;color:var(--green);max-width:100%;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}",
            ".title{font-size:14px;font-weight:600;margin:8px 0 4px;line-height:1.5;height:42px;overflow:hidden}",
            ".sub{font-size:11px;color:var(--muted);height:18px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}",
            ".price-row{display:flex;justify-content:space-between;align-items:center;margin-top:14px;padding-top:12px;border-top:1px solid var(--line)}",
            ".price{color:var(--green);font:600 17px Georgia,serif}.price.large{font-size:26px}",
            ".stock{font-size:11px}.ok{color:var(--green)}.off{color:var(--muted)}",
            ".crumb{font-size:12px;color:var(--muted);margin:0 0 20px}",
            ".detail{display:grid;grid-template-columns:280px 1fr;gap:48px;background:#fff;border:1px solid var(--line);padding:40px}",
            ".detail-cover{position:relative;height:360px;display:flex;align-items:center;justify-content:center;padding:24px;background:var(--surface);border:1px solid var(--line)}",
            ".detail-cover .ct{font-size:24px}",
            ".detail-info h1{margin:0 0 8px;font:500 30px/1.35 'Songti SC',Georgia,serif;letter-spacing:1px}",
            ".detail-info .sub{color:var(--muted);font-size:13px;height:auto;margin:0 0 20px}",
            ".meta{font-size:13px;margin:10px 0;color:var(--ink)}.meta span{display:inline-block;width:68px;color:var(--muted)}",
            ".comp{margin:6px 0 0;padding-left:18px;font-size:13px;color:var(--ink)}",
            ".tags{margin:18px 0;display:flex;flex-wrap:wrap;gap:8px}",
            ".tag{border:1px solid var(--line);color:var(--green);font-size:11px;padding:2px 10px}",
            ".buy{display:flex;align-items:center;gap:12px;margin:24px 0 18px}",
            ".qty{width:76px;padding:10px;border:1px solid var(--line);background:#fff;text-align:center;font-size:14px;color:var(--ink);outline:none}",
            ".qty:focus{border-color:var(--green)}",
            ".btn{display:inline-block;padding:11px 24px;border:1px solid var(--green);background:#fff;color:var(--green);font-size:13px;cursor:pointer;text-align:center}",
            ".btn:hover{background:var(--green);color:#fff}",
            ".btn.primary{background:var(--green);color:#fff}",
            ".btn.primary:hover{background:var(--green-d);color:#fff}",
            ".btn.small{padding:7px 14px;font-size:12px}",
            ".desc{font-size:13px;color:var(--muted);line-height:1.9;border-top:1px solid var(--line);padding-top:18px;white-space:pre-wrap}",
            ".off-tip{color:var(--green);font-weight:600;margin:18px 0}",
            ".paper{background:#fff;border:1px solid var(--line);padding:22px 26px}",
            ".tbl{width:100%;border-collapse:collapse;background:#fff;border:1px solid var(--line);margin-bottom:22px}",
            ".tbl th,.tbl td{padding:14px 16px;text-align:left;font-size:14px;border-bottom:1px solid var(--line)}",
            ".tbl th{background:var(--surface);color:var(--muted);font-size:11px;letter-spacing:1px}",
            ".tbl .op a{color:var(--green);font-size:12px}",
            ".tbl .sum td{padding:16px;font-size:13px;color:var(--muted)}",
            ".total{color:var(--green);font:600 19px Georgia,serif}",
            ".checkout label{display:block;font-size:12px;color:var(--muted);margin:0 0 5px}",
            ".checkout input,.checkout select,.checkout textarea{display:block;width:100%;padding:10px 12px;border:1px solid var(--line);background:#fff;font-size:14px;color:var(--ink);margin-bottom:12px;outline:none}",
            ".checkout input:focus,.checkout select:focus,.checkout textarea:focus{border-color:var(--green)}",
            ".checkout textarea{min-height:66px;resize:vertical}",
            ".two{display:grid;grid-template-columns:1fr 1fr;gap:12px}.three{display:grid;grid-template-columns:1fr 1fr 1fr;gap:12px}",
            ".sec{font:500 13px 'Songti SC',Georgia,serif;color:var(--ink);margin:20px 0 10px;padding-left:10px;border-left:3px solid var(--green)}",
            ".wide{display:block;width:100%;padding:13px;border:0;background:var(--green);color:#fff;font-size:15px;cursor:pointer}",
            ".wide:hover{background:var(--green-d);color:#fff}",
            ".hint{font-size:12px;color:var(--muted);margin:4px 0 12px}",
            ".auth{max-width:780px;margin:40px auto}",
            ".auth-card{background:#fff;border:1px solid var(--line);padding:40px 44px}",
            ".auth-card h2{margin:0 0 6px;font:500 26px 'Songti SC',Georgia,serif;letter-spacing:1px}",
            ".auth-sub{color:var(--muted);font-size:13px;margin:0 0 24px}",
            ".auth-card label{display:block;font-size:12px;color:var(--muted);margin:10px 0 5px}",
            ".auth-card input,.auth-card select{display:block;width:100%;padding:10px 12px;border:1px solid var(--line);background:#fff;font-size:14px;color:var(--ink);outline:none}",
            ".auth-card input:focus{border-color:var(--green)}",
            ".auth-card button{margin-top:18px}",
            ".alt{margin-top:20px;font-size:13px;color:var(--muted);text-align:center}",
            ".empty-box{max-width:520px;margin:60px auto;background:#fff;border:1px solid var(--line);padding:48px;text-align:center}",
            ".empty-box h2{margin:0 0 10px;font:500 24px 'Songti SC',Georgia,serif}.empty-box p{color:var(--muted)}",
            ".empty{background:#fff;border:1px dashed var(--line);padding:40px;text-align:center;color:var(--muted)}",
            ".order{background:#fff;border:1px solid var(--line);padding:20px 24px;margin-bottom:16px}",
            ".order-head{display:flex;gap:14px;align-items:center;font-size:14px;padding-bottom:12px;border-bottom:1px solid var(--line)}",
            ".badge{padding:2px 10px;border:1px solid currentColor;font-size:11px;letter-spacing:1px}",
            ".badge.ok{color:var(--green)}.badge.warn{color:#8a6d1f}",
            ".badge.info{color:#2c5b92}.badge.off{color:var(--muted)}",
            ".muted{color:var(--muted);font-size:12px}",
            ".lines{margin:14px 0}.line{display:flex;align-items:center;font-size:13px;padding:5px 0;color:var(--ink)}",
            ".lt{flex:1}.lq{width:80px;color:var(--muted)}.lp{width:110px;text-align:right;font-weight:600}",
            ".order-foot{display:flex;align-items:center;gap:16px;justify-content:flex-end;padding-top:12px;border-top:1px solid var(--line);font-size:14px}",
            ".order-foot form{display:flex;gap:8px;margin:0}",
            ".order-foot select{padding:7px 10px;border:1px solid var(--line);background:#fff;font-size:13px;color:var(--ink)}",
            "footer{text-align:center;color:var(--muted);font-size:11px;letter-spacing:1px;padding:24px 0 40px;border-top:1px solid var(--line)}",
            "@media(max-width:840px){main{padding:24px 16px 60px}header{padding:0 16px}.hero{padding:32px 22px}.hero h1{font-size:30px}.stats{gap:20px}.detail{grid-template-columns:1fr;padding:24px;gap:28px}.detail-cover{height:280px}.two,.three{grid-template-columns:1fr}.auth-card{padding:28px 22px}nav a{padding:6px 8px;font-size:12px}.hello{display:none}}");
}
