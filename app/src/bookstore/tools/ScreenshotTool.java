package bookstore.tools;

import bookstore.common.Session;
import bookstore.ui.LoginFrame;
import bookstore.ui.MainFrame;
import bookstore.ui.Ui;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Method;

/**
 * 文档截图工具：在离屏位置渲染内部业务端（C/S）各界面并输出 PNG。
 *
 * 用法（需先建好 bookstore 数据库）：
 *   java -cp "app\build\classes;app\build\classes\mysql-connector-j-8.4.0.jar" \
 *        bookstore.tools.ScreenshotTool docs\screenshots
 *
 * 输出：01-登录页.png、02-主界面-供书目录.png、08~12 各模块界面。
 */
public final class ScreenshotTool {

    private ScreenshotTool() {
    }

    public static void main(String[] args) throws Exception {
        Ui.install();
        File outDir = new File(args.length > 0 ? args[0] : "docs/screenshots");
        if (!outDir.exists() && !outDir.mkdirs()) {
            throw new IllegalStateException("无法创建输出目录：" + outDir.getAbsolutePath());
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                LoginFrame login = new LoginFrame();
                login.setLocation(-20000, -20000);
                login.setVisible(true);
                login.validate();
                render(login, new File(outDir, "01-登录页.png"));
                login.dispose();

                Session.signIn(1L, "admin", "系统管理员", "ADMIN");
                MainFrame frame = new MainFrame();
                frame.setLocation(-20000, -20000);
                frame.setVisible(true);
                frame.validate();

                Method show = MainFrame.class.getDeclaredMethod("show", String.class);
                show.setAccessible(true);
                String[][] modules = {
                        {"02-主界面-供书目录.png", "catalog"},
                        {"08-主界面-库存管理.png", "inventory"},
                        {"09-主界面-采购管理.png", "purchase"},
                        {"10-主界面-客户管理.png", "customers"},
                        {"11-主界面-订单发货.png", "orders"},
                        {"12-主界面-供应商管理.png", "suppliers"}
                };
                for (String[] m : modules) {
                    show.invoke(frame, m[1]);
                    frame.validate();
                    render(frame, new File(outDir, m[0]));
                }
                frame.dispose();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        System.out.println("截图已输出到：" + outDir.getAbsolutePath());
        // MainFrame 默认 EXIT_ON_CLOSE，dispose 后若仍有非守护 EDT 线程则主动退出
        System.exit(0);
    }

    private static void render(javax.swing.JFrame frame, File out) throws Exception {
        java.awt.Container content = frame.getContentPane();
        int w = content.getWidth();
        int h = content.getHeight();
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        content.paint(g);
        g.dispose();
        ImageIO.write(img, "png", out);
        System.out.println("saved " + out.getName() + " (" + w + "x" + h + ")");
    }
}
