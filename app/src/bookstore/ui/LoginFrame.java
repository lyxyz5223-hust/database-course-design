package bookstore.ui;

import bookstore.common.Auth;
import bookstore.common.Db;
import bookstore.common.Db.Row;
import bookstore.common.Session;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;

/** 员工登录（C/S 端入口）。 */
public final class LoginFrame extends JFrame {

    private static final long serialVersionUID = 1L;

    private final JTextField username = Ui.field(18);
    private final JPasswordField password = new JPasswordField(18);
    private final JLabel error = new JLabel(" ");

    public LoginFrame() {
        super("网上书店管理系统 — 内部业务端");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(880, 540);
        setMinimumSize(new Dimension(820, 500));
        setLocationRelativeTo(null);
        setContentPane(build());
        getRootPane().setDefaultButton(loginButton);
        Ui.center(this);
        javax.swing.event.DocumentListener clearError = new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { error.setText(" "); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { error.setText(" "); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { error.setText(" "); }
        };
        username.getDocument().addDocumentListener(clearError);
        password.getDocument().addDocumentListener(clearError);
        SwingUtilities.invokeLater(username::requestFocusInWindow);
    }

    private JButton loginButton;

    private JPanel build() {
        JPanel root = new JPanel(new GridLayout(1, 2));

        // ---- 品牌区 ----
        JPanel brand = Ui.gradientPanel();
        brand.setLayout(new BoxLayout(brand, BoxLayout.Y_AXIS));
        brand.setBorder(new EmptyBorder(48, 44, 40, 44));

        JLabel name = new JLabel("网上书店管理系统");
        name.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 28));
        name.setForeground(Color.WHITE);
        name.setAlignmentX(LEFT_ALIGNMENT);
        JLabel en = new JLabel("Online Book Store Management System");
        en.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        en.setForeground(new Color(0xDBEAFE));
        en.setAlignmentX(LEFT_ALIGNMENT);

        brand.add(name);
        brand.add(Box.createVerticalStrut(6));
        brand.add(en);
        brand.add(Box.createVerticalStrut(36));

        String[] lines = {
                "内部业务：C/S 模式 · Java Swing + JDBC",
                "顾客商城：B/S 模式 · 浏览器网上订书",
                "数据底座：30 表 / 14 视图 / 15 存储过程",
                "业务规则：全部下沉到数据库端",
        };
        for (String s : lines) {
            JLabel l = new JLabel("•  " + s);
            l.setFont(Ui.FONT);
            l.setForeground(new Color(0xEFF6FF));
            l.setAlignmentX(LEFT_ALIGNMENT);
            brand.add(l);
            brand.add(Box.createVerticalStrut(10));
        }
        brand.add(Box.createVerticalGlue());
        JLabel foot = new JLabel("华中科技大学 · 软件学院 · 数据库系统原理课程设计");
        foot.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        foot.setForeground(new Color(0xBFDBFE));
        foot.setAlignmentX(LEFT_ALIGNMENT);
        brand.add(foot);

        // ---- 登录区 ----
        JPanel form = new JPanel();
        form.setBackground(Color.WHITE);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(new EmptyBorder(70, 56, 40, 56));

        JLabel title = new JLabel("员工登录");
        title.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 22));
        title.setForeground(Ui.DARK);
        title.setAlignmentX(LEFT_ALIGNMENT);
        JLabel sub = new JLabel("请使用员工账号进入内部业务端");
        sub.setFont(Ui.FONT);
        sub.setForeground(Ui.MUTED);
        sub.setAlignmentX(LEFT_ALIGNMENT);

        username.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        password.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        password.setFont(Ui.FONT);
        password.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Ui.BORDER), new EmptyBorder(6, 8, 6, 8)));

        error.setFont(Ui.FONT);
        error.setForeground(Ui.DANGER);
        error.setAlignmentX(LEFT_ALIGNMENT);

        loginButton = Ui.primary("登  录");
        loginButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        loginButton.setAlignmentX(LEFT_ALIGNMENT);
        loginButton.addActionListener(e -> doLogin());

        JLabel hint = Ui.sub("演示口令 demo123（admin / sales01 / buyer01 / wh01 / ship01）");
        hint.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        hint.setAlignmentX(LEFT_ALIGNMENT);

        JLabel webHint = Ui.sub("顾客端：浏览器访问 http://localhost:8080");
        webHint.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 11));
        webHint.setAlignmentX(LEFT_ALIGNMENT);

        form.add(title);
        form.add(Box.createVerticalStrut(4));
        form.add(sub);
        form.add(Box.createVerticalStrut(28));
        form.add(label("员工账号"));
        form.add(Box.createVerticalStrut(6));
        form.add(username);
        form.add(Box.createVerticalStrut(14));
        form.add(label("登录口令"));
        form.add(Box.createVerticalStrut(6));
        form.add(password);
        form.add(Box.createVerticalStrut(10));
        form.add(error);
        form.add(Box.createVerticalStrut(10));
        form.add(loginButton);
        form.add(Box.createVerticalStrut(18));
        form.add(hint);
        form.add(Box.createVerticalStrut(4));
        form.add(webHint);

        root.add(brand);
        root.add(form);
        return root;
    }

    private JLabel label(String s) {
        JLabel l = new JLabel(s);
        l.setFont(Ui.FONT_BOLD);
        l.setForeground(Ui.TEXT);
        l.setAlignmentX(LEFT_ALIGNMENT);
        return l;
    }

    private void doLogin() {
        String u = username.getText().trim();
        String p = new String(password.getPassword());
        if (u.isEmpty() || p.isEmpty()) {
            error.setText("请输入账号与口令");
            return;
        }
        try {
            Row staff = Db.one("SELECT staff_id, username, password_hash, real_name, role_code, status"
                    + " FROM staff WHERE username = ?", u);
            if (staff == null || !Auth.verify(staff.str("password_hash"), p)) {
                error.setText("账号或口令错误");
                return;
            }
            if (!"ACTIVE".equals(staff.str("status"))) {
                error.setText("该员工账号已停用");
                return;
            }
            Session.signIn(staff.lng("staff_id"), staff.str("username"), staff.str("real_name"),
                    staff.str("role_code"));
            SwingUtilities.invokeLater(() -> {
                new MainFrame().setVisible(true);
                dispose();
            });
        } catch (Exception e) {
            error.setText("无法连接数据库：" + Ui.message(e));
        }
    }
}
