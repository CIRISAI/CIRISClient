import java.awt.*;
/** Starts the app's own main unchanged and gives its window the height asked for. */
public class Win { public static void main(String[] a) throws Exception {
  int w = Integer.parseInt(System.getenv("WIN_W")), h = Integer.parseInt(System.getenv("WIN_H"));
  Thread t = new Thread(() -> { for (int i = 0; i < 600; i++) { try { Thread.sleep(500); } catch (Exception e) {} for (Window x : Window.getWindows()) if (x.isShowing() && x instanceof Frame && (x.getHeight() != h || x.getWidth() != w)) { EventQueue.invokeLater(() -> x.setSize(w, h)); System.out.println("[Win] sized " + w + "x" + h); } } }); t.setDaemon(true); t.start();
  Class.forName(System.getenv("WIN_MAIN")).getMethod("main", String[].class).invoke(null, (Object) a); } }
