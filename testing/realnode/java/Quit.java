import java.awt.*; import java.awt.event.*; import java.io.File;
/** When the named file appears, the app's own window gets the close event the red button sends. Nothing else. */
public class Quit { public static void premain(String f) { if (f == null) return; Thread t = new Thread(() -> { File x = new File(f); while (true) { try { Thread.sleep(300); } catch (Exception e) {} if (x.exists()) { x.delete(); for (Frame w : Frame.getFrames()) if (w.isShowing()) EventQueue.invokeLater(() -> w.dispatchEvent(new WindowEvent(w, WindowEvent.WINDOW_CLOSING))); } } }); t.setDaemon(true); t.start(); } }
