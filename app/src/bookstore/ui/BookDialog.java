package bookstore.ui;

import bookstore.common.Db;
import bookstore.common.Db.Row;
import bookstore.service.CatalogService;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.math.BigDecimal;
import java.util.List;

/** 图书新增 / 编辑对话框。 */
public final class BookDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final Long bookId;
    private final JTextField isbn = Ui.field(20);
    private final JTextField title = Ui.field(20);
    private final JTextField subtitle = Ui.field(20);
    private final JComboBox<Ui.Item> publisher = new JComboBox<>();
    private final JTextField price = Ui.field(10);
    private final JTextField edition = Ui.field(10);
    private final JTextField language = Ui.field(10);
    private final JTextField pages = Ui.field(8);
    private final JComboBox<String> type = new JComboBox<>(new String[]{"SINGLE", "SET"});
    private final JComboBox<String> status = new JComboBox<>(new String[]{"ON_SALE", "OFF_SALE", "PREORDER"});
    private final JTextField safety = Ui.field(6);
    private final JLabel typeLabel = new JLabel("单册");
    private final JLabel statusLabel = new JLabel("在售");

    public BookDialog(Window owner, Long bookId) {
        super(owner, bookId == null ? "新增图书" : "编辑图书", ModalityType.APPLICATION_MODAL);
        this.bookId = bookId;
        setSize(560, 640);
        setContentPane(build());
        Ui.center(this);
        load();
    }

    private JPanel build() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBorder(new EmptyBorder(18, 20, 16, 20));
        root.setBackground(java.awt.Color.WHITE);

        javax.swing.JLabel head = Ui.heading(bookId == null ? "新增图书" : "编辑图书");
        root.add(head, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(5, 4, 5, 4);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        int y = 0;

        addRow(form, gc, y++, "ISBN *", isbn);
        addRow(form, gc, y++, "书名 *", title);
        addRow(form, gc, y++, "副标题", subtitle);
        addRow(form, gc, y++, "出版社 *", publisher);
        addRow(form, gc, y++, "定价（元）*", price);
        addRow(form, gc, y++, "版次", edition);
        addRow(form, gc, y++, "语言", language);
        addRow(form, gc, y++, "页数", pages);
        addRow(form, gc, y++, "类型", type);
        addRow(form, gc, y++, "销售状态", status);
        addRow(form, gc, y++, "安全库存", safety);

        root.add(form, BorderLayout.CENTER);

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        foot.setOpaque(false);
        JButton cancel = Ui.button("取消");
        cancel.addActionListener(e -> dispose());
        JButton save = Ui.primary("保存");
        save.addActionListener(e -> save());
        foot.add(cancel);
        foot.add(save);
        root.add(foot, BorderLayout.SOUTH);
        return root;
    }

    private void addRow(JPanel form, GridBagConstraints gc, int y, String label, java.awt.Component comp) {
        JLabel l = Ui.label(label);
        gc.gridx = 0;
        gc.gridy = y;
        gc.weightx = 0;
        form.add(l, gc);
        gc.gridx = 1;
        gc.weightx = 1;
        comp.setMinimumSize(new Dimension(200, 34));
        form.add(comp, gc);
    }

    private void load() {
        try {
            for (Row p : CatalogService.publishers()) {
                publisher.addItem(new Ui.Item(p.lng("publisher_id"), p.str("name")));
            }
            if (bookId != null) {
                Row b = CatalogService.book(bookId);
                if (b != null) {
                    isbn.setText(b.str("isbn"));
                    title.setText(b.str("title"));
                    subtitle.setText(b.str("subtitle"));
                    selectPublisher(b.lng("publisher_id"));
                    price.setText(b.money("list_price").toPlainString());
                    edition.setText(b.str("edition"));
                    language.setText(b.str("language"));
                    pages.setText(b.get("page_count") == null ? "" : String.valueOf(b.integer("page_count")));
                    type.setSelectedItem(b.str("book_type", "SINGLE"));
                    status.setSelectedItem(b.str("sale_status", "ON_SALE"));
                    Row inv = Db.one("SELECT safety_stock FROM inventory WHERE book_id=?", bookId);
                    safety.setText(inv == null ? "5" : String.valueOf(inv.integer("safety_stock")));
                }
            } else {
                status.setSelectedItem("ON_SALE");
                type.setSelectedItem("SINGLE");
                safety.setText("5");
            }
        } catch (Exception e) {
            Ui.error(this, e);
        }
    }

    private void selectPublisher(long id) {
        for (int i = 0; i < publisher.getItemCount(); i++) {
            if (publisher.getItemAt(i).id == id) {
                publisher.setSelectedIndex(i);
                return;
            }
        }
    }

    private void save() {
        try {
            String isbnText = isbn.getText().trim();
            String titleText = title.getText().trim();
            if (isbnText.isEmpty() || titleText.isEmpty()) {
                Ui.info(this, "ISBN 与书名为必填项");
                return;
            }
            Ui.Item pub = (Ui.Item) publisher.getSelectedItem();
            if (pub == null) {
                Ui.info(this, "请选择出版社");
                return;
            }
            BigDecimal p = new BigDecimal(price.getText().trim());
            Integer pageCount = pages.getText().isBlank() ? null : Integer.parseInt(pages.getText().trim());
            if (bookId == null) {
                int safetyStock = safety.getText().isBlank() ? 5 : Integer.parseInt(safety.getText().trim());
                long id = CatalogService.createBook(isbnText, titleText, base(subtitle.getText()),
                        pub.id, p, base(edition.getText()), base(language.getText()), pageCount,
                        (String) type.getSelectedItem(), (String) status.getSelectedItem(), safetyStock);
                Ui.info(this, "图书已创建（book_id=" + id + "），可继续维护作者与关键字");
                dispose();
            } else {
                CatalogService.updateBook(bookId, titleText, base(subtitle.getText()), pub.id, p,
                        base(edition.getText()), base(language.getText()), pageCount,
                        (String) type.getSelectedItem(), (String) status.getSelectedItem());
                Row inv = Db.one("SELECT safety_stock FROM inventory WHERE book_id=?", bookId);
                if (inv != null && !safety.getText().isBlank()) {
                    Db.update("UPDATE inventory SET safety_stock=? WHERE book_id=?", Integer.parseInt(safety.getText().trim()), bookId);
                }
                Ui.info(this, "图书信息已保存");
                dispose();
            }
        } catch (NumberFormatException e) {
            Ui.info(this, "数字格式不正确：定价/页数/安全库存");
        } catch (Exception e) {
            Ui.error(this, e);
        }
    }

    private String base(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
