package com.starkcore.utils;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.starkbank.ellipticcurve.Curve;
import com.starkbank.ellipticcurve.Ecdsa;
import com.starkbank.ellipticcurve.PublicKey;
import com.starkbank.ellipticcurve.Signature;
import com.starkbank.ellipticcurve.utils.ByteString;
import com.starkcore.error.InvalidSignatureError;
import com.starkcore.error.UnknownError;
import com.starkcore.user.User;

import java.lang.reflect.Type;
import java.math.BigInteger;
import java.util.HashMap;

public final class Parse{
    
    public static <T extends SubResource> T parseAndVerify(String content, String signature, String sdkVersion, String apiVersion, String host, Resource.ClassData resource, User user, String language, int timeout) throws Exception {
        String verifiedContent = verify(content, signature, sdkVersion, apiVersion, host, user, language, timeout);

        Gson gson = GsonEvent.getInstance();
        JsonObject contentJson = gson.fromJson(verifiedContent, JsonObject.class);
        JsonObject jsonObject = contentJson.getAsJsonObject();

        if (Api.getLastName(resource).equals("event")){
            jsonObject = contentJson.get(Api.getLastName(resource)).getAsJsonObject();
        }

        return gson.fromJson(jsonObject, (Type) resource.cls);
    }

    public static <T extends Resource> String verify (String content, String signature, String sdkVersion, String apiVersion, String host, User user, String language, int timeout) throws Exception {
        Signature signatureObject = parseSignature(signature);

        // Only the first usable listed key is cached: other keys are trusted only while /public-key lists them.
        PublicKey cached = Cache.starkPublicKey;
        if (cached != null && isSignatureValid(content, signatureObject, cached)) {
            return content;
        }

        if (isAnyListedKeyValid(content, signatureObject, fetchPublicKeys(sdkVersion, apiVersion, host, user, language, timeout))) {
            return content;
        }

        throw new InvalidSignatureError("The provided signature and content do not match the Stark Infra public key");
    }

    public static boolean isSignatureValid(String content, Signature signature, PublicKey publicKey) throws Exception {
        if (Ecdsa.verify(content, signature, publicKey)) {
            return true;
        }
        return false;
    }

    public static PublicKey getPublicKey(String sdkVersion, String apiVersion, String host, User user, String language, int timeout) throws Exception {
        return getPublicKey(sdkVersion, apiVersion, host, user, language, timeout, false);
    }

    public static PublicKey getPublicKey(String sdkVersion, String apiVersion, String host, User user, String language, int timeout, Boolean refresh) throws Exception {
        PublicKey cached = Cache.starkPublicKey;
        if (cached != null && !refresh) {
            return cached;
        }
        for (JsonElement item : fetchPublicKeys(sdkVersion, apiVersion, host, user, language, timeout)) {
            PublicKey publicKey = parsePublicKeyOrNull(item);
            if (publicKey == null) {
                continue;
            }
            Cache.starkPublicKey = publicKey;
            return publicKey;
        }
        Cache.starkPublicKey = null;
        throw new IndexOutOfBoundsException("The /public-key response lists no public key this library can read");
    }

    private static Signature parseSignature(String signature) {
        Signature signatureObject;
        // ecdsa 2.0.0 reports a malformed signature with a RuntimeException, or an AssertionError (negative INTEGER, -ea).
        // Other Errors (out of memory) are deliberately not caught.
        try {
            signatureObject = Signature.fromBase64(new ByteString(signature.getBytes()));
        } catch (RuntimeException | AssertionError e) {
            throw new InvalidSignatureError("The provided signature is not valid");
        }
        // ecdsa parses a zero or oversized r and s (with or without -ea) and only Ecdsa.verify rejects them, after the request; reject them here.
        if (!isInScalarRange(signatureObject.r) || !isInScalarRange(signatureObject.s)) {
            throw new InvalidSignatureError("The provided signature is not valid");
        }
        return signatureObject;
    }

    private static boolean isInScalarRange(BigInteger value) {
        return value.signum() > 0 && value.compareTo(Curve.secp256k1.N) < 0;
    }

    private static JsonArray fetchPublicKeys(String sdkVersion, String apiVersion, String host, User user, String language, int timeout) throws Exception {
        HashMap<String, Object> query = new HashMap<>();
        query.put("limit", "10");
        String content = fetcher.fetch(sdkVersion, apiVersion, host, user, language, timeout, query);
        return publicKeysOf(content);
    }

    private static JsonArray publicKeysOf(String content) {
        if (content == null) {
            throw new UnknownError("The /public-key response is empty");
        }
        JsonElement body;
        // fromJson, not JsonParser.parseString: that does not exist before gson 2.8.6.
        try {
            body = new Gson().fromJson(content, JsonElement.class);
        } catch (JsonParseException e) {
            throw new UnknownError("The /public-key response is not valid JSON");
        }
        if (body == null) {
            throw new UnknownError("The /public-key response is empty");
        }
        JsonElement publicKeys = body.isJsonObject() ? body.getAsJsonObject().get("publicKeys") : null;
        if (publicKeys == null || !publicKeys.isJsonArray()) {
            throw new UnknownError("The /public-key response has no list of publicKeys");
        }
        return publicKeys.getAsJsonArray();
    }

    private static boolean isAnyListedKeyValid(String content, Signature signature, JsonArray items) throws Exception {
        boolean isFirstReadable = true;
        for (JsonElement item : items) {
            PublicKey publicKey = parsePublicKeyOrNull(item);
            if (publicKey == null) {
                continue;
            }
            if (isFirstReadable) {
                Cache.starkPublicKey = publicKey;
                isFirstReadable = false;
            }
            if (isSignatureValid(content, signature, publicKey)) {
                return true;
            }
        }
        if (isFirstReadable) {
            Cache.starkPublicKey = null;
        }
        return false;
    }

    private static PublicKey parsePublicKeyOrNull(JsonElement item) {
        // An unreadable item (other algorithm, bad PEM, not an object) surfaces as a RuntimeException from ecdsa or gson.
        // Skip it; Error is deliberately not caught.
        try {
            PublicKey publicKey = PublicKey.fromPem(item.getAsJsonObject().get("content").getAsString());
            return Curve.secp256k1.name.equals(publicKey.curve.name) ? publicKey : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // Seam for tests: the default calls the API.
    interface Fetcher {
        String fetch(String sdkVersion, String apiVersion, String host, User user, String language, int timeout, HashMap<String, Object> query) throws Exception;
    }

    static Fetcher fetcher = (sdkVersion, apiVersion, host, user, language, timeout, query) -> Rest.getRaw(
        sdkVersion,
        host,
        apiVersion,
        "/public-key",
        user,
        language,
        timeout,
        query,
        null,
        null,
        true
    ).content();
}
