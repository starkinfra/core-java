package com.starkcore.error;

import org.junit.Assert;
import org.junit.Test;


public class TestInputErrors {

    @Test
    public void testErrorsAreParsed() {
        InputErrors inputErrors = new InputErrors("{\"errors\": [{\"code\": \"invalidCredentials\", \"message\": \"nope\"}]}");

        Assert.assertEquals(1, inputErrors.errors.size());
        Assert.assertEquals("invalidCredentials", inputErrors.errors.get(0).code);
    }

    @Test
    public void testBodyWithoutErrorsFieldHasNoErrors() {
        Assert.assertTrue(new InputErrors("{}").errors.isEmpty());
    }

    @Test
    public void testNullErrorsFieldHasNoErrors() {
        Assert.assertTrue(new InputErrors("{\"errors\": null}").errors.isEmpty());
    }

    @Test
    public void testErrorsFieldThatIsNotAListHasNoErrors() {
        Assert.assertTrue(new InputErrors("{\"errors\": \"text\"}").errors.isEmpty());
    }

    @Test
    public void testEmptyBodyHasNoErrors() {
        Assert.assertTrue(new InputErrors("").errors.isEmpty());
    }

    @Test
    public void testBodyThatIsNotAJsonObjectHasNoErrorsAndIsNotEchoedInTheMessage() {
        String[] contents = {
            "<html>oops</html>", "not json", "# blocked by policy 123", "// x", "/* x */",
            "[]", "[1,2]", "42", "\"x\"", "true", "null", "{\"errors\": [",
            "\0", "\u0001\u0007"
        };

        for (String content : contents) {
            InputErrors inputErrors = new InputErrors(content);

            Assert.assertTrue(content, inputErrors.errors.isEmpty());
            Assert.assertEquals(content, "The API answered with a 400 whose body is not a JSON object", inputErrors.getMessage());
        }
    }

    @Test
    public void testMessageOfAJsonBodyIsTheBody() {
        String content = "{\"errors\": [{\"code\": \"invalidCredentials\", \"message\": \"nope\"}]}";

        Assert.assertEquals(content, new InputErrors(content).getMessage());
        Assert.assertEquals("", new InputErrors("").getMessage());
        Assert.assertEquals("  ", new InputErrors("  ").getMessage());
        Assert.assertEquals("\n", new InputErrors("\n").getMessage());
    }
}
