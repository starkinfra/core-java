package com.starkcore.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.starkbank.ellipticcurve.Ecdsa;
import com.starkbank.ellipticcurve.PrivateKey;
import com.starkbank.ellipticcurve.PublicKey;
import com.starkcore.error.InputErrors;
import com.starkcore.error.InternalServerError;
import com.starkcore.error.InvalidSignatureError;
import com.starkcore.error.UnknownError;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;


public class TestParse {

    private static final String content = "{\"event\": {}}";
    private static final String rsaPem =
        "-----BEGIN PUBLIC KEY-----\n" +
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAqDTx4h/lyuEb6KjMSAUs\n" +
        "VvRHL9g+imOmtkeX5OdfzTnQTXVwR6vx+WCyOdD3NfVveE+Zu3DEzZ+MZp9IQFHu\n" +
        "bN7dZmswDemHRah2i4/9UKk+sTajlfb7n+Z9jdv5Cr1dZpefqPzrGSK2UOwSOyMW\n" +
        "dCRYCVPc6L20kt7ERU861HHwMuIjHyK83mXs32bbu23xNgcVxPQUzTnQR7ewCuBe\n" +
        "AGPowrwD+iEuqJNvNPD/eQ7tKjDBkYlzkIpugvOzy3DwQIs/TbWBZhTaImyHp4ge\n" +
        "/0ietyvodJEP0QfNPjGkxMxjtduWtMFvAkgF6p+F1CeS/SSxb36EzNjJOjFKK7KX\n" +
        "8wIDAQAB\n" +
        "-----END PUBLIC KEY-----\n";

    private static final String p256Pem =
        "-----BEGIN PUBLIC KEY-----\n" +
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEKjavTzHDqocFh2niRqG+DVszmDI2\n" +
        "eyoylC8JtPp6spg8V2cKObYhgWdMQLHbP0dmXtiW0koHXUt79LkAbhAFIA==\n" +
        "-----END PUBLIC KEY-----\n";

    private static final String ed25519Pem =
        "-----BEGIN PUBLIC KEY-----\n" +
        "MCowBQYDK2VwAyEAA92/ET1w8SECNSBtY1kim7IpzcBzCYwlzCSLyL+xEDc=\n" +
        "-----END PUBLIC KEY-----\n";

    private static final String badPem = "-----BEGIN PUBLIC KEY-----\nAAAA\n-----END PUBLIC KEY-----\n";
    private static final String wrongStructurePem = "-----BEGIN PUBLIC KEY-----\nAgEB\n-----END PUBLIC KEY-----\n";

    private Parse.Fetcher originalFetcher;
    private List<HashMap<String, Object>> queries;
    private String body;
    private Exception failure;

    @Before
    public void setUp() {
        originalFetcher = Parse.fetcher;
        queries = Collections.synchronizedList(new ArrayList<>());
        Cache.starkPublicKey = null;
        Parse.fetcher = (sdkVersion, apiVersion, host, user, language, timeout, query) -> {
            queries.add(query);
            if (failure != null) {
                throw failure;
            }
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

    private static String bodyOfPems(String... pems) {
        JsonArray publicKeys = new JsonArray();
        for (String pem : pems) {
            JsonObject item = new JsonObject();
            item.addProperty("content", pem);
            publicKeys.add(item);
        }
        JsonObject body = new JsonObject();
        body.add("publicKeys", publicKeys);
        return body.toString();
    }

    private static String pemOf(PrivateKey privateKey) {
        return privateKey.publicKey().toPem();
    }

    private void assertInvalidSignature(String signature) throws Exception {
        try {
            verify(signature);
            Assert.fail("the signature should be rejected");
        } catch (InvalidSignatureError error) {
            return;
        }
    }

    private static String verify(String signature) throws Exception {
        return Parse.verify(content, signature, "0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15);
    }

    @Test
    public void testSignatureFromSecondKeyIsAccepted() throws Exception {
        PrivateKey first = new PrivateKey();
        PrivateKey second = new PrivateKey();
        body = bodyOf(first, second);

        Assert.assertEquals(content, verify(Ecdsa.sign(content, second).toBase64()));

        Assert.assertEquals(1, queries.size());
        Assert.assertEquals("10", queries.get(0).get("limit"));
    }

    @Test
    public void testCachedKeyIsUsedWithoutRequest() throws Exception {
        PrivateKey signer = new PrivateKey();
        Cache.starkPublicKey = signer.publicKey();

        Assert.assertEquals(content, verify(Ecdsa.sign(content, signer).toBase64()));

        Assert.assertEquals(0, queries.size());
    }

    @Test
    public void testStaleCacheIsRefetchedAndReplaced() throws Exception {
        PrivateKey newest = new PrivateKey();
        PrivateKey signer = new PrivateKey();
        Cache.starkPublicKey = new PrivateKey().publicKey();
        body = bodyOf(newest, signer);

        Assert.assertEquals(content, verify(Ecdsa.sign(content, signer).toBase64()));

        Assert.assertEquals(1, queries.size());
        Assert.assertEquals(pemOf(newest), Cache.starkPublicKey.toPem());
    }

    @Test
    public void testNoMatchRefetchesExactlyOnceAndFails() throws Exception {
        Cache.starkPublicKey = new PrivateKey().publicKey();
        body = bodyOf(new PrivateKey(), new PrivateKey());

        assertInvalidSignature(Ecdsa.sign(content, new PrivateKey()).toBase64());

        Assert.assertEquals(1, queries.size());
    }

    @Test
    public void testKeyNoLongerListedIsRejected() throws Exception {
        PrivateKey newest = new PrivateKey();
        PrivateKey older = new PrivateKey();
        String signature = Ecdsa.sign(content, older).toBase64();
        body = bodyOf(newest, older);
        verify(signature);
        body = bodyOf(newest);

        assertInvalidSignature(signature);
    }

    @Test
    public void testTamperedContentIsRejected() throws Exception {
        PrivateKey signer = new PrivateKey();
        body = bodyOf(signer);
        String signature = Ecdsa.sign(content, signer).toBase64();

        try {
            Parse.verify("{\"event\": {\"tampered\": true}}", signature, "0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15);
            Assert.fail("tampered content should be rejected");
        } catch (InvalidSignatureError error) {
            return;
        }
    }

    @Test
    public void testEmptyListIsInvalidAndClearsTheCache() throws Exception {
        Cache.starkPublicKey = new PrivateKey().publicKey();
        body = "{\"publicKeys\": []}";

        assertInvalidSignature(Ecdsa.sign(content, new PrivateKey()).toBase64());

        Assert.assertEquals(1, queries.size());
        Assert.assertNull(Cache.starkPublicKey);
    }

    @Test
    public void testListWithoutUsableKeyClearsTheCache() throws Exception {
        Cache.starkPublicKey = new PrivateKey().publicKey();
        body = bodyOfPems(rsaPem, badPem, p256Pem);

        assertInvalidSignature(Ecdsa.sign(content, new PrivateKey()).toBase64());

        Assert.assertNull(Cache.starkPublicKey);
    }

    @Test
    public void testUnusableKeysAreSkipped() throws Exception {
        PrivateKey signer = new PrivateKey();
        body = bodyOfPems(badPem, rsaPem, pemOf(new PrivateKey()), wrongStructurePem, p256Pem, ed25519Pem, "", pemOf(signer));

        Assert.assertEquals(content, verify(Ecdsa.sign(content, signer).toBase64()));
    }

    @Test
    public void testItemsThatAreNotUsableObjectsAreSkipped() throws Exception {
        PrivateKey signer = new PrivateKey();
        body = "{\"publicKeys\": [5, null, [], {}, {\"content\": 5}, {\"content\": \"" + pemOf(signer).replace("\n", "\\n") + "\"}]}";

        Assert.assertEquals(content, verify(Ecdsa.sign(content, signer).toBase64()));
    }

    @Test
    public void testOnlyTheFirstUsableKeyIsCached() throws Exception {
        PrivateKey second = new PrivateKey();
        PrivateKey third = new PrivateKey();
        body = bodyOfPems(p256Pem, badPem, pemOf(second), pemOf(third));

        verify(Ecdsa.sign(content, third).toBase64());
        verify(Ecdsa.sign(content, second).toBase64());

        Assert.assertEquals(pemOf(second), Cache.starkPublicKey.toPem());
        Assert.assertEquals(1, queries.size());
    }

    @Test
    public void testMalformedSignaturesAreInvalidAndMakeNoRequest() throws Exception {
        body = bodyOf(new PrivateKey());

        // Garbage, truncated DER, and well-formed DER with the wrong structure.
        for (String signature : new String[] {"", "AAAA", "MEUCIQ==", "AgEB", "MAQwADAA", null}) {
            assertInvalidSignature(signature);
        }

        Assert.assertEquals(0, queries.size());
    }

    @Test
    public void testOutOfRangeSignaturesAreInvalidAndMakeNoRequest() throws Exception {
        body = bodyOf(new PrivateKey());

        // r = 0, s = 0, r = N and s = N (N is the secp256k1 order). Must not depend on -ea.
        for (String signature : new String[] {
            "MAYCAQACAQE=",
            "MAYCAQECAQA=",
            "MCYCIQD////////////////////+uq7c5q9IoDu/0l6M0DZBQQIBAQ==",
            "MCYCAQECIQD////////////////////+uq7c5q9IoDu/0l6M0DZBQQ=="
        }) {
            assertInvalidSignature(signature);
        }

        Assert.assertEquals(0, queries.size());
    }

    // A negative INTEGER: ecdsa raises an AssertionError with -ea, but without it reads 0x80 as r = 128, a forged
    // signature in range that costs the one public key request (the same class as any well-formed forgery).
    @Test
    public void testNegativeIntegerSignatureIsInvalidAndCostsAtMostOneRequestWithoutAssertions() throws Exception {
        body = bodyOf(new PrivateKey());
        boolean areAssertionsEnabled = com.starkbank.ellipticcurve.utils.Der.class.desiredAssertionStatus();

        assertInvalidSignature("MAYCAYACAQE=");

        Assert.assertEquals(areAssertionsEnabled ? 0 : 1, queries.size());
    }

    @Test
    public void testFiftyConcurrentVerificationsByAnOlderKeyAllPass() throws Exception {
        int count = 50;
        PrivateKey[] privateKeys = {new PrivateKey(), new PrivateKey(), new PrivateKey()};
        body = bodyOf(privateKeys);
        String signature = Ecdsa.sign(content, privateKeys[2]).toBase64();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(count);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                Callable<String> task = () -> {
                    start.await();
                    return verify(signature);
                };
                results.add(executor.submit(task));
            }
            start.countDown();
            for (Future<String> result : results) {
                Assert.assertEquals(content, result.get());
            }
        } finally {
            executor.shutdownNow();
        }
        Assert.assertNotNull(Cache.starkPublicKey);
    }

    @Test
    public void testResponsesThatBreakTheContractAreUnknownErrorsAndKeepTheCache() throws Exception {
        PublicKey cached = new PrivateKey().publicKey();
        String[] bodies = {"{}", "{\"publicKeys\": \"text\"}", "<html>Bad Gateway</html>", "[]", "", null};

        for (String responseBody : bodies) {
            Cache.starkPublicKey = cached;
            queries.clear();
            body = responseBody;
            try {
                verify(Ecdsa.sign(content, new PrivateKey()).toBase64());
                Assert.fail("a response that breaks the contract should be an error");
            } catch (UnknownError error) {
                Assert.assertSame(cached, Cache.starkPublicKey);
                Assert.assertEquals(1, queries.size());
            }
        }
    }

    @Test
    public void testFetcherErrorsReachTheCallerUnchangedAndKeepTheCache() throws Exception {
        PublicKey cached = new PrivateKey().publicKey();
        Exception[] failures = {
            new InternalServerError("{}"),
            new InputErrors("{\"errors\": [{\"code\": \"invalidCredentials\", \"message\": \"nope\"}]}"),
            new java.net.SocketTimeoutException()
        };

        for (Exception expected : failures) {
            Cache.starkPublicKey = cached;
            failure = expected;
            try {
                verify(Ecdsa.sign(content, new PrivateKey()).toBase64());
                Assert.fail("a transport error should reach the caller");
            } catch (Exception error) {
                Assert.assertSame(expected, error);
                Assert.assertSame(cached, Cache.starkPublicKey);
            }
        }
    }

    @Test
    public void testGetPublicKeyReturnsTheFirstUsableKeyAndCachesIt() throws Exception {
        PrivateKey first = new PrivateKey();
        body = bodyOfPems(rsaPem, pemOf(first), pemOf(new PrivateKey()));

        PublicKey publicKey = Parse.getPublicKey("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15);

        Assert.assertEquals(pemOf(first), publicKey.toPem());
        Assert.assertEquals(pemOf(first), Cache.starkPublicKey.toPem());
    }

    @Test
    public void testGetPublicKeyWithWarmCacheAndNoRefreshMakesNoRequest() throws Exception {
        PublicKey cached = new PrivateKey().publicKey();
        Cache.starkPublicKey = cached;

        Assert.assertSame(cached, Parse.getPublicKey("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15));
        Assert.assertSame(cached, Parse.getPublicKey("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15, false));

        Assert.assertEquals(0, queries.size());
    }

    @Test
    public void testGetPublicKeyRefreshFetchesAndReplacesTheCache() throws Exception {
        PrivateKey newest = new PrivateKey();
        Cache.starkPublicKey = new PrivateKey().publicKey();
        body = bodyOf(newest);

        PublicKey publicKey = Parse.getPublicKey("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15, true);

        Assert.assertEquals(pemOf(newest), publicKey.toPem());
        Assert.assertEquals(pemOf(newest), Cache.starkPublicKey.toPem());
        Assert.assertEquals(1, queries.size());
    }

    @Test
    public void testGetPublicKeyRefreshWithoutUsableKeyRaisesAndClearsTheCache() throws Exception {
        Cache.starkPublicKey = new PrivateKey().publicKey();
        body = bodyOfPems(rsaPem, badPem, p256Pem, ed25519Pem);

        try {
            Parse.getPublicKey("0.0.0", "v2", StarkHost.bank.toString(), null, "en-US", 15, true);
            Assert.fail("a list without a usable key should raise");
        } catch (IndexOutOfBoundsException error) {
            Assert.assertNull(Cache.starkPublicKey);
        }
    }
}
