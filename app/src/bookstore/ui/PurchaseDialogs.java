package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.common.Session;
import bookstore.service.PurchaseService;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 采购相关对话框集合。 */
public final class PurchaseDialogs {

    private PurchaseDialogs() {
    }

    private static void err(java.awt.Component c, Exception e) {
        Ui.error(c, e);
    }

    /** 新建采购单。 */
    public static final class NewPurchase extends JDialog {
        private static final long serialVersionUID = 1L;
        private final JComboBox<Ui.Item> supplier = new JComboBox<>();
        private final JComboBox<Ui.Item> book = new JComboBox<>();
        private final JTextField qty = Ui.field(6);
        private final JTextField cost = Ui.field(8);
        private final DefaultTableModel cart = new DefaultTableModel(new Object[]{"图书", "数量", "进价"}, 0) {
            private static final long serialVersionUID = 1L;
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        private final JTable cartTable = new JTable(cart);
        private final List<long[]> items = new ArrayList<>(); // [book_id, qty]

        public NewPurchase(Window owner) {
            super(owner, "新建采购单", ModalityType.APPLICATION_MODAL);
            setSize(680, 520);
            setContentPane(build());
            Ui.center(this);
            loadSuppliers();
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("新建采购单"), BorderLayout.NORTH);

            JPanel center = new JPanel(new BorderLayout(0, 8));
            center.setOpaque(false);

            JPanel form = new JPanel(new GridLayout(2, 4, 8, 8));
            form.setOpaque(false);
            form.add(Ui.label("供应商"));
            form.add(supplier);
            form.add(Ui.label("图书"));
            form.add(book);
            form.add(Ui.label("数量"));
            form.add(qty);
            form.add(Ui.label("进价（元）"));
            form.add(cost);

            JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            actions.setOpaque(false);
            JButton add = Ui.primary("加入清单");
            add.addActionListener(e -> addLine());
            JButton remove = Ui.button("移除选中");
            remove.addActionListener(e -> {
                int r = cartTable.getSelectedRow();
                if (r >= 0) {
                    items.remove(r);
                    cart.removeRow(r);
                }
            });
            actions.add(add);
            actions.add(remove);

            JPanel north = new JPanel(new BorderLayout(0, 6));
            north.setOpaque(false);
            north.add(form, BorderLayout.NORTH);
            north.add(actions, BorderLayout.SOUTH);

            center.add(north, BorderLayout.NORTH);
            center.add(Ui.scroll(cartTable), BorderLayout.CENTER);
            root.add(center, BorderLayout.CENTER);

            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton cancel = Ui.button("取消");
            cancel.addActionListener(e -> dispose());
            JButton save = Ui.primary("提交采购单");
            save.addActionListener(e -> save());
            foot.add(cancel);
            foot.add(save);
            root.add(foot, BorderLayout.SOUTH);

            supplier.addActionListener(e -> loadBooks());
            return root;
        }

        private void loadSuppliers() {
            try {
                for (Row r : PurchaseService.suppliers()) {
                    supplier.addItem(new Ui.Item(r.lng("supplier_id"), r.str("name")));
                }
                loadBooks();
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void loadBooks() {
            try {
                book.removeAllItems();
                Ui.Item s = (Ui.Item) supplier.getSelectedItem();
                if (s == null) return;
                for (Row r : PurchaseService.purchasableBooks(s.id)) {
                    book.addItem(new Ui.Item(r.lng("book_id"), r.str("title") + "（" + r.str("isbn") + "）"));
                }
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void addLine() {
            try {
                Ui.Item s = (Ui.Item) supplier.getSelectedItem();
                Ui.Item b = (Ui.Item) book.getSelectedItem();
                if (s == null || b == null) {
                    Ui.info(this, "请选择供应商与图书");
                    return;
                }
                int n = Integer.parseInt(qty.getText().trim());
                if (n <= 0) {
                    Ui.info(this, "数量必须大于 0");
                    return;
                }
                BigDecimal unitCost = cost.getText().isBlank()
                        ? PurchaseService.preferredCost(s.id, b.id)
                        : new BigDecimal(cost.getText().trim());
                items.add(new long[]{b.id, n});
                cart.addRow(new Object[]{b.label, n, unitCost.toPlainString()});
                qty.setText("");
                cost.setText("");
            } catch (NumberFormatException e) {
                Ui.info(this, "数量/进价格式不正确");
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void save() {
            try {
                Ui.Item s = (Ui.Item) supplier.getSelectedItem();
                if (s == null || items.isEmpty()) {
                    Ui.info(this, "请先添加至少一行采购明细");
                    return;
                }
                long poId = PurchaseService.create(s.id, toItems(), Session.staffId);
                Ui.info(this, "采购单已创建（po_id=" + poId + "），等待供应商发货");
                dispose();
            } catch (Exception e) {
                err(this, e);
            }
        }

        private List<String[]> toItems() {
            List<String[]> out = new ArrayList<>();
            for (int i = 0; i < cart.getRowCount(); i++) {
                long bookId = items.get(i)[0];
                String qtyText = String.valueOf(cart.getValueAt(i, 1));
                String costText = String.valueOf(cart.getValueAt(i, 2));
                out.add(new String[]{String.valueOf(bookId), qtyText, costText});
            }
            return out;
        }
    }

    /** 采购收货验收：按行填写本次到货数量（支持分批）。 */
    public static final class Receive extends JDialog {
        private static final long serialVersionUID = 1L;
        private final long poId;
        private final DefaultTableModel model = new DefaultTableModel(
                new Object[]{"行号", "图书", "订购", "已收", "本次到货", "进价"}, 0) {
            private static final long serialVersionUID = 1L;
            @Override
            public boolean isCellEditable(int r, int c) {
                return c == 4;
            }
        };
        private final JTable table = new JTable(model);
        private final JTextField invoice = Ui.field(18);
        private final List<Long> lineIds = new ArrayList<>();

        public Receive(Window owner, long poId) {
            super(owner, "收货验收", ModalityType.APPLICATION_MODAL);
            this.poId = poId;
            setSize(780, 480);
            setContentPane(build());
            Ui.center(this);
            load();
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("收货验收（可分批）"), BorderLayout.NORTH);
            root.add(Ui.scroll(table), BorderLayout.CENTER);

            JPanel south = new JPanel(new BorderLayout(8, 6));
            south.setOpaque(false);
            JPanel inv = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            inv.setOpaque(false);
            inv.add(Ui.label("进货发票号"));
            inv.add(invoice);
            south.add(inv, BorderLayout.WEST);
            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton cancel = Ui.button("取消");
            cancel.addActionListener(e -> dispose());
            JButton save = Ui.primary("确认收验");
            save.addActionListener(e -> save());
            foot.add(cancel);
            foot.add(save);
            south.add(foot, BorderLayout.EAST);
            root.add(south, BorderLayout.SOUTH);
            return root;
        }

        private void load() {
            try {
                for (Row r : PurchaseService.lines(poId)) {
                    lineIds.add(r.lng("po_line_id"));
                    int remain = r.integer("quantity") - r.integer("received_qty");
                    model.addRow(new Object[]{r.integer("line_no"), r.str("book_title"), r.integer("quantity"),
                            r.integer("received_qty"), String.valueOf(Math.max(remain, 0)),
                            r.money("unit_cost").toPlainString()});
                }
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void save() {
            try {
                List<long[]> lines = new ArrayList<>();
                for (int i = 0; i < model.getRowCount(); i++) {
                    String t = String.valueOf(model.getValueAt(i, 4)).trim();
                    int n = t.isEmpty() ? 0 : Integer.parseInt(t);
                    if (n < 0) {
                        Ui.info(this, "到货数量不能为负");
                        return;
                    }
                    if (n > 0) lines.add(new long[]{lineIds.get(i), n});
                }
                if (lines.isEmpty()) {
                    Ui.info(this, "请至少填写一行到货数量");
                    return;
                }
                long receiptId = PurchaseService.receive(poId, lines, invoice.getText().trim(), Session.staffId);
                Ui.info(this, "收货成功（receipt_id=" + receiptId + "），库存已增加，缺书分配已自动执行");
                dispose();
            } catch (NumberFormatException e) {
                Ui.info(this, "到货数量必须为整数");
            } catch (Exception e) {
                err(this, e);
            }
        }
    }

    /** 缺书单列表。 */
    public static final class ShortageList extends JDialog {
        private static final long serialVersionUID = 1L;

        public ShortageList(Window owner) {
            super(owner, "缺书单", ModalityType.APPLICATION_MODAL);
            setSize(760, 460);
            GridTableModel m = new GridTableModel(
                    new String[]{"编号", "图书", "ISBN", "数量", "来源", "状态", "待满足订阅"},
                    new String[]{"shortage_id", "title", "isbn", "quantity", "source", "status", "pending_subscriptions"});
            m.format("source", GridTableModel.LABEL);
            m.format("status", GridTableModel.LABEL);
            JTable t = Ui.table(m);
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("缺书单（低库存 / 预订 / 缺货登记）"), BorderLayout.NORTH);
            root.add(Ui.scroll(t), BorderLayout.CENTER);
            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton close = Ui.button("关闭");
            close.addActionListener(e -> dispose());
            foot.add(close);
            root.add(foot, BorderLayout.SOUTH);
            setContentPane(root);
            Ui.center(this);
            try {
                m.setRows(PurchaseService.openShortages());
            } catch (Exception e) {
                err(this, e);
            }
        }
    }
}
