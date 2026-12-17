package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.service.CatalogService;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;

/** 套装组成：查看并登记套装内分册（≤8 卷）。 */
public final class ComponentsDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final long setId;
    private final GridTableModel model = new GridTableModel(
            new String[]{"卷号", "分册名", "分册 ISBN", "说明"},
            new String[]{"component_no", "component_title", "component_isbn", "note"});
    private final JTable table = Ui.table(model);
    private final JTextField title = Ui.field(16);
    private final JTextField isbn = Ui.field(16);
    private final JTextField note = Ui.field(16);

    public ComponentsDialog(Window owner, long setId) {
        super(owner, "套装组成", ModalityType.APPLICATION_MODAL);
        this.setId = setId;
        setSize(560, 420);
        setContentPane(build());
        Ui.center(this);
        refresh();
    }

    private JPanel build() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(new EmptyBorder(16, 18, 12, 18));
        root.setBackground(Color.WHITE);
        root.add(Ui.heading("套装组成（book_id=" + setId + "）"), BorderLayout.NORTH);
        root.add(Ui.scroll(table), BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout(0, 8));
        south.setOpaque(false);

        JPanel form = new JPanel(new GridLayout(1, 4, 8, 0));
        form.setOpaque(false);
        form.add(title);
        form.add(isbn);
        form.add(note);
        JButton add = Ui.primary("添加分册");
        add.addActionListener(e -> addComponent());
        form.add(add);

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        foot.setOpaque(false);
        JButton close = Ui.button("关闭");
        close.addActionListener(e -> dispose());
        foot.add(close);

        south.add(form, BorderLayout.NORTH);
        south.add(foot, BorderLayout.SOUTH);
        root.add(south, BorderLayout.SOUTH);
        return root;
    }

    private void addComponent() {
        try {
            if (title.getText().isBlank() || isbn.getText().isBlank()) {
                Ui.info(this, "分册名与 ISBN 不能为空");
                return;
            }
            CatalogService.addComponent(setId, title.getText().trim(), isbn.getText().trim(), note.getText().trim());
            title.setText("");
            isbn.setText("");
            note.setText("");
            refresh();
        } catch (Exception e) {
            Ui.error(this, e);
        }
    }

    private void refresh() {
        try {
            model.setRows(CatalogService.components(setId));
            int[] w = {60, 200, 180, 200};
            for (int i = 0; i < w.length && i < table.getColumnCount(); i++) {
                table.getColumnModel().getColumn(i).setPreferredWidth(w[i]);
            }
        } catch (Exception e) {
            Ui.error(this, e);
        }
    }
}
