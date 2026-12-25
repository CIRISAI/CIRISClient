import java.util.*; import java.util.prefs.*; import java.security.*; import javax.crypto.*; import javax.crypto.spec.*; import java.nio.charset.StandardCharsets; import java.io.File;
/** What the app keeps for one SCRATCH home. `Kept <home>` lists the keys, each with a sign that changes with its value (never the value);
 *  `Kept <home> put <key> <value>` writes one, `Kept <home> drop <key>` takes one away; `Kept <home> spoil <key>` leaves something there that can't be read. */
public class Kept { public static void main(String[] a) throws Exception {
 String root = System.getenv("REALNODE_ROOT"), home = new File(a[0]).getCanonicalPath();
 if (root == null || !home.startsWith(new File(root).getCanonicalPath() + "/")) throw new RuntimeException("scratch homes only");
 byte[] d = MessageDigest.getInstance("SHA-256").digest(home.getBytes(StandardCharsets.UTF_8)); StringBuilder n = new StringBuilder("home-"); for (int i = 0; i < 8; i++) n.append(String.format("%02x", d[i]));
 Preferences r = Preferences.userRoot().node("/ai/ciris/mobile/shared/platform"); if (!r.nodeExists(n.toString())) { System.out.println("no settings"); return; }
 Preferences p = r.node(n.toString());
 if (a.length == 3 && a[1].equals("drop")) { p.remove(a[2]); p.flush(); }
 if (a.length == 4 && a[1].equals("put")) {                                                   // sealed as SecureStorage.desktop.kt seals it
  byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec((System.getProperty("user.name") + System.getProperty("os.name")).toCharArray(), "CIRISDesktopSalt".getBytes(), 65536, 256)).getEncoded();
  byte[] iv = new byte[16]; new SecureRandom().nextBytes(iv); Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding"); c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
  byte[] e = c.doFinal(a[3].getBytes(StandardCharsets.UTF_8)), z = Arrays.copyOf(iv, 16 + e.length); System.arraycopy(e, 0, z, 16, e.length); p.put(a[2], Base64.getEncoder().encodeToString(z)); p.flush(); }
 if (a.length == 3 && a[1].equals("spoil")) { p.put(a[2], "bm90IGEgc2VhbGVkIHZhbHVlIGF0IGFsbCwganVzdCB3b3Jkcw=="); p.flush(); }
 for (String k : new TreeSet<>(Arrays.asList(p.keys()))) { byte[] h = MessageDigest.getInstance("SHA-256").digest(p.get(k, "").getBytes(StandardCharsets.UTF_8)); System.out.println(k + " " + String.format("%02x%02x%02x", h[0], h[1], h[2])); } } }
