package bookstore.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Window;
import java.sql.SQLException;

/** 统一视觉风格与通用控件工厂。 */
public final class Ui {

    public static final Color PRIMARY = new Color(0x2563EB);
    public static final Color PRIMARY_DARK = new Color(0x1D4ED8);
    public static final Color DARK = new Color(0x111827);
    public static final Color SIDEBAR = new Color(0x1F2937);
    public static final Color SIDEBAR_HOVER = new Color(0x374151);
    public static final Color BG = new Color(0xF4F6F9);
    public static final Color TEXT = new Color(0x1F2937);
    public static final Color MUTED = new Color(0x6B7280);
    public static final Color BORDER = new Color(0xE5E7EB);
    public static final Color DANGER = new Color(0xDC2626);

    public static final Font FONT = new Font("Microsoft YaHei UI", Font.PLAIN, 13);
    public static final Font FONT_BOLD = new Font("Microsoft YaHei UI", Font.BOLD, 13);
    public static final Font FONT_TITLE = new Font("Microsoft YaHei UI", Font.BOLD, 20);
    public static final Font FONT_SUB = new Font("Microsoft YaHei UI", Font.PLAIN, 12);

    private Ui() {
    }

    public static void install() {
        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
        } catch (Exception ignored) {
            // 退化为默认外观
        }
        UIManager.put("nimbusBase", PRIMARY);
        UIManager.put("nimbusBlueGrey", new Color(0xDDE3EC));
        UIManager.put("nimbusFocus", new Color(0x93C5FD));
        UIManager.put("control", new Color(0xFAFBFC));
        UIManager.put("nimbusLightBackground", Color.WHITE);
        UIManager.put("text", TEXT);
        UIManager.put("Panel.background", BG);
        UIManager.put("Table.rowHeight", 26);
        UIManager.put("Table.showGrid", true);
        UIManager.put("Table.gridColor", new Color(0xEDF0F4));
        UIManager.put("TableHeader.font", FONT_BOLD);
        UIManager.put("OptionPane.messageFont", FONT);
        UIManager.put("OptionPane.buttonFont", FONT);
        String[] keys = {"Label.font", "Button.font", "TextField.font", "PasswordField.font",
                "ComboBox.font", "Table.font", "TableHeader.font", "TabbedPane.font",
                "Spinner.font", "CheckBox.font", "TextArea.font", "RadioButton.font"};
        for (String k : keys) {
            UIManager.put(k, FONT);
        }
    }

    public static JPanel panel() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        return p;
    }

    public static JLabel heading(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FONT_TITLE);
        l.setForeground(DARK);
        return l;
    }

    public static JLabel sub(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FONT_SUB);
        l.setForeground(MUTED);
        return l;
    }

    public static JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FONT);
        l.setForeground(TEXT);
        return l;
    }

    public static JButton button(String text) {
        JButton b = new JButton(text);
        b.setFont(FONT);
        b.setFocusPainted(false);
        b.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        return b;
    }

    public static JButton primary(String text) {
        JButton b = button(text);
        b.setBackground(PRIMARY);
        b.setForeground(Color.WHITE);
        b.setFont(FONT_BOLD);
        b.setOpaque(true);
        return b;
    }

    public static JButton danger(String text) {
        JButton b = primary(text);
        b.setBackground(DANGER);
        return b;
    }

    public static JTextField field(int cols) {
        JTextField f = new JTextField(cols);
        f.setFont(FONT);
        f.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), new EmptyBorder(6, 8, 6, 8)));
        return f;
    }

    public static JScrollPane scroll(Component view) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(BorderFactory.createLineBorder(BORDER));
        sp.getViewport().setBackground(Color.WHITE);
        return sp;
    }

    public static JTable table(GridTableModel model) {
        JTable t = new JTable(model);
        t.setFont(FONT);
        t.setRowHeight(26);
        t.setShowHorizontalLines(true);
        t.setShowVerticalLines(false);
        t.setGridColor(new Color(0xEDF0F4));
        t.setSelectionBackground(new Color(0xDBEAFE));
        t.setSelectionForeground(DARK);
        t.getTableHeader().setFont(FONT_BOLD);
        t.getTableHeader().setBackground(new Color(0xF3F4F6));
        t.getTableHeader().setReorderingAllowed(false);
        t.setDefaultRenderer(Object.class, new ZebraRenderer());
        t.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        return t;
    }

    /** 均匀铺满的 1 列卡片。 */
    public static JPanel card(JComponent... children) {
        JPanel p = new JPanel(new GridLayout(0, 1, 0, 8));
        p.setOpaque(true);
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), new EmptyBorder(14, 16, 14, 16)));
        for (JComponent c : children) p.add(c);
        return p;
    }

    public static void center(Window w) {
        Dimension d = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
        w.setLocation((d.width - w.getWidth()) / 2, (d.height - w.getHeight()) / 2);
    }

    public static void error(Component parent, Throwable t) {
        JOptionPane.showMessageDialog(parent, message(t), "操作失败", JOptionPane.ERROR_MESSAGE);
    }

    public static void info(Component parent, String msg) {
        JOptionPane.showMessageDialog(parent, msg, "提示", JOptionPane.INFORMATION_MESSAGE);
    }

    public static boolean confirm(Component parent, String msg) {
        return JOptionPane.showConfirmDialog(parent, msg, "请确认",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION;
    }

    public static String message(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        if (root instanceof SQLException) {
            SQLException se = (SQLException) root;
            String m = se.getMessage();
            if (m != null) {
                if (m.contains("chk_") || m.contains("ck_") || m.contains("Check constraint")) {
                    return "数据校验未通过：" + m;
                }
                if (se.getSQLState() != null && se.getSQLState().startsWith("23")) {
                    return "违反完整性约束：" + m;
                }
                return m;
            }
        }
        return root.getMessage() == null ? root.toString() : root.getMessage();
    }

    public static JPanel bar(Component... comps) {
        JPanel p = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 6));
        p.setOpaque(false);
        for (Component c : comps) p.add(c);
        return p;
    }

    /** 斑马纹 + 只读渲染。 */
    static final class ZebraRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focus, int row, int col) {
            Component c = super.getTableCellRendererComponent(table, value, selected, focus, row, col);
            if (!selected) {
                c.setBackground(row % 2 == 0 ? Color.WHITE : new Color(0xF9FAFC));
                c.setForeground(TEXT);
            }
            setBorder(new EmptyBorder(0, 8, 0, 8));
            return c;
        }
    }

    /** 下拉框条目：id + 显示文本。 */
    public static final class Item {
        public final long id;
        public final String label;

        public Item(long id, String label) {
            this.id = id;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** 蓝色渐变品牌区（登录页）。 */
    public static JPanel gradientPanel() {        return new JPanel() {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setPaint(new java.awt.GradientPaint(0, 0, new Color(0x1E3A8A), getWidth(), getHeight(),
                        new Color(0x2563EB)));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.dispose();
            }
        };
    }
}
