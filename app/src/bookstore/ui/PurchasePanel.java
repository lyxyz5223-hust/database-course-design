package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.common.Fmt;
import bookstore.service.PurchaseService;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.util.List;

/** 采购管理：供应商采购单、分批收货验收、缺书单。 */
public final class PurchasePanel extends ModulePanel {

    private static final long serialVersionUID = 1L;

    private final GridTableModel model = new GridTableModel(
            new String[]{"采购单号", "供应商", "状态", "下单日期", "预计到货", "金额", "订购量", "已收量", "收验"},
            new String[]{"po_no", "supplier_name", "status", "order_date", "expected_date", "total_amount",
                    "ordered_qty", "received_qty", "receive_state"});
    private final JTable table = Ui.table(model);

    public PurchasePanel() {
        model.format("status", GridTableModel.LABEL);
        model.format("total_amount", GridTableModel.MONEY);
        model.format("order_date", GridTableModel.DATE);
        model.format("expected_date", GridTableModel.DATE);
        model.format("receive_state", GridTableModel.LABEL);

        JButton reload = Ui.button("刷新");
        reload.addActionListener(e -> refresh());

        JButton create = Ui.primary("新建采购单");
        create.addActionListener(e -> {
            new PurchaseDialogs.NewPurchase(SwingUtilities.getWindowAncestor(this)).setVisible(true);
            refresh();
        });

        JButton receive = Ui.button("收货验收");
        receive.addActionListener(e -> {
            Long poId = selectedPo();
            if (poId != null) {
                new PurchaseDialogs.Receive(SwingUtilities.getWindowAncestor(this), poId).setVisible(true);
                refresh();
            }
        });

        JButton lines = Ui.button("查看明细");
        lines.addActionListener(e -> {
            Long poId = selectedPo();
            if (poId != null) new LinesDialog(SwingUtilities.getWindowAncestor(this), poId).setVisible(true);
        });

        JButton shortages = Ui.button("缺书单");
        shortages.addActionListener(e -> new PurchaseDialogs.ShortageList(SwingUtilities.getWindowAncestor(this)).setVisible(true));

        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    Long poId = selectedPo();
                    if (poId != null) new LinesDialog(SwingUtilities.getWindowAncestor(PurchasePanel.this), poId).setVisible(true);
                }
            }
        });

        setLayout(new BorderLayout(0, 10));
        add(header("采购管理", "向供应商下单 · 分批收货入库 · 缺书单与到货分配", reload, create, receive, lines, shortages),
                BorderLayout.NORTH);
        add(Ui.scroll(table), BorderLayout.CENTER);
        widths(table, 200, 130, 70, 145, 115, 85, 60, 60, 85);
        refresh();
    }

    private Long selectedPo() {
        int r = table.getSelectedRow();
        if (r < 0) {
            Ui.info(this, "请先选择一张采购单");
            return null;
        }
        return model.rowAt(table.convertRowIndexToModel(r)).lng("po_id");
    }

    @Override
    public void refresh() {
        attempt(() -> model.setRows(PurchaseService.list()));
    }

    /** 采购单明细。 */
    private static final class LinesDialog extends JDialog {
        private static final long serialVersionUID = 1L;

        LinesDialog(java.awt.Window owner, long poId) {
            super(owner, "采购单明细", ModalityType.APPLICATION_MODAL);
            setSize(680, 400);
            DefaultTableModel m = new DefaultTableModel(
                    new Object[]{"行号", "图书", "订购", "已收", "进价", "状态"}, 0) {
                private static final long serialVersionUID = 1L;
                @Override
                public boolean isCellEditable(int r, int c) {
                    return false;
                }
            };
            JTable t = new JTable(m);
            try {
                for (Row r : PurchaseService.lines(poId)) {
                    m.addRow(new Object[]{r.integer("line_no"), r.str("book_title"), r.integer("quantity"),
                            r.integer("received_qty"), Fmt.money(r.money("unit_cost")),
                            Fmt.label(r.str("status"))});
                }
            } catch (Exception e) {
                Ui.error(this, e);
            }
            JPanel root = new JPanel(new BorderLayout(0, 8));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("采购单明细"), BorderLayout.NORTH);
            root.add(Ui.scroll(t), BorderLayout.CENTER);
            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton close = Ui.button("关闭");
            close.addActionListener(e -> dispose());
            foot.add(close);
            root.add(foot, BorderLayout.SOUTH);
            setContentPane(root);
            Ui.center(this);
        }
    }
}
