import com.starkbank.ellipticcurve.Ecdsa;
import com.starkbank.ellipticcurve.PrivateKey;
import com.starkbank.ellipticcurve.PublicKey;
import com.starkcore.error.InvalidSignatureError;
import com.starkcore.utils.Cache;
import com.starkcore.utils.Parse;
import com.starkcore.utils.StarkHost;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;


// The refresh case talks to the sandbox (there is no seam to replace the HTTP call): it plants a key the API never
// served, as after a key rotation, and checks that a failed verification replaces it with the one the API serves.
public class TestParse {

    @After
    public void tearDown() {
        Cache.starkPublicKey = null;
    }

    @Test
    public void testCachedKeyIsReusedWithoutRefresh() throws Exception {
        PublicKey cached = new PrivateKey().publicKey();
        Cache.starkPublicKey = cached;

        PublicKey publicKey = Parse.getPublicKey("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15);

        Assert.assertSame(cached, publicKey);
    }

    @Test
    public void testFailedVerificationFetchesThePublicKeyAgain() throws Exception {
        PublicKey stale = new PrivateKey().publicKey();
        Cache.starkPublicKey = stale;
        String content = "{\"event\": {}}";
        String signature = Ecdsa.sign(content, new PrivateKey()).toBase64();

        try {
            Parse.verify(content, signature, "0.0.0", "v2", StarkHost.bank.toString(), utils.User.defaultProject(), "en-US", 15);
            Assert.fail("a signature from an unknown key should be rejected");
        } catch (InvalidSignatureError error) {
            Assert.assertNotNull(Cache.starkPublicKey);
            Assert.assertNotEquals(stale.toPem(), Cache.starkPublicKey.toPem());
        }
    }
}
