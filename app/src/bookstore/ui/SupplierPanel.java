package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.common.Fmt;
import bookstore.service.SupplierService;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.FlowLayout;

/** 供应商管理：档案与供货目录。 */
public final class SupplierPanel extends ModulePanel {

    private static final long serialVersionUID = 1L;

    private final GridTableModel model = new GridTableModel(
            new String[]{"编码", "名称", "联系人", "电话", "邮箱", "地址", "状态", "评级", "供书数"},
            new String[]{"supplier_code", "name", "contact_name", "phone", "email", "address", "status",
                    "rating", "book_count"});
    private final JTable table = Ui.table(model);

    public SupplierPanel() {
        model.format("status", GridTableModel.LABEL);
        model.format("rating", GridTableModel.NUM2);

        JButton reload = Ui.button("刷新");
        reload.addActionListener(e -> refresh());
        JButton create = Ui.primary("新增供应商");
        create.addActionListener(e -> {
            new SupplierDialog.Edit(SwingUtilities.getWindowAncestor(this), null).setVisible(true);
            refresh();
        });
        JButton edit = Ui.button("编辑");
        edit.addActionListener(e -> {
            Row row = selected();
            if (row != null) {
                new SupplierDialog.Edit(SwingUtilities.getWindowAncestor(this), row).setVisible(true);
                refresh();
            }
        });
        JButton offers = Ui.button("供货目录");
        offers.addActionListener(e -> {
            Row row = selected();
            if (row != null) {
                new SupplierDialog.Offers(SwingUtilities.getWindowAncestor(this), row.lng("supplier_id"),
                        row.str("name")).setVisible(true);
            }
        });

        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    Row row = selected();
                    if (row != null) {
                        new SupplierDialog.Offers(SwingUtilities.getWindowAncestor(SupplierPanel.this),
                                row.lng("supplier_id"), row.str("name")).setVisible(true);
                    }
                }
            }
        });

        setLayout(new BorderLayout(0, 10));
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        tools.setOpaque(false);
        tools.add(reload);
        tools.add(create);
        tools.add(edit);
        tools.add(offers);
        add(header("供应商管理", "供应商档案 · 供货报备（价格 / 交期 / 起订量 / 首选）", tools), BorderLayout.NORTH);
        add(Ui.scroll(table), BorderLayout.CENTER);
        widths(table, 80, 180, 80, 110, 150, 200, 60, 50, 60);
        refresh();
    }

    private Row selected() {
        int r = table.getSelectedRow();
        if (r < 0) {
            Ui.info(this, "请先选择一家供应商");
            return null;
        }
        return model.rowAt(table.convertRowIndexToModel(r));
    }

    @Override
    public void refresh() {
        attempt(() -> model.setRows(SupplierService.list()));
    }
}
