package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.service.CustomerService;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.FlowLayout;

/** 客户管理：客户档案、信用等级、资金流水、收款。 */
public final class CustomerPanel extends ModulePanel {

    private static final long serialVersionUID = 1L;

    private final GridTableModel model = new GridTableModel(
            new String[]{"登录名", "姓名", "信用等级", "折扣", "余额", "累计消费", "应收", "可用信用", "状态"},
            new String[]{"login_id", "name", "level_name", "discount_rate", "balance", "total_spent",
                    "receivable_amount", "credit_available", "status"});
    private final JTable table = Ui.table(model);
    private final JTextField search = Ui.field(18);

    public CustomerPanel() {
        model.format("discount_rate", GridTableModel.NUM2);
        model.format("balance", GridTableModel.MONEY);
        model.format("total_spent", GridTableModel.MONEY);
        model.format("receivable_amount", GridTableModel.MONEY);
        model.format("credit_available", GridTableModel.MONEY);
        model.format("status", GridTableModel.LABEL);

        JButton query = Ui.primary("查询");
        query.addActionListener(e -> refresh());
        search.addActionListener(e -> refresh());
        JButton reload = Ui.button("刷新");
        reload.addActionListener(e -> refresh());

        JButton register = Ui.button("新客户注册");
        register.addActionListener(e -> {
            new CustomerDialogs.Register(SwingUtilities.getWindowAncestor(this)).setVisible(true);
            refresh();
        });

        JButton level = Ui.button("调整信用等级");
        level.addActionListener(e -> {
            Long id = selectedId();
            if (id != null) {
                new CustomerDialogs.ChangeLevel(SwingUtilities.getWindowAncestor(this), id).setVisible(true);
                refresh();
            }
        });

        JButton detail = Ui.button("客户详情 / 收款");
        detail.addActionListener(e -> {
            Long id = selectedId();
            if (id != null) {
                new CustomerDialogs.Detail(SwingUtilities.getWindowAncestor(this), id).setVisible(true);
                refresh();
            }
        });

        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    Long id = selectedId();
                    if (id != null) new CustomerDialogs.Detail(SwingUtilities.getWindowAncestor(CustomerPanel.this), id).setVisible(true);
                }
            }
        });

        setLayout(new BorderLayout(0, 10));
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tools.setOpaque(false);
        tools.add(search);
        tools.add(query);
        tools.add(reload);
        tools.add(register);
        tools.add(level);
        tools.add(detail);
        add(header("客户管理", "客户档案 · 信用等级 · 资金流水 · 应收与收款", tools), BorderLayout.NORTH);
        add(Ui.scroll(table), BorderLayout.CENTER);
        widths(table, 90, 110, 100, 60, 90, 100, 80, 100, 70);
        refresh();
    }

    private Long selectedId() {
        int r = table.getSelectedRow();
        if (r < 0) {
            Ui.info(this, "请先选择一位客户");
            return null;
        }
        return model.rowAt(table.convertRowIndexToModel(r)).lng("customer_id");
    }

    @Override
    public void refresh() {
        attempt(() -> model.setRows(CustomerService.list(search.getText().trim())));
    }
}
