package com.starkcore.utils;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.starkbank.ellipticcurve.Ecdsa;
import com.starkbank.ellipticcurve.PublicKey;
import com.starkbank.ellipticcurve.Signature;
import com.starkbank.ellipticcurve.utils.ByteString;
import com.starkcore.error.InvalidSignatureError;
import com.starkcore.user.User;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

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
        Signature signatureObject;
        try {
            signatureObject = Signature.fromBase64(new ByteString(signature.getBytes()));
        } catch (Error | RuntimeException e) {
            throw new InvalidSignatureError("The provided signature is not valid");
        }

        if (isAnySignatureValid(content, signatureObject, getPublicKeys(sdkVersion, apiVersion, host, user, language, timeout, false))) {
            return content;
        }

        if (isAnySignatureValid(content, signatureObject, getPublicKeys(sdkVersion, apiVersion, host, user, language, timeout, true))) {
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
        List<PublicKey> publicKeys = getPublicKeys(sdkVersion, apiVersion, host, user, language, timeout, refresh);
        if (publicKeys.isEmpty()) {
            return null;
        }
        return publicKeys.get(0);
    }

    public static List<PublicKey> getPublicKeys(String sdkVersion, String apiVersion, String host, User user, String language, int timeout, Boolean refresh) throws Exception {
        List<PublicKey> publicKeys = Cache.starkPublicKeys;
        if (publicKeys != null && !refresh) {
            return publicKeys;
        }
        // A key set in Cache.starkPublicKey by a caller (pre-warmed or pinned) is still honored.
        if (Cache.starkPublicKey != null && !refresh) {
            return new ArrayList<>(Arrays.asList(Cache.starkPublicKey));
        }
        HashMap<String, Object> query = new HashMap<>();
        query.put("limit", "10");
        String content = fetcher.fetch(sdkVersion, apiVersion, host, user, language, timeout, query);
        JsonObject contentJson = new Gson().fromJson(content, JsonObject.class);
        publicKeys = new ArrayList<>();
        for (JsonElement publicKey : contentJson.get("publicKeys").getAsJsonArray()) {
            publicKeys.add(PublicKey.fromPem(publicKey.getAsJsonObject().get("content").getAsString()));
        }
        Cache.starkPublicKeys = publicKeys;
        Cache.starkPublicKey = publicKeys.isEmpty() ? null : publicKeys.get(0);
        return publicKeys;
    }

    private static boolean isAnySignatureValid(String content, Signature signature, List<PublicKey> publicKeys) throws Exception {
        for (PublicKey publicKey : publicKeys) {
            if (isSignatureValid(content, signature, publicKey)) {
                return true;
            }
        }
        return false;
    }

    // Seam for tests: the default calls the API.
    public interface Fetcher {
        String fetch(String sdkVersion, String apiVersion, String host, User user, String language, int timeout, HashMap<String, Object> query) throws Exception;
    }

    public static Fetcher fetcher = (sdkVersion, apiVersion, host, user, language, timeout, query) -> Rest.getRaw(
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
