package bookstore;

import bookstore.ui.LoginFrame;
import bookstore.ui.Ui;
import bookstore.web.WebServer;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/** 程序入口：同时启动内部业务端（C/S，Swing）与顾客商城（B/S，内嵌 HTTP）。 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        Ui.install();
        int port = -1;
        try {
            port = WebServer.start();
        } catch (Exception e) {
            System.err.println("顾客端启动失败：" + e.getMessage());
        }
        final int webPort = port;
        SwingUtilities.invokeLater(() -> {
            new LoginFrame().setVisible(true);
            if (webPort > 0) {
                System.out.println("顾客商城已启动：http://localhost:" + webPort + "/store/");
            } else {
                JOptionPane.showMessageDialog(null,
                        "顾客商城未能启动（端口 8080 可能被占用）。\n内部业务端不受影响。",
                        "提示", JOptionPane.WARNING_MESSAGE);
            }
        });
    }
}
