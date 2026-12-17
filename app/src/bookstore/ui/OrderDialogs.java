package bookstore.ui;

import bookstore.common.Db;
import bookstore.common.Db.Row;
import bookstore.common.Fmt;
import bookstore.common.Json;
import bookstore.common.Session;
import bookstore.service.CustomerService;
import bookstore.service.OrderService;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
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

/** 订单/发货相关对话框。 */
public final class OrderDialogs {

    private OrderDialogs() {
    }

    private static void err(java.awt.Component c, Exception e) {
        Ui.error(c, e);
    }

    /** 下单（销售代客下单）。 */
    public static final class PlaceOrder extends JDialog {
        private static final long serialVersionUID = 1L;
        private final JComboBox<Ui.Item> customer = new JComboBox<>();
        private final JComboBox<Ui.Item> address = new JComboBox<>();
        private final JComboBox<Ui.Item> book = new JComboBox<>();
        private final JTextField qty = Ui.field(5);
        private final JTextField remark = Ui.field(20);
        private final DefaultTableModel cart = new DefaultTableModel(new Object[]{"图书", "数量", "单价（折后）"}, 0) {
            private static final long serialVersionUID = 1L;
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        private final JTable cartTable = new JTable(cart);
        private final List<long[]> items = new ArrayList<>();

        public PlaceOrder(Window owner) {
            super(owner, "新建订单", ModalityType.APPLICATION_MODAL);
            setSize(760, 560);
            setContentPane(build());
            Ui.center(this);
            loadCustomers();
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("新建订单"), BorderLayout.NORTH);

            JPanel center = new JPanel(new BorderLayout(0, 8));
            center.setOpaque(false);

            JPanel form = new JPanel(new GridLayout(3, 4, 8, 8));
            form.setOpaque(false);
            form.add(Ui.label("客户"));
            form.add(customer);
            form.add(Ui.label("收货地址"));
            form.add(address);
            form.add(Ui.label("图书"));
            form.add(book);
            form.add(Ui.label("数量"));
            form.add(qty);
            form.add(Ui.label("备注"));
            form.add(remark);
            form.add(new JLabel());
            form.add(new JLabel());

            JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            actions.setOpaque(false);
            JButton add = Ui.primary("加入购物车");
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
            JButton save = Ui.primary("提交订单");
            save.addActionListener(e -> save());
            foot.add(cancel);
            foot.add(save);
            root.add(foot, BorderLayout.SOUTH);

            customer.addActionListener(e -> {
                loadAddresses();
                loadBooks();
            });
            return root;
        }

        private void loadCustomers() {
            try {
                for (Row r : CustomerService.list("")) {
                    customer.addItem(new Ui.Item(r.lng("customer_id"), r.str("name") + "（" + r.str("login_id") + "）"));
                }
                loadAddresses();
                loadBooks();
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void loadAddresses() {
            try {
                address.removeAllItems();
                Ui.Item c = (Ui.Item) customer.getSelectedItem();
                if (c == null) return;
                for (Row r : CustomerService.addresses(c.id)) {
                    address.addItem(new Ui.Item(r.lng("address_id"), r.str("province") + r.str("city") + r.str("district")
                            + " " + r.str("detail") + "（" + r.str("recipient") + "）"));
                }
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void loadBooks() {
            try {
                book.removeAllItems();
                for (Row r : Db.query("SELECT book_id, title, isbn, available_qty FROM v_book_catalog ORDER BY title")) {
                    book.addItem(new Ui.Item(r.lng("book_id"),
                            r.str("title") + "（可售 " + r.integer("available_qty") + "）"));
                }
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void addLine() {
            try {
                Ui.Item b = (Ui.Item) book.getSelectedItem();
                if (b == null) return;
                int n = Integer.parseInt(qty.getText().trim());
                if (n <= 0) {
                    Ui.info(this, "数量必须大于 0");
                    return;
                }
                Ui.Item c = (Ui.Item) customer.getSelectedItem();
                BigDecimal price = (BigDecimal) Db.scalar(
                        "SELECT fn_customer_effective_price(?, ?, ?)", c.id, b.id, n);
                items.add(new long[]{b.id, n});
                cart.addRow(new Object[]{b.label, n, Fmt.money(price)});
                qty.setText("");
            } catch (NumberFormatException e) {
                Ui.info(this, "数量格式不正确");
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void save() {
            try {
                Ui.Item c = (Ui.Item) customer.getSelectedItem();
                Ui.Item a = (Ui.Item) address.getSelectedItem();
                if (c == null || items.isEmpty()) {
                    Ui.info(this, "请选择客户并添加至少一行商品");
                    return;
                }
                if (a == null) {
                    Ui.info(this, "该客户暂无收货地址，请先在客户管理中登记地址");
                    return;
                }
                long orderId = OrderService.place(c.id, a.id, items, remark.getText().trim());
                Ui.info(this, "订单已创建（order_id=" + orderId + "）");
                dispose();
            } catch (Exception e) {
                err(this, e);
            }
        }
    }

    /** 发货：按订单行填写本次发货数量。 */
    public static final class Ship extends JDialog {
        private static final long serialVersionUID = 1L;
        private final long orderId;
        private final DefaultTableModel model = new DefaultTableModel(
                new Object[]{"行号", "图书", "订量", "已发", "本次发货"}, 0) {
            private static final long serialVersionUID = 1L;
            @Override
            public boolean isCellEditable(int r, int c) {
                return c == 4;
            }
        };
        private final JTable table = new JTable(model);
        private final JTextField carrier = Ui.field(14);
        private final JTextField tracking = Ui.field(16);
        private final List<Long> lineIds = new ArrayList<>();

        public Ship(Window owner, long orderId) {
            super(owner, "订单发货", ModalityType.APPLICATION_MODAL);
            this.orderId = orderId;
            setSize(720, 460);
            setContentPane(build());
            Ui.center(this);
            load();
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("订单发货（可分批）"), BorderLayout.NORTH);
            root.add(Ui.scroll(table), BorderLayout.CENTER);

            JPanel south = new JPanel(new BorderLayout(8, 6));
            south.setOpaque(false);
            JPanel form = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            form.setOpaque(false);
            form.add(Ui.label("承运商"));
            form.add(carrier);
            form.add(Ui.label("运单号"));
            form.add(tracking);
            south.add(form, BorderLayout.WEST);
            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton cancel = Ui.button("取消");
            cancel.addActionListener(e -> dispose());
            JButton save = Ui.primary("确认发货");
            save.addActionListener(e -> save());
            foot.add(cancel);
            foot.add(save);
            south.add(foot, BorderLayout.EAST);
            root.add(south, BorderLayout.SOUTH);
            return root;
        }

        private void load() {
            try {
                for (Row r : OrderService.detail(orderId)) {
                    lineIds.add(r.lng("order_line_id"));
                    int remain = r.integer("quantity") - r.integer("shipped_qty");
                    model.addRow(new Object[]{r.integer("line_no"), r.str("book_title"), r.integer("quantity"),
                            r.integer("shipped_qty"), String.valueOf(Math.max(remain, 0))});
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
                    if (n > 0) lines.add(new long[]{lineIds.get(i), n});
                }
                if (lines.isEmpty()) {
                    Ui.info(this, "请至少填写一行发货数量");
                    return;
                }
                long shipmentId = OrderService.ship(orderId, lines, carrier.getText().trim(),
                        tracking.getText().trim(), Session.staffId);
                Ui.info(this, "发货单已创建（shipment_id=" + shipmentId + "）");
                dispose();
            } catch (NumberFormatException e) {
                Ui.info(this, "发货数量必须为整数");
            } catch (Exception e) {
                err(this, e);
            }
        }
    }

    /** 订单明细 + 发货单。 */
    public static final class Detail extends JDialog {
        private static final long serialVersionUID = 1L;

        Detail(Window owner, long orderId) {
            super(owner, "订单明细", ModalityType.APPLICATION_MODAL);
            setSize(820, 540);
            GridTableModel lineModel = new GridTableModel(
                    new String[]{"行号", "图书", "订量", "单价", "折扣", "金额", "已发", "状态"},
                    new String[]{"line_no", "book_title", "quantity", "unit_price", "discount_rate",
                            "line_amount", "shipped_qty", "line_status"});
            lineModel.format("unit_price", GridTableModel.MONEY);
            lineModel.format("line_amount", GridTableModel.MONEY);
            lineModel.format("line_status", GridTableModel.LABEL);
            JTable lines = Ui.table(lineModel);

            GridTableModel shipModel = new GridTableModel(
                    new String[]{"发货单号", "承运商", "运单号", "状态", "发货时间", "金额"},
                    new String[]{"ship_no", "carrier", "tracking_no", "status", "shipped_at", "total_amount"});
            shipModel.format("status", GridTableModel.LABEL);
            shipModel.format("shipped_at", GridTableModel.DATE);
            shipModel.format("total_amount", GridTableModel.MONEY);
            JTable ships = Ui.table(shipModel);

            JPanel root = new JPanel(new BorderLayout(0, 8));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("订单明细"), BorderLayout.NORTH);
            JPanel center = new JPanel(new GridLayout(2, 1, 0, 8));
            center.add(Ui.scroll(lines));
            center.add(Ui.scroll(ships));
            root.add(center, BorderLayout.CENTER);
            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton close = Ui.button("关闭");
            close.addActionListener(e -> dispose());
            foot.add(close);
            root.add(foot, BorderLayout.SOUTH);
            setContentPane(root);
            Ui.center(this);
            try {
                lineModel.setRows(OrderService.detail(orderId));
                shipModel.setRows(OrderService.shipments(orderId));
                widths(lines, 50, 240, 60, 80, 70, 90, 60, 80);
                widths(ships, 130, 100, 140, 70, 140, 90);
            } catch (Exception e) {
                err(this, e);
            }
        }

        private static void widths(JTable t, int... w) {
            for (int i = 0; i < w.length && i < t.getColumnCount(); i++) {
                t.getColumnModel().getColumn(i).setPreferredWidth(w[i]);
            }
        }
    }

    /** 收款 / 结算。 */
    public static final class Pay extends JDialog {
        private static final long serialVersionUID = 1L;
        private final long customerId;
        private final long orderId;
        private final JTextField amount = Ui.field(10);
        private final JComboBox<String> method = new JComboBox<>(new String[]{"ALIPAY", "WECHAT", "BANK", "CASH"});
        private final JTextField txnNo = Ui.field(20);

        public Pay(Window owner, long customerId, long orderId) {
            super(owner, "收款结算", ModalityType.APPLICATION_MODAL);
            this.customerId = customerId;
            this.orderId = orderId;
            setSize(460, 300);
            setContentPane(build());
            Ui.center(this);
            prefill();
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(16, 18, 12, 18));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("收款结算"), BorderLayout.NORTH);
            JPanel form = new JPanel(new GridLayout(3, 2, 8, 8));
            form.setOpaque(false);
            form.add(Ui.label("本次收款金额"));
            form.add(amount);
            form.add(Ui.label("收款方式"));
            form.add(method);
            form.add(Ui.label("外部交易号"));
            form.add(txnNo);
            root.add(form, BorderLayout.CENTER);
            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton cancel = Ui.button("取消");
            cancel.addActionListener(e -> dispose());
            JButton save = Ui.primary("确认收款");
            save.addActionListener(e -> save());
            foot.add(cancel);
            foot.add(save);
            root.add(foot, BorderLayout.SOUTH);
            return root;
        }

        private void prefill() {
            try {
                Row s = OrderService.summary(orderId);
                if (s != null) {
                    amount.setText(s.money("unsettled_amount").toPlainString());
                }
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void save() {
            try {
                BigDecimal a = new BigDecimal(amount.getText().trim());
                if (a.signum() <= 0) {
                    Ui.info(this, "金额必须大于 0");
                    return;
                }
                long paymentId = CustomerService.pay(customerId, orderId, a,
                        (String) method.getSelectedItem(), txnNo.getText().trim(), Session.staffId);
                Ui.info(this, "收款成功（payment_id=" + paymentId + "）");
                dispose();
            } catch (NumberFormatException e) {
                Ui.info(this, "金额格式不正确");
            } catch (Exception e) {
                err(this, e);
            }
        }
    }
}
