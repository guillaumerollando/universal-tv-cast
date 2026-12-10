// Fausse appli de télé pour prouver que le « Relier une télé » de l'iPhone parle exactement comme Android.
// Wire = copie de core/.../link/Wire.kt (mêmes appels javax.crypto ; seul android.util.Base64 NO_WRAP devient
// java.util.Base64, identique) ; serve = TvLink.handle / pair / message ; MediaJson.read pour relire la vidéo.
// Pas dans la cible SwiftPM. Lancement (org.json du cache Gradle) :
//   J=$(find ~/.gradle -name 'json-2024*.jar' | head -1)
//   java -cp $J FakeTv.java vector          → vecteur de test (repris dans LinkTests.swift)
//   java -cp $J FakeTv.java serve 47123 4821 → télé sur le port 47123, code 4821 ; puis
//   TVCAST_LINK_TV=127.0.0.1:47123 swift test --filter LinkTests   (essai de bout en bout)
import org.json.JSONArray;
import org.json.JSONObject;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;

public class FakeTv {
    // ---------------------------------------------------------------- Wire.kt
    static final SecureRandom rnd = new SecureRandom();
    static void write(DataOutputStream out, JSONObject o) throws IOException {
        byte[] b = o.toString().getBytes("UTF-8"); out.writeInt(b.length); out.write(b); out.flush();
    }
    static JSONObject read(DataInputStream inp) throws IOException {
        int n = inp.readInt();
        if (n < 1 || n > 8 * 1024 * 1024) throw new IOException("trame trop longue");
        byte[] b = new byte[n]; inp.readFully(b);
        return new JSONObject(new String(b, "UTF-8"));
    }
    static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }
    static byte[] unb64(String s) { return Base64.getDecoder().decode(s); }
    static KeyPair keyPair() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC"); g.initialize(new ECGenParameterSpec("secp256r1")); return g.generateKeyPair();
    }
    static byte[] shared(PrivateKey mine, byte[] theirs) throws Exception {
        PublicKey pub = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(theirs));
        KeyAgreement ka = KeyAgreement.getInstance("ECDH"); ka.init(mine); ka.doPhase(pub, true);
        return hkdf(ka.generateSecret(), "tvcast-link-v1".getBytes());
    }
    static byte[] hmac(byte[] key, byte[] data) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(key, "HmacSHA256")); return m.doFinal(data);
    }
    static byte[] hkdf(byte[] ikm, byte[] info) throws Exception {
        byte[] prk = hmac(new byte[32], ikm);
        byte[] i = Arrays.copyOf(info, info.length + 1); i[info.length] = 1;
        return hmac(prk, i);
    }
    static String proof(byte[] key, String code) throws Exception { return b64(hmac(key, ("pair:" + code).getBytes())); }
    static JSONObject seal(byte[] key, JSONObject o) throws Exception {
        byte[] iv = new byte[12]; rnd.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        return new JSONObject().put("iv", b64(iv)).put("ct", b64(c.doFinal(o.toString().getBytes("UTF-8"))));
    }
    static JSONObject open(byte[] key, JSONObject o) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, unb64(o.getString("iv"))));
        return new JSONObject(new String(c.doFinal(unb64(o.getString("ct"))), "UTF-8"));
    }

    // ---------------------------------------------------------------- vecteur
    static void vector() throws Exception {
        KeyPair phone = keyPair(), tv = keyPair();
        byte[] key = shared(phone.getPrivate(), tv.getPublic().getEncoded());
        byte[] key2 = shared(tv.getPrivate(), phone.getPublic().getEncoded());
        if (!Arrays.equals(key, key2)) throw new IllegalStateException("clés différentes");
        JSONObject plain = new JSONObject().put("ok", true).put("name", "Salon Télé");
        System.out.println("phonePriv = " + b64(phone.getPrivate().getEncoded()));
        System.out.println("phonePub  = " + b64(phone.getPublic().getEncoded()));
        System.out.println("tvPub     = " + b64(tv.getPublic().getEncoded()));
        System.out.println("key       = " + b64(key));
        System.out.println("proof4821 = " + proof(key, "4821"));
        System.out.println("sealed    = " + seal(key, plain));
    }

    // ---------------------------------------------------------------- TvLink.kt
    static String code; static int tries = 0;
    static final Map<String, byte[]> peers = new HashMap<>();
    static boolean playing = false, active = false; static double pos = 0;

    static void serve(int port, String c) throws Exception {
        code = c;
        try (ServerSocket ss = new ServerSocket(port)) {
            System.out.println("télé prête sur " + port + ", code " + code); System.out.flush();
            while (true) {
                try (Socket s = ss.accept()) {
                    s.setSoTimeout(15000);
                    DataInputStream inp = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                    DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                    JSONObject first = read(inp);
                    String t = first.optString("t");
                    if (t.equals("hello")) pair(first, inp, out); else if (t.equals("msg")) message(first, out);
                } catch (Exception e) { System.out.println("échange interrompu : " + e); }
                System.out.flush();
            }
        }
    }

    static void pair(JSONObject hello, DataInputStream inp, DataOutputStream out) throws Exception {
        KeyPair mine = keyPair();
        write(out, new JSONObject().put("pub", b64(mine.getPublic().getEncoded())).put("id", "tv-essai").put("name", "Télé d'essai"));
        byte[] key = shared(mine.getPrivate(), unb64(hello.getString("pub")));
        String p = read(inp).optString("proof");
        boolean ok = code != null && tries < 5 && MessageDigest.isEqual(p.getBytes(), proof(key, code).getBytes());
        if (!ok) {
            tries++;
            if (tries >= 5) code = null;
            write(out, seal(key, new JSONObject().put("ok", false).put("why", code == null ? "closed" : "code")));
            System.out.println("mauvais code");
            return;
        }
        peers.put(hello.getString("id"), key);
        code = null;
        write(out, seal(key, new JSONObject().put("ok", true).put("name", "Télé d'essai")));
        System.out.println("reliée : " + hello.optString("name", "?"));
    }

    static void message(JSONObject first, DataOutputStream out) throws Exception {
        byte[] key = peers.get(first.optString("id"));
        if (key == null) { write(out, new JSONObject().put("ok", false).put("why", "unknown")); System.out.println("inconnu"); return; }
        JSONObject m = open(key, first);
        String t = m.optString("t");
        if (t.equals("play")) {
            JSONObject md = m.getJSONObject("media");
            // MediaJson.read, champ par champ, pour échouer comme la télé si un type ne va pas.
            JSONObject h = md.optJSONObject("headers"); JSONArray subs = md.optJSONArray("subs");
            String line = "play url=" + md.getString("url") + " title=" + md.optString("title") + " mime=" + (md.has("mime") ? md.getString("mime") : null)
                + " headers=" + (h == null ? 0 : h.length()) + " subs=" + (subs == null ? 0 : subs.length())
                + " defaultSub=" + md.optInt("defaultSub", -1) + " startSec=" + md.optDouble("startSec", 0.0)
                + " season=" + (md.has("season") ? md.getInt("season") : null) + " posterUrl=" + (md.has("posterUrl") ? md.getString("posterUrl") : null);
            if (subs != null) for (int i = 0; i < subs.length(); i++) line += " sub:" + subs.getJSONObject(i).getString("uri") + "|" + subs.getJSONObject(i).getString("name");
            if (h != null) for (String k : h.keySet()) line += " h:" + k + "=" + h.getString(k);
            System.out.println(line);
            active = true; playing = true; pos = md.optDouble("startSec", 0.0);
        } else if (t.equals("ctl")) {
            String a = m.optString("a");
            System.out.println("ctl " + a + " " + m.optDouble("v", 0.0));
            if (a.equals("toggle")) playing = !playing;
            if (a.equals("seek")) pos = m.optDouble("v", 0.0);
            if (a.equals("stop")) { active = false; playing = false; }
        } else System.out.println("message " + t);
        JSONObject reply = new JSONObject().put("ok", true).put("name", "Télé d'essai");
        if (t.equals("status")) reply.put("active", active).put("playing", playing).put("pos", pos).put("dur", 5400.0).put("live", false);
        write(out, seal(key, reply));
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 0 && a[0].equals("serve")) serve(Integer.parseInt(a[1]), a[2]); else vector();
    }
}
