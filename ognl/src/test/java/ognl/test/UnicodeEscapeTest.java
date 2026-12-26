/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package ognl.test;

import ognl.ExpressionSyntaxException;
import ognl.Ognl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UnicodeEscapeTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "'\\u00zz'",
            "\"\\u00zz\"",
            "`\\u00zz`",
            "\\u00zz",
            "name + \\u00zz",
            "'\\uuzzzz'",
            "'\\u004'",
            "'\\u00",
            "\\u004",
            "\\u"
    })
    void malformedEscapeIsASyntaxError(String expression) {
        assertThrows(ExpressionSyntaxException.class, () -> Ognl.parseExpression(expression));
    }

    @Test
    void messageNamesTheExpressionAndThePosition() {
        ExpressionSyntaxException e = assertThrows(ExpressionSyntaxException.class,
                () -> Ognl.parseExpression("'\\u00zz'"));

        assertEquals("Malformed OGNL expression: '\\u00zz'", e.getMessage().split(" \\[")[0]);
        assertEquals("Invalid escape character at line 1 column 3.", e.getReason().getMessage());
    }

    @Test
    void validEscapeIsStillDecoded() throws Exception {
        assertEquals("Ab", Ognl.getValue("'\\u0041\\uu0062'", new Object()));
    }

    @Test
    void escapedBackslashBeforeUIsNotAUnicodeEscape() throws Exception {
        assertEquals("\\u00zz", Ognl.getValue("\"\\\\u00zz\"", new Object()));
    }

    @Test
    void otherErrorsAreNotReportedAsSyntaxErrors() {
        assertThrows(AssertionError.class, () -> Ognl.parseExpression(null));
    }
}
