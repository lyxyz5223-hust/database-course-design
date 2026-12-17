package bookstore.ui;

import bookstore.common.Auth;
import bookstore.common.Db;
import bookstore.common.Db.Row;
import bookstore.common.Session;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;

/** 管理员二次授权对话框（改密、重置口令等敏感操作）。 */
public final class AuthDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final JTextField user = Ui.field(14);
    private final JPasswordField pass = new JPasswordField(14);
    private final JLabel error = new JLabel(" ");
    private boolean gra;

    private AuthDialog(Window owner) {
        super(owner, "管理员授权", ModalityType.APPLICATION_MODAL);
        setSize(360, 220);
        setResizable(false);
        setContentPane(build());
        Ui.center(this);
    }

    /** 弹窗并要求管理员口令；返回是否获得授权（授权成立时 Session 指向管理员）。 */
    public static boolean ensure(Window owner) {
        AuthDialog d = new AuthDialog(owner);
        d.setVisible(true);
        return d.gra;
    }

    private JPanel build() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(new EmptyBorder(16, 18, 12, 18));
        root.setBackground(Color.WHITE);
        root.add(Ui.heading("管理员授权"), BorderLayout.NORTH);

        JPanel g = new JPanel(new GridLayout(2, 2, 8, 8));
        g.setOpaque(false);
        g.add(Ui.label("管理员账号"));
        g.add(user);
        g.add(Ui.label("口令"));
        pass.setBorder(pass.getBorder());
        g.add(pass);
        root.add(g, BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        error.setForeground(Ui.DANGER);
        error.setFont(Ui.FONT);
        south.add(error, BorderLayout.WEST);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);
        JButton cancel = Ui.button("取消");
        cancel.addActionListener(e -> dispose());
        JButton ok = Ui.primary("授权");
        ok.addActionListener(e -> check());
        btns.add(cancel);
        btns.add(ok);
        south.add(btns, BorderLayout.EAST);
        root.add(south, BorderLayout.SOUTH);

        getRootPane().setDefaultButton(ok);
        return root;
    }

    private void check() {
        try {
            Row staff = Db.one("SELECT staff_id, username, password_hash, real_name, role_code, status"
                    + " FROM staff WHERE username=?", user.getText().trim());
            if (staff == null || !"ADMIN".equals(staff.str("role_code"))
                    || !Auth.verify(staff.str("password_hash"), new String(pass.getPassword()))) {
                error.setText("管理员账号或口令不正确");
                return;
            }
            if (!"ACTIVE".equals(staff.str("status"))) {
                error.setText("该管理员账号已停用");
                return;
            }
            Long previous = Session.staffId;
            Session.signIn(staff.lng("staff_id"), staff.str("username"), staff.str("real_name"), staff.str("role_code"));
            // 授权完成后恢复原登录身份
            if (previous != null) {
                Row me = Db.one("SELECT username, real_name, role_code FROM staff WHERE staff_id=?", previous);
                if (me != null) {
                    Session.signIn(previous, me.str("username"), me.str("real_name"), me.str("role_code"));
                }
            }
            gra = true;
            dispose();
        } catch (Exception e) {
            error.setText(Ui.message(e));
        }
    }
}
