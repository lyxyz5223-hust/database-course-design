package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.common.Fmt;
import bookstore.service.SupplierService;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.math.BigDecimal;

/** 供应商对话框：档案维护与供货目录。 */
public final class SupplierDialog {

    private SupplierDialog() {
    }

    private static void err(java.awt.Component c, Exception e) {
        Ui.error(c, e);
    }

    /** 新增 / 编辑供应商。 */
    public static final class Edit extends JDialog {
        private static final long serialVersionUID = 1L;
        private final Row existing;
        private final JTextField code = Ui.field(14);
        private final JTextField name = Ui.field(16);
        private final JTextField contact = Ui.field(14);
        private final JTextField phone = Ui.field(14);
        private final JTextField email = Ui.field(14);
        private final JTextField address = Ui.field(20);
        private final JTextField taxNo = Ui.field(16);
        private final JTextField rating = Ui.field(6);
        private final JComboBox<String> status = new JComboBox<>(new String[]{"ACTIVE", "INACTIVE"});

        public Edit(Window owner, Row existing) {
            super(owner, existing == null ? "新增供应商" : "编辑供应商", ModalityType.APPLICATION_MODAL);
            this.existing = existing;
            setSize(520, 440);
            setContentPane(build());
            Ui.center(this);
            fill();
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(16, 18, 12, 18));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading(existing == null ? "新增供应商" : "编辑供应商"), BorderLayout.NORTH);

            JPanel form = new JPanel(new GridLayout(5, 4, 8, 8));
            form.setOpaque(false);
            form.add(Ui.label("供应商编码 *"));
            form.add(code);
            form.add(Ui.label("名称 *"));
            form.add(name);
            form.add(Ui.label("联系人"));
            form.add(contact);
            form.add(Ui.label("电话"));
            form.add(phone);
            form.add(Ui.label("邮箱"));
            form.add(email);
            form.add(Ui.label("税号"));
            form.add(taxNo);
            form.add(Ui.label("地址"));
            form.add(address);
            form.add(Ui.label("评级（0-5）"));
            form.add(rating);
            form.add(Ui.label("状态"));
            form.add(status);
            form.add(new JLabel());
            form.add(new JLabel());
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

        private void fill() {
            if (existing == null) {
                rating.setText("4.00");
                return;
            }
            code.setText(existing.str("supplier_code"));
            code.setEditable(false);
            name.setText(existing.str("name"));
            contact.setText(existing.str("contact_name"));
            phone.setText(existing.str("phone"));
            email.setText(existing.str("email"));
            address.setText(existing.str("address"));
            taxNo.setText(existing.str("tax_no"));
            rating.setText(existing.money("rating").toPlainString());
            status.setSelectedItem(existing.str("status", "ACTIVE"));
        }

        private void save() {
            try {
                if (name.getText().isBlank()) {
                    Ui.info(this, "供应商名称不能为空");
                    return;
                }
                BigDecimal r = rating.getText().isBlank() ? BigDecimal.ZERO : new BigDecimal(rating.getText().trim());
                if (existing == null) {
                    if (code.getText().isBlank()) {
                        Ui.info(this, "供应商编码不能为空");
                        return;
                    }
                    long id = SupplierService.createSupplier(code.getText().trim(), name.getText().trim(),
                            contact.getText().trim(), phone.getText().trim(), email.getText().trim(),
                            address.getText().trim(), taxNo.getText().trim(), r);
                    Ui.info(this, "供应商已创建（supplier_id=" + id + "）");
                } else {
                    SupplierService.updateSupplier(existing.lng("supplier_id"), name.getText().trim(),
                            contact.getText().trim(), phone.getText().trim(), email.getText().trim(),
                            address.getText().trim(), (String) status.getSelectedItem(), r);
                    Ui.info(this, "供应商已保存");
                }
                dispose();
            } catch (NumberFormatException e) {
                Ui.info(this, "评级格式不正确");
            } catch (Exception e) {
                err(this, e);
            }
        }
    }

    /** 供货目录：报备供货价、交期、起订量与首选标记。 */
    public static final class Offers extends JDialog {
        private static final long serialVersionUID = 1L;
        private final long supplierId;
        private final GridTableModel model = new GridTableModel(
                new String[]{"图书", "ISBN", "供货价", "交期（天）", "起订量", "首选", "状态", "现有库存"},
                new String[]{"title", "isbn", "supply_price", "lead_time_days", "min_order_qty", "is_preferred",
                        "supply_status", "on_hand_qty"});
        private final JTable table = Ui.table(model);
        private final JComboBox<Ui.Item> book = new JComboBox<>();
        private final JTextField price = Ui.field(8);
        private final JTextField lead = Ui.field(5);
        private final JTextField minQty = Ui.field(5);
        private final JCheckBox preferred = new JCheckBox("设为首选供应商");

        public Offers(Window owner, long supplierId, String supplierName) {
            super(owner, "供货目录 — " + supplierName, ModalityType.APPLICATION_MODAL);
            this.supplierId = supplierId;
            setSize(860, 560);
            setContentPane(build());
            Ui.center(this);
            model.format("supply_price", GridTableModel.MONEY);
            model.format("is_preferred", GridTableModel.LABEL);
            model.format("supply_status", GridTableModel.LABEL);
            loadBooks();
            refresh();
        }

        private JPanel build() {
            JPanel root = new JPanel(new BorderLayout(0, 10));
            root.setBorder(new EmptyBorder(14, 16, 12, 16));
            root.setBackground(Color.WHITE);
            root.add(Ui.heading("供货目录"), BorderLayout.NORTH);
            root.add(Ui.scroll(table), BorderLayout.CENTER);

            JPanel south = new JPanel(new BorderLayout(8, 6));
            south.setOpaque(false);
            JPanel form = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            form.setOpaque(false);
            form.add(Ui.label("图书"));
            form.add(book);
            form.add(Ui.label("供货价"));
            form.add(price);
            form.add(Ui.label("交期"));
            form.add(lead);
            form.add(Ui.label("起订"));
            form.add(minQty);
            form.add(preferred);
            JButton save = Ui.primary("保存报备");
            save.addActionListener(e -> saveOffer());
            form.add(save);
            south.add(form, BorderLayout.WEST);

            JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            foot.setOpaque(false);
            JButton close = Ui.button("关闭");
            close.addActionListener(e -> dispose());
            foot.add(close);
            south.add(foot, BorderLayout.EAST);
            root.add(south, BorderLayout.SOUTH);

            table.getSelectionModel().addListSelectionListener(e -> {
                if (e.getValueIsAdjusting()) return;
                int r = table.getSelectedRow();
                if (r < 0) return;
                Row row = model.rowAt(table.convertRowIndexToModel(r));
                for (int i = 0; i < book.getItemCount(); i++) {
                    if (book.getItemAt(i).id == row.lng("book_id")) {
                        book.setSelectedIndex(i);
                        break;
                    }
                }
                price.setText(row.money("supply_price").toPlainString());
                lead.setText(String.valueOf(row.integer("lead_time_days")));
                minQty.setText(String.valueOf(row.integer("min_order_qty")));
                preferred.setSelected(row.bool("is_preferred"));
            });
            return root;
        }

        private void loadBooks() {
            try {
                for (Row r : SupplierService.books()) {
                    book.addItem(new Ui.Item(r.lng("book_id"), r.str("title") + "（" + r.str("isbn") + "）"));
                }
            } catch (Exception e) {
                Ui.error(this, e);
            }
        }

        private void saveOffer() {
            try {
                Ui.Item b = (Ui.Item) book.getSelectedItem();
                if (b == null) return;
                BigDecimal p = new BigDecimal(price.getText().trim());
                Integer l = lead.getText().isBlank() ? null : Integer.parseInt(lead.getText().trim());
                int m = minQty.getText().isBlank() ? 1 : Integer.parseInt(minQty.getText().trim());
                SupplierService.upsertOffer(supplierId, b.id, p, l, m, preferred.isSelected());
                Ui.info(this, "供货信息已保存");
                refresh();
            } catch (NumberFormatException e) {
                Ui.info(this, "价格/交期/起订量格式不正确");
            } catch (Exception e) {
                Ui.error(this, e);
            }
        }

        private void refresh() {
            try {
                model.setRows(SupplierService.offers(supplierId));
                widths(table, 200, 130, 80, 80, 70, 60, 70, 70);
            } catch (Exception e) {
                Ui.error(this, e);
            }
        }

        private void widths(JTable t, int... w) {
            for (int i = 0; i < w.length && i < t.getColumnCount(); i++) {
                t.getColumnModel().getColumn(i).setPreferredWidth(w[i]);
            }
        }
    }
}
