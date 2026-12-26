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
package org.ognl.test;

import ognl.ExpressionSyntaxException;
import ognl.Ognl;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class UnicodeEscapeTest {

    private static final String[] MALFORMED = {
            "'\\u00zz'",
            "\"\\u00zz\"",
            "\\u00zz",
            "name + \\u00zz",
            "'\\uuzzzz'",
            "'\\u00",
            "\\u"
    };

    @Test
    public void malformedEscapeIsASyntaxError() {
        for (final String expression : MALFORMED) {
            assertThrows(expression, ExpressionSyntaxException.class, () -> Ognl.parseExpression(expression));
        }
    }

    @Test
    public void messageNamesTheExpressionAndThePosition() {
        ExpressionSyntaxException e = assertThrows(ExpressionSyntaxException.class,
                () -> Ognl.parseExpression("'\\u00zz'"));

        assertEquals("Malformed OGNL expression: '\\u00zz'", e.getMessage().split(" \\[")[0]);
        assertEquals("Invalid escape character at line 1 column 3.", e.getReason().getMessage());
    }

    @Test
    public void validEscapeIsStillDecoded() throws Exception {
        assertEquals("Ab", Ognl.getValue("'\\u0041\\uu0062'", new Object()));
    }

    @Test
    public void otherErrorsAreNotReportedAsSyntaxErrors() throws Exception {
        Ognl.parseExpression("((1))"); // loads the parser classes before the stack runs out
        char[] nested = new char[200000];
        Arrays.fill(nested, '(');

        assertThrows(StackOverflowError.class, () -> Ognl.parseExpression(new String(nested)));
    }
}
