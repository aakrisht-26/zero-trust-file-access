package tests;

import authserver.TokenUtil;
import authserver.UserStore;
import fileserver.FileServer;
import shared.CryptoUtils;
import shared.KeyManager;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Checks the security properties the README states, with no test framework: run it from the
 * repository root with `java tests.SecurityTest`. It exits non-zero if any check fails.
 */
public class SecurityTest {

    private static int failures = 0;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if (!ok) {
            failures++;
        }
    }

    /** A token signed with the real key, for the given expiry time. */
    private static String signedToken(String data) {
        String signature = CryptoUtils.signData(data, KeyManager.getPrivateKey());
        return Base64.getEncoder().encodeToString(data.getBytes(StandardCharsets.UTF_8)) + "." + signature;
    }

    public static void main(String[] args) {
        // Login
        check("correct password is accepted", UserStore.authenticate("alice", "alice123"));
        check("wrong password is refused", !UserStore.authenticate("alice", "wrong"));
        check("unknown user is refused", !UserStore.authenticate("mallory", "alice123"));

        // Tokens
        String token = TokenUtil.generateToken("alice", "USER");
        check("a fresh token verifies", TokenUtil.verifyToken(token));
        check("its username and role read back", "alice".equals(TokenUtil.getUsername(token))
                && "USER".equals(TokenUtil.getRole(token)));

        String[] parts = token.split("\\.");
        String data = new String(Base64.getDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        String forged = Base64.getEncoder().encodeToString(
                data.replace("|USER|", "|ADMIN|").getBytes(StandardCharsets.UTF_8)) + "." + parts[1];
        check("a token whose role was edited is refused", !TokenUtil.verifyToken(forged));

        long now = System.currentTimeMillis();
        String expired = signedToken("alice|USER|" + (now - 600_000) + "|" + (now - 1) + "|nonce");
        check("an expired token is refused", !TokenUtil.verifyToken(expired));
        check("a token without a signature is refused", !TokenUtil.verifyToken(parts[0]));
        check("garbage is refused", !TokenUtil.verifyToken("not-a-token"));

        // File paths
        check("a file inside files/ resolves", FileServer.resolveInside("secret.txt") != null);
        check("../ cannot reach the private key", FileServer.resolveInside("../keys/private.key") == null);
        check("a nested ../ cannot leave files/", FileServer.resolveInside("a/../../keys/public.key") == null);
        check("an absolute path is refused",
                FileServer.resolveInside(new java.io.File("keys/private.key").getAbsolutePath()) == null);
        check("an empty name is refused", FileServer.resolveInside("") == null);

        System.out.println(failures == 0 ? "All checks passed." : failures + " check(s) failed.");
        System.exit(failures == 0 ? 0 : 1);
    }
}
