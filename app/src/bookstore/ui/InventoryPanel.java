package bookstore.ui;

import bookstore.common.Db;
import bookstore.common.Db.Row;
import bookstore.common.Fmt;
import bookstore.common.Session;
import bookstore.service.InventoryService;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/** 库存管理：现存量/预留量/可售量、安全库存告警、盘点调整、库存流水。 */
public final class InventoryPanel extends ModulePanel {

    private static final long serialVersionUID = 1L;

    private final GridTableModel model = new GridTableModel(
            new String[]{"书号", "ISBN", "书名", "在存", "预留", "可售", "安全库存", "缺口", "告警", "缺货单"},
            new String[]{"book_id", "isbn", "title", "on_hand_qty", "reserved_qty", "available_qty",
                    "safety_stock", "shortage_gap", "alert_level", "shortage_status"});
    private final JTable table = Ui.table(model);

    public InventoryPanel() {
        model.format("alert_level", GridTableModel.LABEL);
        model.format("shortage_status", GridTableModel.LABEL);

        JButton reload = Ui.button("刷新");
        reload.addActionListener(e -> refresh());

        JButton adjust = Ui.primary("盘点调整");
        adjust.addActionListener(e -> {
            Long id = selectedId();
            if (id != null) {
                new AdjustDialog(SwingUtilities.getWindowAncestor(this), id).setVisible(true);
                refresh();
            }
        });

        JButton ledger = Ui.button("库存流水");
        ledger.addActionListener(e -> {
            Long id = selectedId();
            if (id != null) new LedgerDialog(SwingUtilities.getWindowAncestor(this), id, titleOf(id)).setVisible(true);
        });

        JButton shortage = Ui.button("低库存 → 缺书单");
        shortage.addActionListener(e -> attempt(() -> {
            int created = bookstore.service.PurchaseService.generateLowStockShortages();
            ok("已扫描低库存图书，生成/合并缺书单 " + created + " 条", null);
        }));

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    Long id = selectedId();
                    if (id != null) new AdjustDialog(SwingUtilities.getWindowAncestor(InventoryPanel.this), id).setVisible(true);
                }
            }
        });

        setLayout(new BorderLayout(0, 10));
        add(header("库存管理", "安全库存告警 · 盘点调整 · 库存流水（每次变动均留痕）", reload, adjust, ledger, shortage),
                BorderLayout.NORTH);
        add(Ui.scroll(table), BorderLayout.CENTER);
        widths(table, 60, 130, 240, 50, 50, 50, 70, 50, 80, 100);
        refresh();
    }

    private Long selectedId() {
        int r = table.getSelectedRow();
        if (r < 0) {
            Ui.info(this, "请先选择一本图书");
            return null;
        }
        return model.rowAt(table.convertRowIndexToModel(r)).lng("book_id");
    }

    private String titleOf(Long id) {
        try {
            Row b = Db.one("SELECT title FROM book WHERE book_id=?", id);
            return b == null ? ("book_id=" + id) : b.str("title");
        } catch (Exception e) {
            return "book_id=" + id;
        }
    }

    @Override
    public void refresh() {
        attempt(() -> model.setRows(InventoryService.alerts()));
    }

    /** 盘点调整对话框。 */
    public static final class AdjustDialog extends JDialog {
        private static final long serialVersionUID = 1L;
        private final long bookId;
        private final JTextField current = new JTextField(8);
        private final JTextField target = new JTextField(8);
        private final JTextField note = new JTextField(24);

        public AdjustDialog(Window owner, long bookId) {
            super(owner, "盘点调整", ModalityType.APPLICATION_MODAL);
            this.bookId = bookId;
            setSize(480, 330);
            setContentPane(build());
            Ui.center(this);
            load();
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(16, 18, 12, 18));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("盘点调整"), BorderLayout.NORTH);

            JPanel form = new JPanel(new GridBagLayout());
            form.setOpaque(false);
            GridBagConstraints gc = new GridBagConstraints();
            gc.insets = new Insets(6, 4, 6, 4);
            gc.anchor = GridBagConstraints.WEST;
            gc.fill = GridBagConstraints.HORIZONTAL;
            gc.gridx = 0;
            gc.gridy = 0;
            form.add(Ui.label("图书"), gc);
            gc.gridx = 1;
            form.add(new JLabel(), gc);

            gc.gridx = 0;
            gc.gridy = 1;
            form.add(Ui.label("当前在存"), gc);
            gc.gridx = 1;
            current.setEditable(false);
            form.add(current, gc);

            gc.gridx = 0;
            gc.gridy = 2;
            form.add(Ui.label("调整后存量"), gc);
            gc.gridx = 1;
            form.add(target, gc);

            gc.gridx = 0;
            gc.gridy = 3;
            form.add(Ui.label("调整原因"), gc);
            gc.gridx = 1;
            form.add(note, gc);
            root.add(form, BorderLayout.CENTER);

            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton cancel = Ui.button("取消");
            cancel.addActionListener(e -> dispose());
            JButton save = Ui.primary("确认调整");
            save.addActionListener(e -> save());
            foot.add(cancel);
            foot.add(save);
            root.add(foot, BorderLayout.SOUTH);
            return root;
        }

        private void load() {
            try {
                Row inv = Db.one("SELECT on_hand_qty FROM inventory WHERE book_id=?", bookId);
                int on = inv == null ? 0 : inv.integer("on_hand_qty");
                current.setText(String.valueOf(on));
                target.setText(String.valueOf(on));
            } catch (Exception e) {
                Ui.error(this, e);
            }
        }

        private void save() {
            try {
                int newOnHand = Integer.parseInt(target.getText().trim());
                InventoryService.adjust(bookId, newOnHand, note.getText().trim(), Session.staffId);
                Ui.info(this, "盘点调整成功，已写入库存流水");
                dispose();
            } catch (NumberFormatException e) {
                Ui.info(this, "存量为整数");
            } catch (Exception e) {
                Ui.error(this, e);
            }
        }
    }

    /** 库存流水对话框。 */
    public static final class LedgerDialog extends JDialog {
        private static final long serialVersionUID = 1L;
        private final GridTableModel model = new GridTableModel(
                new String[]{"流水号", "时间", "类型", "在存变动", "预留变动", "关联单据", "备注"},
                new String[]{"movement_id", "created_at", "movement_type", "on_hand_delta", "reserved_delta",
                        "reference_no", "note"});
        private final JTable table = Ui.table(model);

        LedgerDialog(Window owner, long bookId, String title) {
            super(owner, "库存流水 — " + title, ModalityType.APPLICATION_MODAL);
            setSize(760, 460);
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(16, 18, 12, 18));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("库存流水"), BorderLayout.NORTH);
            root.add(Ui.scroll(table), BorderLayout.CENTER);
            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton close = Ui.button("关闭");
            close.addActionListener(e -> dispose());
            foot.add(close);
            root.add(foot, BorderLayout.SOUTH);
            setContentPane(root);
            Ui.center(this);
            model.format("movement_type", GridTableModel.LABEL);
            model.format("created_at", GridTableModel.DATE);
            try {
                List<Row> rows = Db.query("SELECT movement_id, created_at, movement_type, on_hand_delta,"
                        + " reserved_delta, CONCAT_WS('/', reference_type, reference_id) AS reference_no, note FROM stock_movement"
                        + " WHERE book_id=? ORDER BY movement_id DESC", bookId);
                model.setRows(rows);
            } catch (Exception e) {
                Ui.error(this, e);
            }
        }
    }
}
