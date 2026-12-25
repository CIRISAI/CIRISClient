import java.util.*; import java.util.prefs.*; import java.security.*; import java.nio.charset.StandardCharsets; import java.io.File;
/** What the app keeps for one SCRATCH home. `Kept <home>` lists the keys, each with a sign that changes with its value (never the value);
 *  `Kept <home> drop <key>` takes one away; `Kept <home> spoil <key>` leaves something there that can't be read. */
public class Kept { public static void main(String[] a) throws Exception {
 String root = System.getenv("REALNODE_ROOT"), home = new File(a[0]).getCanonicalPath();
 if (root == null || !home.startsWith(new File(root).getCanonicalPath() + "/")) throw new RuntimeException("scratch homes only");
 byte[] d = MessageDigest.getInstance("SHA-256").digest(home.getBytes(StandardCharsets.UTF_8)); StringBuilder n = new StringBuilder("home-"); for (int i = 0; i < 8; i++) n.append(String.format("%02x", d[i]));
 Preferences r = Preferences.userRoot().node("/ai/ciris/mobile/shared/platform"); if (!r.nodeExists(n.toString())) { System.out.println("no settings"); return; }
 Preferences p = r.node(n.toString());
 if (a.length == 3 && a[1].equals("drop")) { p.remove(a[2]); p.flush(); }
 if (a.length == 3 && a[1].equals("spoil")) { p.put(a[2], "bm90IGEgc2VhbGVkIHZhbHVlIGF0IGFsbCwganVzdCB3b3Jkcw=="); p.flush(); }
 for (String k : new TreeSet<>(Arrays.asList(p.keys()))) { byte[] h = MessageDigest.getInstance("SHA-256").digest(p.get(k, "").getBytes(StandardCharsets.UTF_8)); System.out.println(k + " " + String.format("%02x%02x%02x", h[0], h[1], h[2])); } } }
