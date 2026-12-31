package dev.elysium.update;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.SignatureException;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Every file of one version of the pack, as experiments/playable/friend_pack.py wrote it. */
record PackList(int format, long serial, String version, String notes, String minecraft, String loader, List<Entry> files) {
    static final String LIST = "config/elysium-update/list.json";
    static final String MODRINTH = "https://cdn.modrinth.com/data/";
    private static final long MOST = 1L << 30;

    /** url: Modrinth's copy. inline: a small file itself, in Base64. Neither: our page has it. pieces: parts of a jar, in order. */
    record Entry(String path, String sha256, long size, String url, String inline, List<Piece> pieces) {}
    record Piece(long size, String sha256) {}

    private static final byte[] X509 = HexFormat.of().parseHex("302a300506032b6570032100");

    /**
     * Nothing in a list counts before its signature does: the page only passes it on and can't make one. Either of the keys in
     * elysium_update.pub will do: the one each release is signed with, or its backup. Both were made by sign.py.
     */
    static PackList read(byte[] list, byte[] signature) throws IOException {
        if (!signed(list, signature)) throw new IOException("the pack's list isn't signed by Elysium");
        return read(list);
    }

    private static boolean signed(byte[] list, byte[] signature) throws IOException {
        try (InputStream in = PackList.class.getResourceAsStream("/elysium_update.pub")) {
            // What ssh-keygen -Y sign -n elysium-update puts its signature on.
            var message = new ByteArrayOutputStream();
            message.writeBytes("SSHSIG".getBytes(StandardCharsets.US_ASCII));
            for (byte[] part : new byte[][]{"elysium-update".getBytes(StandardCharsets.US_ASCII), {}, "sha512".getBytes(StandardCharsets.US_ASCII), MessageDigest.getInstance("SHA-512").digest(list)}) {
                message.writeBytes(ByteBuffer.allocate(4).putInt(part.length).array());
                message.writeBytes(part);
            }
            for (String line : new String(in.readAllBytes(), StandardCharsets.US_ASCII).lines().filter(l -> !l.isBlank()).toList()) {
                byte[] blob = Base64.getDecoder().decode(line.split(" ")[1]), key = Arrays.copyOf(X509, X509.length + 32);
                System.arraycopy(blob, blob.length - 32, key, X509.length, 32);
                var check = Signature.getInstance("Ed25519");
                check.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(key)));
                check.update(message.toByteArray());
                try { if (check.verify(signature)) return true; } catch (SignatureException notThisOne) { /* a signature of the wrong length */ }
            }
            return false;
        } catch (GeneralSecurityException wrong) { throw new IOException("the pack's list can't be checked", wrong); }
    }

    private static PackList read(byte[] list) throws IOException {
        try {
            PackList made = new Gson().fromJson(new String(list, StandardCharsets.UTF_8), PackList.class);
            if (made == null || made.format != 1 || made.files == null || made.version == null) throw new IOException("a list this version can't read");
            Set<String> seen = new HashSet<>();
            for (Entry e : made.files) {
                if (e.path == null || !Swap.inside(e.path) || !seen.add(e.path.toLowerCase(java.util.Locale.ROOT))) throw new IOException("bad path in the list: " + e.path);
                if (e.sha256 == null || !e.sha256.matches("[0-9a-f]{64}") || e.size < 0 || e.size > MOST) throw new IOException("bad entry in the list: " + e.path);
                if (e.url != null && !e.url.startsWith(MODRINTH)) throw new IOException("bad address in the list: " + e.url);
                if (e.pieces != null && e.pieces.stream().mapToLong(Piece::size).sum() != e.size) throw new IOException("bad pieces in the list: " + e.path);
            }
            return made;
        } catch (JsonParseException wrong) { throw new IOException("a list this version can't read", wrong); }
    }

    /** The version that is installed, or null in a copy of the pack without a list. */
    static PackList installed(Path game) {
        // Unsigned: it says what is here and brings nothing in. So an update can also bring a mod with other keys.
        try { return read(Files.readAllBytes(game.resolve(LIST))); }
        catch (IOException none) { return null; }
    }

    static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); } catch (GeneralSecurityException never) { throw new IllegalStateException(never); }
    }

    static String hash(byte[] data) { return HexFormat.of().formatHex(sha256().digest(data)); }

    static String hash(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) digest.update(buffer, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
