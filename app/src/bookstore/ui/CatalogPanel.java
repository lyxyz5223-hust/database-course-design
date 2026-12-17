package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.service.CatalogService;

import javax.swing.JButton;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** 供书目录：图书档案、作者与关键字、套装组成。 */
public final class CatalogPanel extends ModulePanel {

    private static final long serialVersionUID = 1L;

    private final GridTableModel model = new GridTableModel(
            new String[]{"ISBN", "书名", "出版社", "类型", "定价", "作者", "关键字", "在售", "可售"},
            new String[]{"isbn", "title", "publisher_name", "book_type", "list_price",
                    "authors", "keywords", "on_hand_qty", "available_qty"});
    private final JTable table = Ui.table(model);
    private final JTextField search = Ui.field(22);

    public CatalogPanel() {
        model.format("list_price", GridTableModel.MONEY);
        model.format("book_type", GridTableModel.LABEL);

        JButton query = Ui.primary("查询");
        query.addActionListener(e -> refresh());
        JButton reset = Ui.button("清空");
        reset.addActionListener(e -> {
            search.setText("");
            refresh();
        });
        JButton add = Ui.button("新增图书");
        add.addActionListener(e -> {
            new BookDialog(SwingUtilities.getWindowAncestor(this), null).setVisible(true);
            refresh();
        });
        JButton edit = Ui.button("编辑");
        edit.addActionListener(e -> editSelected());
        JButton authors = Ui.button("作者 / 关键字");
        authors.addActionListener(e -> {
            Long id = selectedId();
            if (id != null) {
                new AuthorsDialog(SwingUtilities.getWindowAncestor(this), id).setVisible(true);
                refresh();
            }
        });
        JButton components = Ui.button("套装组成");
        components.addActionListener(e -> {
            Long id = selectedId();
            if (id != null) new ComponentsDialog(SwingUtilities.getWindowAncestor(this), id).setVisible(true);
        });
        JButton reload = Ui.button("刷新");
        reload.addActionListener(e -> refresh());

        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { refresh(); }
            @Override public void removeUpdate(DocumentEvent e) { refresh(); }
            @Override public void changedUpdate(DocumentEvent e) { refresh(); }
        });

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) editSelected();
            }
        });

        JScrollPane scroll = Ui.scroll(table);
        widths(table, 110, 230, 110, 55, 70, 150, 150, 50, 50);

        setLayout(new java.awt.BorderLayout(0, 10));
        add(header("供书目录", "图书档案维护：目录信息、作者与关键字、套装组成", search, query, reset, add, edit,
                authors, components, reload), java.awt.BorderLayout.NORTH);
        add(scroll, java.awt.BorderLayout.CENTER);
        refresh();
    }

    private Long selectedId() {
        int row = table.getSelectedRow();
        if (row < 0) {
            Ui.info(this, "请先在列表中选择一本书");
            return null;
        }
        return model.rowAt(table.convertRowIndexToModel(row)).lng("book_id");
    }

    private void editSelected() {
        Long id = selectedId();
        if (id == null) return;
        new BookDialog(SwingUtilities.getWindowAncestor(this), id).setVisible(true);
        refresh();
    }

    @Override
    public void refresh() {
        attempt(() -> model.setRows(CatalogService.catalog(search.getText().trim())));
    }
}
