package com.starkcore.error;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.util.ArrayList;
import java.util.List;

public class InputErrors extends StarkError {

	public List<ErrorElement> errors;

    public InputErrors(String content) {
        this(content, parseObject(content));
    }

    private InputErrors(String content, JsonObject errorsJson) {
        super(messageOf(content, errorsJson));
        this.errors = new ArrayList<>();

        if (errorsJson != null && errorsJson.has("errors") && errorsJson.get("errors").isJsonArray()) {
            for (JsonElement error : errorsJson.get("errors").getAsJsonArray()) {
                JsonObject errorJson = error.getAsJsonObject();
                errors.add(
                        new ErrorElement(
                                errorJson.get("code").getAsString(),
                                errorJson.get("message").getAsString()
                        )
                );
            }
        }
    }

    // A 400 from a proxy or WAF may carry HTML, text or a comment, which gson's lenient reader turns into null: it
    // keeps no errors and its body must not become the exception message. Only a blank body keeps its old message.
    private static JsonObject parseObject(String content) {
        try {
            return new Gson().fromJson(content, JsonObject.class);
        } catch (JsonParseException e) {
            return null;
        }
    }

    private static String messageOf(String content, JsonObject errorsJson) {
        if (errorsJson != null || content == null || content.matches("[ \\t\\r\\n]*")) {
            return content;
        }
        return "The API answered with a 400 whose body is not a JSON object";
    }
}
