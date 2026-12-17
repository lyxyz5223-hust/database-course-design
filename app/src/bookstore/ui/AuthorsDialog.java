package bookstore.ui;

import bookstore.common.Db.Row;
import bookstore.service.CatalogService;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;

/** 维护一本书的作者（≤4）与关键字（≤10）。 */
public final class AuthorsDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final long bookId;
    private final JTextArea authors = new JTextArea(4, 30);
    private final JTextArea keywords = new JTextArea(5, 30);

    public AuthorsDialog(Window owner, long bookId) {
        super(owner, "作者与关键字", ModalityType.APPLICATION_MODAL);
        this.bookId = bookId;
        setSize(420, 480);
        setContentPane(build());
        Ui.center(this);
        load();
    }

    private JPanel build() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(new EmptyBorder(16, 18, 12, 18));
        root.setBackground(Color.WHITE);
        root.add(Ui.heading("作者与关键字"), BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(Ui.label("作者（每行一个，最多 4 个，顺序即作者序）"));
        body.add(Box.createVerticalStrut(4));
        body.add(scrollOfText(authors));
        body.add(Box.createVerticalStrut(10));
        body.add(Ui.label("关键字（每行一个，最多 10 个）"));
        body.add(Box.createVerticalStrut(4));
        body.add(scrollOfText(keywords));
        root.add(body, BorderLayout.CENTER);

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

    private JScrollPane scrollOfText(JTextArea area) {
        area.setFont(Ui.FONT);
        area.setLineWrap(true);
        return Ui.scroll(area);
    }

    private void load() {
        attempt(() -> {
            StringBuilder a = new StringBuilder();
            for (Row r : CatalogService.authorsOf(bookId)) {
                if (a.length() > 0) a.append('\n');
                a.append(r.str("name"));
            }
            authors.setText(a.toString());
            StringBuilder k = new StringBuilder();
            for (Row r : CatalogService.keywordsOf(bookId)) {
                if (k.length() > 0) k.append('\n');
                k.append(r.str("keyword"));
            }
            keywords.setText(k.toString());
        });
    }

    private void save() {
        attempt(() -> {
            List<String> a = lines(authors.getText());
            List<String> k = lines(keywords.getText());
            if (a.size() > 4) {
                Ui.info(this, "作者最多 4 位（数据库约束）");
                return;
            }
            if (k.size() > 10) {
                Ui.info(this, "关键字最多 10 个（数据库约束）");
                return;
            }
            CatalogService.setAuthors(bookId, a);
            CatalogService.setKeywords(bookId, k);
            Ui.info(this, "作者与关键字已保存");
            dispose();
        });
    }

    private List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        for (String s : text.split("\\R")) {
            String t = s.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    private void attempt(SqlAction action) {
        try {
            action.run();
        } catch (Exception e) {
            Ui.error(this, e);
        }
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws Exception;
    }
}
