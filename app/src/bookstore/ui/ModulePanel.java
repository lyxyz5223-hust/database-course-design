package bookstore.ui;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;

/** 功能模块面板基类：统一页头与错误提示。 */
public abstract class ModulePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    protected ModulePanel() {
        super(new BorderLayout(0, 10));
        setOpaque(false);
        setBorder(new EmptyBorder(16, 20, 16, 20));
    }

    public abstract void refresh();

    protected JPanel header(String title, String subtitle, Component... actions) {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, Ui.BORDER),
                new EmptyBorder(0, 0, 12, 0)));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new javax.swing.BoxLayout(left, javax.swing.BoxLayout.Y_AXIS));
        javax.swing.JLabel t = Ui.heading(title);
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        left.add(t);
        javax.swing.JLabel s = Ui.sub(subtitle);
        s.setAlignmentX(Component.LEFT_ALIGNMENT);
        left.add(javax.swing.Box.createVerticalStrut(2));
        left.add(s);
        wrap.add(left, BorderLayout.WEST);

        if (actions != null && actions.length > 0) {
            JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            right.setOpaque(false);
            for (Component c : actions) right.add(c);
            wrap.add(right, BorderLayout.EAST);
        }
        return wrap;
    }

    protected JScrollPane scrollOf(JTable table) {
        return Ui.scroll(table);
    }

    /** 带错误提示的动作包装。 */
    protected void attempt(SqlAction action) {
        try {
            action.run();
        } catch (Exception e) {
            Ui.error(this, e);
        }
    }

    protected void ok(String message, Runnable after) {
        Ui.info(this, message);
        if (after != null) after.run();
    }

    protected static void widths(JTable table, int... w) {
        int n = Math.min(w.length, table.getColumnCount());
        for (int i = 0; i < n; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(w[i]);
        }
    }

    public static Font mono() {
        return new Font("Consolas", Font.PLAIN, 12);
    }

    @FunctionalInterface
    public interface SqlAction {
        void run() throws Exception;
    }
}
