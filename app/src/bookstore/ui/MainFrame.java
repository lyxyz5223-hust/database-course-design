package bookstore.ui;

import bookstore.common.Fmt;
import bookstore.common.Session;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.Map;

/** 内部业务主窗口：左侧导航 + 右侧功能卡片。 */
public final class MainFrame extends JFrame {

    private static final long serialVersionUID = 1L;

    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final Map<String, ModulePanel> panels = new LinkedHashMap<>();
    private final Map<String, NavItem> items = new LinkedHashMap<>();
    private String current;

    public MainFrame() {
        super("网上书店管理系统 — 内部业务端"
                + (Session.realName == null || Session.realName.isEmpty() ? "" : "（" + Session.realName + "）"));
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1280, 800);
        setMinimumSize(new Dimension(1120, 700));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        root.add(buildSidebar(), BorderLayout.WEST);
        content.setBackground(Ui.BG);

        addPanel("catalog", "供书目录", new CatalogPanel());
        addPanel("inventory", "库存管理", new InventoryPanel());
        addPanel("purchase", "采购管理", new PurchasePanel());
        addPanel("customers", "客户管理", new CustomerPanel());
        addPanel("orders", "订单发货", new OrderPanel());
        addPanel("suppliers", "供应商管理", new SupplierPanel());

        root.add(content, BorderLayout.CENTER);
        setContentPane(root);
        show("catalog");
    }

    private void addPanel(String key, String title, ModulePanel panel) {
        panels.put(key, panel);
        content.add(panel, key);
    }

    private JPanel buildSidebar() {
        JPanel side = new JPanel();
        side.setBackground(Ui.SIDEBAR);
        side.setPreferredSize(new Dimension(216, 0));
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setBorder(new EmptyBorder(18, 0, 14, 0));

        JLabel brand = new JLabel("网上书店");
        brand.setForeground(Color.WHITE);
        brand.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 19));
        brand.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel sub = new JLabel("内部业务管理系统");
        sub.setForeground(new Color(0x9CA3AF));
        sub.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        sub.setAlignmentX(Component.CENTER_ALIGNMENT);
        side.add(brand);
        side.add(Box.createVerticalStrut(2));
        side.add(sub);
        side.add(Box.createVerticalStrut(16));

        addNav(side, "catalog", "供书目录", "catalog");
        addNav(side, "inventory", "库存管理", "inventory");
        addNav(side, "purchase", "采购管理", "purchase");
        addNav(side, "customers", "客户管理", "customers");
        addNav(side, "orders", "订单发货", "orders");
        addNav(side, "suppliers", "供应商管理", "suppliers");

        side.add(Box.createVerticalGlue());

        JPanel user = new JPanel();
        user.setOpaque(false);
        user.setLayout(new BoxLayout(user, BoxLayout.Y_AXIS));
        user.setBorder(new EmptyBorder(12, 22, 8, 14));
        JLabel name = new JLabel(Session.realName == null ? "未登录" : Session.realName);
        name.setForeground(Color.WHITE);
        name.setFont(Ui.FONT_BOLD);
        JLabel role = new JLabel(Session.username + " · " + Fmt.label(Session.role));
        role.setForeground(new Color(0x9CA3AF));
        role.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        for (Component c : new Component[]{name, role}) {
            ((JLabel) c).setAlignmentX(Component.LEFT_ALIGNMENT);
            user.add(c);
        }
        side.add(user);

        JButton store = new JButton("打开顾客商城");
        store.setAlignmentX(Component.CENTER_ALIGNMENT);
        store.setFont(Ui.FONT);
        store.setForeground(Color.WHITE);
        store.setBackground(new Color(0x374151));
        store.setBorder(new EmptyBorder(8, 12, 8, 12));
        store.setFocusPainted(false);
        store.setMaximumSize(new Dimension(184, 34));
        store.addActionListener(e -> openStore());
        side.add(store);
        side.add(Box.createVerticalStrut(6));

        JButton logout = new JButton("退出登录");
        logout.setAlignmentX(Component.CENTER_ALIGNMENT);
        logout.setFont(Ui.FONT);
        logout.setForeground(new Color(0xFCA5A5));
        logout.setBackground(Ui.SIDEBAR);
        logout.setBorder(new EmptyBorder(6, 12, 6, 12));
        logout.setFocusPainted(false);
        logout.setMaximumSize(new Dimension(184, 30));
        logout.addActionListener(e -> {
            if (Ui.confirm(this, "确定退出当前账号？")) {
                dispose();
                new LoginFrame().setVisible(true);
            }
        });
        side.add(logout);
        return side;
    }

    private void addNav(JPanel side, String key, String title, String feature) {
        NavItem item = new NavItem(title, () -> {
            if (!Session.can(feature)) {
                Ui.info(this, "当前角色无权访问「" + title + "」");
                return;
            }
            show(key);
        });
        items.put(key, item);
        side.add(item);
        side.add(Box.createVerticalStrut(2));
    }

    private void show(String key) {
        ModulePanel p = panels.get(key);
        if (p == null) return;
        cards.show(content, key);
        current = key;
        for (Map.Entry<String, NavItem> e : items.entrySet()) {
            e.getValue().setSelected(e.getKey().equals(key));
        }
        p.refresh();
    }

    private void openStore() {
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create("http://localhost:8080/store/"));
        } catch (Exception e) {
            Ui.info(this, "请在浏览器中访问 http://localhost:8080/store/");
        }
    }

    /** 左栏导航项。 */
    private static final class NavItem extends JPanel {
        private static final long serialVersionUID = 1L;
        private static final Color HOVER = new Color(0x374151);
        private static final Color SELECTED = new Color(0x2563EB);
        private final JLabel label;
        private boolean selected;

        NavItem(String text, Runnable onClick) {
            super(new BorderLayout());
            setBackground(Ui.SIDEBAR);
            setMaximumSize(new Dimension(216, 42));
            setPreferredSize(new Dimension(216, 42));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            label = new JLabel(text);
            label.setForeground(new Color(0xD1D5DB));
            label.setFont(Ui.FONT);
            label.setBorder(new EmptyBorder(0, 26, 0, 10));
            add(label, BorderLayout.CENTER);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    onClick.run();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    if (!selected) setBackground(HOVER);
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    if (!selected) setBackground(Ui.SIDEBAR);
                }
            });
        }

        void setSelected(boolean s) {
            selected = s;
            setBackground(s ? SELECTED : Ui.SIDEBAR);
            label.setForeground(Color.WHITE);
            repaint();
        }
    }
}
