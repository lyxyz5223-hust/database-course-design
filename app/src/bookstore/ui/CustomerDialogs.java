package bookstore.ui;

import bookstore.common.Db;
import bookstore.common.Db.Row;
import bookstore.common.Fmt;
import bookstore.common.Json;
import bookstore.common.Session;
import bookstore.service.CustomerService;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.math.BigDecimal;
import java.util.List;

/** 客户相关对话框。 */
public final class CustomerDialogs {

    private CustomerDialogs() {
    }

    private static void err(java.awt.Component c, Exception e) {
        Ui.error(c, e);
    }

    /** 新客户注册（含首个收货地址）。 */
    public static final class Register extends JDialog {
        private static final long serialVersionUID = 1L;
        private final JTextField loginId = Ui.field(14);
        private final JTextField name = Ui.field(14);
        private final JTextField email = Ui.field(14);
        private final JTextField phone = Ui.field(14);
        private final JTextField recipient = Ui.field(14);
        private final JTextField addrPhone = Ui.field(14);
        private final JTextField province = Ui.field(14);
        private final JTextField city = Ui.field(14);
        private final JTextField district = Ui.field(14);
        private final JTextField detail = Ui.field(14);
        private final JTextField postal = Ui.field(14);

        public Register(Window owner) {
            super(owner, "新客户注册", ModalityType.APPLICATION_MODAL);
            setSize(560, 560);
            setContentPane(build());
            Ui.center(this);
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(16, 18, 12, 18));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("新客户注册"), BorderLayout.NORTH);

            JPanel form = new JPanel(new GridLayout(6, 4, 8, 8));
            form.setOpaque(false);
            form.add(Ui.label("登录名 *"));
            form.add(loginId);
            form.add(Ui.label("姓名 *"));
            form.add(name);
            form.add(Ui.label("邮箱"));
            form.add(email);
            form.add(Ui.label("电话"));
            form.add(phone);
            form.add(Ui.label("收货人 *"));
            form.add(recipient);
            form.add(Ui.label("收货电话 *"));
            form.add(addrPhone);
            form.add(Ui.label("省 *"));
            form.add(province);
            form.add(Ui.label("市 *"));
            form.add(city);
            form.add(Ui.label("区 *"));
            form.add(district);
            form.add(Ui.label("详细地址 *"));
            form.add(detail);
            form.add(Ui.label("邮编"));
            form.add(postal);
            form.add(new JLabel());
            form.add(new JLabel());
            root.add(form, BorderLayout.CENTER);

            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton cancel = Ui.button("取消");
            cancel.addActionListener(e -> dispose());
            JButton save = Ui.primary("注册");
            save.addActionListener(e -> save());
            foot.add(cancel);
            foot.add(save);
            root.add(foot, BorderLayout.SOUTH);
            return root;
        }

        private void save() {
            try {
                long id = CustomerService.register(loginId.getText().trim(), name.getText().trim(),
                        email.getText().trim(), phone.getText().trim(), recipient.getText().trim(),
                        addrPhone.getText().trim(), province.getText().trim(), city.getText().trim(),
                        district.getText().trim(), detail.getText().trim(), postal.getText().trim());
                Ui.info(this, "客户注册成功（customer_id=" + id + "），初始密码为 demo123");
                dispose();
            } catch (Exception e) {
                err(this, e);
            }
        }
    }

    /** 调整信用等级。 */
    public static final class ChangeLevel extends JDialog {
        private static final long serialVersionUID = 1L;
        private final long customerId;
        private final JComboBox<Ui.Item> level = new JComboBox<>();
        private final JTextField reason = Ui.field(20);

        public ChangeLevel(Window owner, long customerId) {
            super(owner, "调整信用等级", ModalityType.APPLICATION_MODAL);
            this.customerId = customerId;
            setSize(460, 300);
            setContentPane(build());
            Ui.center(this);
            load();
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(16, 18, 12, 18));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("调整信用等级"), BorderLayout.NORTH);
            JPanel form = new JPanel(new GridLayout(2, 2, 8, 8));
            form.setOpaque(false);
            form.add(Ui.label("新等级"));
            form.add(level);
            form.add(Ui.label("调整原因"));
            form.add(reason);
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
                Row c = CustomerService.customer(customerId);
                for (Row r : CustomerService.creditLevels()) {
                    level.addItem(new Ui.Item(r.lng("credit_level_id"), r.str("level_name")
                            + "（折扣 " + Fmt.money(r.money("discount_rate")) + "，可透支 "
                            + Fmt.money(r.money("overdraft_limit")) + "）"));
                }
                if (c != null) {
                    for (int i = 0; i < level.getItemCount(); i++) {
                        if (level.getItemAt(i).id == c.lng("credit_level_id")) level.setSelectedIndex(i);
                    }
                }
            } catch (Exception e) {
                err(this, e);
            }
        }

        private void save() {
            try {
                Ui.Item lv = (Ui.Item) level.getSelectedItem();
                if (lv == null) return;
                CustomerService.changeCreditLevel(customerId, (int) lv.id, reason.getText().trim(), Session.staffId);
                Ui.info(this, "信用等级已调整");
                dispose();
            } catch (Exception e) {
                err(this, e);
            }
        }
    }

    /** 客户详情：收货地址、资金流水、待收款订单。 */
    public static final class Detail extends JDialog {
        private static final long serialVersionUID = 1L;
        private final long customerId;

        Detail(Window owner, long customerId) {
            super(owner, "客户详情", ModalityType.APPLICATION_MODAL);
            this.customerId = customerId;
            setSize(820, 560);
            setContentPane(build());
            Ui.center(this);
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 8));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("客户详情"), BorderLayout.NORTH);

            JTabbedPane tabs = new JTabbedPane();
            GridTableModel addr = new GridTableModel(
                    new String[]{"收货人", "电话", "省", "市", "区", "详细地址", "邮编", "默认"},
                    new String[]{"recipient", "phone", "province", "city", "district", "detail", "postal_code", "is_default"});
            addr.format("is_default", GridTableModel.LABEL);
            JTable addrTable = Ui.table(addr);
            GridTableModel txn = new GridTableModel(
                    new String[]{"时间", "类型", "变动金额", "余额", "说明"},
                    new String[]{"created_at", "txn_type", "amount", "balance_after", "note"});
            txn.format("created_at", GridTableModel.DATE);
            txn.format("txn_type", GridTableModel.LABEL);
            txn.format("amount", GridTableModel.MONEY);
            txn.format("balance_after", GridTableModel.MONEY);
            JTable txnTable = Ui.table(txn);
            GridTableModel orders = new GridTableModel(
                    new String[]{"订单号", "状态", "总额", "未结算", "下单日期"},
                    new String[]{"order_no", "status", "total_amount", "unsettled_amount", "order_date"});
            orders.format("status", GridTableModel.LABEL);
            orders.format("total_amount", GridTableModel.MONEY);
            orders.format("unsettled_amount", GridTableModel.MONEY);
            orders.format("order_date", GridTableModel.DATE);
            JTable orderTable = Ui.table(orders);

            tabs.add("收货地址", Ui.scroll(addrTable));
            tabs.add("资金流水", Ui.scroll(txnTable));
            tabs.add("待收款订单", Ui.scroll(orderTable));
            root.add(tabs, BorderLayout.CENTER);

            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton pay = Ui.primary("对选中订单收款");
            pay.addActionListener(e -> {
                int r = orderTable.getSelectedRow();
                if (r < 0) {
                    Ui.info(this, "请选择一张未结清订单");
                    return;
                }
                Row o = orders.rowAt(orderTable.convertRowIndexToModel(r));
                new OrderDialogs.Pay(this, customerId, o.lng("order_id")).setVisible(true);
                reload(orders);
            });
            JButton close = Ui.button("关闭");
            close.addActionListener(e -> dispose());
            foot.add(close);
            foot.add(pay);
            root.add(foot, BorderLayout.SOUTH);

            try {
                addr.setRows(CustomerService.addresses(customerId));
                txn.setRows(CustomerService.transactions(customerId));
                reload(orders);
            } catch (Exception e) {
                err(this, e);
            }
            return root;
        }

        private void reload(GridTableModel orders) {
            try {
                List<Row> rows = Db.query("SELECT order_id, order_no, status, total_amount, unsettled_amount, order_date"
                        + " FROM v_order_summary WHERE customer_id=? AND unsettled_amount > 0 ORDER BY order_id DESC",
                        customerId);
                orders.setRows(rows);
            } catch (Exception e) {
                err(this, e);
            }
        }
    }
}
