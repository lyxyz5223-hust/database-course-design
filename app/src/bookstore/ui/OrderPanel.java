package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.common.Session;
import bookstore.service.OrderService;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.util.List;

/** 顾客订单与发货管理。 */
public final class OrderPanel extends ModulePanel {

    private static final long serialVersionUID = 1L;

    /** 筛选下拉：显示中文，实际按 sales_order.status 枚举（ck_order_status）查询。 */
    private static final String[] STATUS_LABELS = {
            "全部", "待处理", "处理中", "部分发货", "已发货", "已完成", "已取消"};
    private static final String[] STATUS_CODES = {
            null, "PENDING", "PROCESSING", "PARTIALLY_SHIPPED", "SHIPPED", "COMPLETED", "CANCELLED"};

    private final GridTableModel model = new GridTableModel(
            new String[]{"订单号", "客户", "下单日期", "状态", "支付", "总额", "已结算", "未结算", "件数", "已发"},
            new String[]{"order_no", "customer_name", "order_date", "status", "payment_status", "total_amount",
                    "settled_amount", "unsettled_amount", "total_qty", "shipped_qty"});
    private final JTable table = Ui.table(model);
    private final JComboBox<String> filter = new JComboBox<>(STATUS_LABELS);

    public OrderPanel() {
        model.format("status", GridTableModel.LABEL);
        model.format("payment_status", GridTableModel.LABEL);
        model.format("total_amount", GridTableModel.MONEY);
        model.format("settled_amount", GridTableModel.MONEY);
        model.format("unsettled_amount", GridTableModel.MONEY);
        model.format("order_date", GridTableModel.DATE);

        filter.addActionListener(e -> refresh());

        JButton reload = Ui.button("刷新");
        reload.addActionListener(e -> refresh());
        JButton detail = Ui.button("明细");
        detail.addActionListener(e -> {
            Long id = selectedOrder();
            if (id != null) new OrderDialogs.Detail(SwingUtilities.getWindowAncestor(this), id).setVisible(true);
        });
        JButton create = Ui.primary("新建订单");
        create.addActionListener(e -> {
            new OrderDialogs.PlaceOrder(SwingUtilities.getWindowAncestor(this)).setVisible(true);
            refresh();
        });
        JButton pay = Ui.button("收款");
        pay.addActionListener(e -> {
            Row row = selectedRow();
            if (row != null) {
                new OrderDialogs.Pay(SwingUtilities.getWindowAncestor(this), row.lng("customer_id"),
                        row.lng("order_id")).setVisible(true);
                refresh();
            }
        });
        JButton ship = Ui.button("发货");
        ship.addActionListener(e -> {
            Long id = selectedOrder();
            if (id != null) {
                new OrderDialogs.Ship(SwingUtilities.getWindowAncestor(this), id).setVisible(true);
                refresh();
            }
        });
        JButton deliver = Ui.button("确认送达");
        deliver.addActionListener(e -> {
            Long id = selectedOrder();
            if (id != null) {
                new DeliverDialog(SwingUtilities.getWindowAncestor(this), id).setVisible(true);
                refresh();
            }
        });
        JButton cancel = Ui.danger("取消订单");
        cancel.addActionListener(e -> cancelOrder());

        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    Long id = selectedOrder();
                    if (id != null) new OrderDialogs.Detail(SwingUtilities.getWindowAncestor(OrderPanel.this), id).setVisible(true);
                }
            }
        });

        setLayout(new BorderLayout(0, 10));
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tools.setOpaque(false);
        tools.add(Ui.label("状态"));
        tools.add(filter);
        tools.add(reload);
        tools.add(create);
        tools.add(pay);
        tools.add(ship);
        tools.add(deliver);
        tools.add(cancel);
        tools.add(detail);
        JPanel head = new JPanel(new BorderLayout(0, 8));
        head.setOpaque(false);
        head.add(header("订单发货", "代客下单 · 收款结算 · 分批发货 · 确认送达", tools), BorderLayout.NORTH);
        add(head, BorderLayout.NORTH);
        add(Ui.scroll(table), BorderLayout.CENTER);
        widths(table, 200, 90, 145, 80, 80, 80, 80, 80, 50, 50);
        refresh();
    }

    private Row selectedRow() {
        int r = table.getSelectedRow();
        if (r < 0) {
            Ui.info(this, "请先选择一张订单");
            return null;
        }
        return model.rowAt(table.convertRowIndexToModel(r));
    }

    private Long selectedOrder() {
        Row row = selectedRow();
        return row == null ? null : row.lng("order_id");
    }

    private void cancelOrder() {
        Row row = selectedRow();
        if (row == null) return;
        String reason = JOptionPane.showInputDialog(this, "取消原因（可留空）：", "取消订单", JOptionPane.QUESTION_MESSAGE);
        if (reason == null) return;
        attempt(() -> {
            OrderService.cancel(row.lng("order_id"), Session.staffId, reason.trim());
            ok("订单已取消，库存预留已释放", this::refresh);
        });
    }

    @Override
    public void refresh() {
        attempt(() -> {
            int idx = filter.getSelectedIndex();
            String s = idx < 0 ? null : STATUS_CODES[idx];
            List<Row> rows = OrderService.list(s);
            model.setRows(rows);
        });
    }

    /** 选择发货单并确认送达。 */
    private static final class DeliverDialog extends JDialog {
        private static final long serialVersionUID = 1L;

        DeliverDialog(java.awt.Window owner, long orderId) {
            super(owner, "确认送达", ModalityType.APPLICATION_MODAL);
            setSize(560, 360);
            GridTableModel m = new GridTableModel(
                    new String[]{"发货单号", "状态", "发货时间", "运单号"},
                    new String[]{"shipment_id", "ship_no", "status", "shipped_at", "tracking_no"});
            m.format("status", GridTableModel.LABEL);
            m.format("shipped_at", GridTableModel.DATE);
            JTable t = Ui.table(m);
            JPanel root = new JPanel(new BorderLayout(0, 8));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("确认送达"), BorderLayout.NORTH);
            root.add(Ui.scroll(t), BorderLayout.CENTER);
            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton confirm = Ui.primary("确认送达");
            confirm.addActionListener(e -> {
                try {
                    int r = t.getSelectedRow();
                    if (r < 0) {
                        Ui.info(this, "请选择一条已发货的发货单");
                        return;
                    }
                    long shipmentId = m.rowAt(t.convertRowIndexToModel(r)).lng("shipment_id");
                    OrderService.confirmDelivery(shipmentId, Session.staffId);
                    Ui.info(this, "已确认送达");
                    dispose();
                } catch (Exception ex) {
                    Ui.error(this, ex);
                }
            });
            JButton close = Ui.button("关闭");
            close.addActionListener(e -> dispose());
            foot.add(close);
            foot.add(confirm);
            root.add(foot, BorderLayout.SOUTH);
            setContentPane(root);
            Ui.center(this);
            try {
                m.setRows(OrderService.shipments(orderId));
            } catch (Exception e) {
                Ui.error(this, e);
            }
        }
    }
}
