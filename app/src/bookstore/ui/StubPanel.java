package bookstore.ui;

import javax.swing.JLabel;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Font;

/** 占位面板（功能开发中）。 */
public final class StubPanel extends ModulePanel {

    private static final long serialVersionUID = 1L;

    public StubPanel(String title) {
        super();
        removeAll();
        setLayout(new BorderLayout());
        add(header(title, "功能模块"), BorderLayout.NORTH);
        JLabel hint = new JLabel("「" + title + "」界面建设中");
        hint.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 15));
        hint.setForeground(Ui.MUTED);
        hint.setBorder(new EmptyBorder(40, 20, 40, 20));
        add(hint, BorderLayout.CENTER);
    }

    @Override
    public void refresh() {
        // 无数据
    }
}
