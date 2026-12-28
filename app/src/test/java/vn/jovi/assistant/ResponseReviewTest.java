package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public class ResponseReviewTest {
    @Test public void unexpectedKeysAndInvalidJsonAreRejectedBeforeAndroidCanCoerceThem() {
        for (String body : new String[]{
                "{\"intent\":\"NONE\",\"intent\":\"TIME\"}",
                "{\"a\":1,\"\\u0061\":2}", "{\"data\":[{\"x\":1,\"x\":2}]}",
                "{\"answer\":\"yes\",}", "{unquoted:123}", "{\"a\":01}",
                "{\"a\":NaN}", "{\"a\":+2}", "{\"a\":\"\\q\"}", "{\"a\":\"\\uD800\"}",
                "{\"a\": [1,,2]}", "{\"a\":true} {}", "{\"a\": [1,2}", "{\"a\": 1e}"}) {
            assertThrows(body, WebRequest.HttpError.class, () -> WebRequest.validateEnvelope(body));
        }
    }

    @Test public void validNestedDataCanReuseKeysAcrossObjects() throws Exception {
        for (String body : new String[]{"{}", "  {\"data\":[{\"x\":-12.4e+2},{\"x\":null}],\"a\":true,\"b\":false}\r\n",
                "{\"\\u0061\":[0,[],{},\"a,b\\\\\\\"{🌧}\",\"\\uD83C\\uDF27\"]}"}) {
            WebRequest.validateEnvelope(body);
        }
    }
}
