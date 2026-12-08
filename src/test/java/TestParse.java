import com.starkbank.ellipticcurve.Ecdsa;
import com.starkbank.ellipticcurve.PrivateKey;
import com.starkbank.ellipticcurve.PublicKey;
import com.starkcore.error.InvalidSignatureError;
import com.starkcore.utils.Cache;
import com.starkcore.utils.Parse;
import com.starkcore.utils.StarkHost;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;


// The public key request is replaced by a stub (Parse.fetcher), so no case here touches the network.
public class TestParse {

    private static final String content = "{\"event\": {}}";
    private Parse.Fetcher originalFetcher;
    private List<HashMap<String, Object>> queries;
    private String body;

    @Before
    public void setUp() {
        originalFetcher = Parse.fetcher;
        queries = new ArrayList<>();
        Cache.starkPublicKey = null;
        Parse.fetcher = (sdkVersion, apiVersion, host, user, language, timeout, query) -> {
            queries.add(query);
            return body;
        };
    }

    @After
    public void tearDown() {
        Parse.fetcher = originalFetcher;
        Cache.starkPublicKey = null;
    }

    private static String bodyOf(PrivateKey... privateKeys) {
        StringBuilder publicKeys = new StringBuilder();
        for (PrivateKey privateKey : privateKeys) {
            if (publicKeys.length() > 0) {
                publicKeys.append(",");
            }
            publicKeys.append("{\"content\": \"").append(privateKey.publicKey().toPem().replace("\n", "\\n")).append("\"}");
        }
        return "{\"publicKeys\": [" + publicKeys + "]}";
    }

    private static String verify(String signature) throws Exception {
        return Parse.verify(content, signature, "0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15);
    }

    @Test
    public void testCachedKeyIsReusedWithoutRefresh() throws Exception {
        PublicKey cached = new PrivateKey().publicKey();
        Cache.starkPublicKey = cached;

        PublicKey publicKey = Parse.getPublicKey("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15);

        Assert.assertSame(cached, publicKey);
        Assert.assertEquals(0, queries.size());
    }

    @Test
    public void testFailedVerificationFetchesThePublicKeyAgain() throws Exception {
        PublicKey stale = new PrivateKey().publicKey();
        Cache.starkPublicKey = stale;
        body = bodyOf(new PrivateKey());
        String signature = Ecdsa.sign(content, new PrivateKey()).toBase64();

        try {
            verify(signature);
            Assert.fail("a signature from an unknown key should be rejected");
        } catch (InvalidSignatureError error) {
            Assert.assertNotNull(Cache.starkPublicKey);
            Assert.assertNotEquals(stale.toPem(), Cache.starkPublicKey.toPem());
        }
    }

    @Test
    public void testFetchAlsoFillsTheSingleKeyCache() throws Exception {
        PrivateKey first = new PrivateKey();
        body = bodyOf(first, new PrivateKey());

        Parse.getPublicKeys("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15, false);

        Assert.assertEquals(first.publicKey().toPem(), Cache.starkPublicKey.toPem());
    }

    @Test
    public void testSignatureFromSecondKeyIsAccepted() throws Exception {
        PrivateKey first = new PrivateKey();
        PrivateKey second = new PrivateKey();
        body = bodyOf(first, second);

        Assert.assertEquals(content, verify(Ecdsa.sign(content, second).toBase64()));

        Assert.assertEquals(1, queries.size());
        Assert.assertEquals(first.publicKey().toPem(), Cache.starkPublicKey.toPem());
    }

    @Test
    public void testStaleCacheIsRefetchedAndReplaced() throws Exception {
        PrivateKey newest = new PrivateKey();
        PrivateKey signer = new PrivateKey();
        Cache.starkPublicKey = new PrivateKey().publicKey();
        body = bodyOf(newest, signer);

        Assert.assertEquals(content, verify(Ecdsa.sign(content, signer).toBase64()));

        Assert.assertEquals(1, queries.size());
        Assert.assertEquals(newest.publicKey().toPem(), Cache.starkPublicKey.toPem());
    }

    @Test
    public void testOlderKeyRemovedFromTheApiIsRejected() throws Exception {
        PrivateKey newest = new PrivateKey();
        PrivateKey older = new PrivateKey();
        String signature = Ecdsa.sign(content, older).toBase64();
        body = bodyOf(newest, older);
        verify(signature);
        body = bodyOf(newest);

        try {
            verify(signature);
            Assert.fail("a key the API no longer lists should be rejected");
        } catch (InvalidSignatureError error) {
            Assert.assertEquals(2, queries.size());
        }
    }

    @Test
    public void testOlderKeyIsCheckedAgainstAFreshList() throws Exception {
        PrivateKey older = new PrivateKey();
        String signature = Ecdsa.sign(content, older).toBase64();
        body = bodyOf(new PrivateKey(), older);

        verify(signature);
        verify(signature);

        Assert.assertEquals(2, queries.size());
    }

    @Test
    public void testEmptyResponseKeepsTheCachedKey() throws Exception {
        PublicKey cached = new PrivateKey().publicKey();
        Cache.starkPublicKey = cached;
        body = "{\"publicKeys\": []}";

        try {
            verify(Ecdsa.sign(content, new PrivateKey()).toBase64());
            Assert.fail("an empty key list should reject the signature");
        } catch (InvalidSignatureError error) {
            Assert.assertSame(cached, Cache.starkPublicKey);
        }
    }

    @Test
    public void testKeyPinnedAfterAFetchIsUsed() throws Exception {
        PrivateKey newest = new PrivateKey();
        PrivateKey pinned = new PrivateKey();
        body = bodyOf(newest);
        verify(Ecdsa.sign(content, newest).toBase64());
        Cache.starkPublicKey = pinned.publicKey();

        Assert.assertEquals(content, verify(Ecdsa.sign(content, pinned).toBase64()));

        Assert.assertEquals(1, queries.size());
    }

    @Test
    public void testReturnedListIsNotTheCache() throws Exception {
        PrivateKey newest = new PrivateKey();
        body = bodyOf(newest, new PrivateKey());

        Parse.getPublicKeys("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15, false).clear();

        Assert.assertEquals(newest.publicKey().toPem(), Parse.getPublicKey("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15).toPem());
    }

    @Test
    public void testNoMatchRefetchesExactlyOnceAndFails() throws Exception {
        Cache.starkPublicKey = new PrivateKey().publicKey();
        body = bodyOf(new PrivateKey(), new PrivateKey());

        try {
            verify(Ecdsa.sign(content, new PrivateKey()).toBase64());
            Assert.fail("a signature from an unknown key should be rejected");
        } catch (InvalidSignatureError error) {
            Assert.assertEquals("The provided signature and content do not match the Stark Infra public key", error.getMessage());
        }

        Assert.assertEquals(1, queries.size());
    }

    @Test
    public void testRequestAsksForTenKeys() throws Exception {
        body = bodyOf(new PrivateKey());

        Parse.getPublicKey("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15);

        Assert.assertEquals("10", queries.get(0).get("limit"));
    }

    @Test
    public void testEmptyPublicKeysIsInvalidSignature() throws Exception {
        body = "{\"publicKeys\": []}";

        try {
            verify(Ecdsa.sign(content, new PrivateKey()).toBase64());
            Assert.fail("an empty key list should reject the signature");
        } catch (InvalidSignatureError error) {
            Assert.assertEquals(2, queries.size());
        }
    }
}
