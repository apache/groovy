/*
 *  Licensed to the Apache Software Foundation (ASF) under one
 *  or more contributor license agreements.  See the NOTICE file
 *  distributed with this work for additional information
 *  regarding copyright ownership.  The ASF licenses this file
 *  to you under the Apache License, Version 2.0 (the
 *  "License"); you may not use this file except in compliance
 *  with the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package org.apache.groovy.parser.antlr4.util;

import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link StringUtils}.
 */
final class StringUtilsTest {

    @Test
    void replaceEscapesOrdinaryString() {
        String plain = "plain text";
        assertSame(plain, StringUtils.replaceEscapes(plain, StringUtils.NONE_SLASHY));

        assertEquals("$foo", StringUtils.replaceEscapes("\\$foo", StringUtils.NONE_SLASHY));
        assertEquals("ab", StringUtils.replaceEscapes("a\\\nb", StringUtils.NONE_SLASHY));
        assertEquals("ab", StringUtils.replaceEscapes("a\\\r\nb", StringUtils.NONE_SLASHY));
        assertEquals("ab", StringUtils.replaceEscapes("a\\\rb", StringUtils.NONE_SLASHY));
        assertEquals("a", StringUtils.replaceEscapes("a\\\r", StringUtils.NONE_SLASHY));
        assertEquals("a\\\nb", StringUtils.replaceEscapes("a\\\\\nb", StringUtils.NONE_SLASHY));
        assertEquals("a\\\rb", StringUtils.replaceEscapes("a\\\\\rb", StringUtils.NONE_SLASHY));
        assertEquals("abcd", StringUtils.replaceEscapes("a\\\nb\\\r\nc\\\rd", StringUtils.NONE_SLASHY));
        assertEquals("a\\", StringUtils.replaceEscapes("a\\", StringUtils.NONE_SLASHY));

        // Octal \134 produces '\', which chains into \u0041 -> 'A'
        assertEquals("A", StringUtils.replaceEscapes("\\134u0041", StringUtils.NONE_SLASHY));
        // Hex \u005c produces '\', which chains into \n -> newline
        assertEquals("\n", StringUtils.replaceEscapes("\\u005cn", StringUtils.NONE_SLASHY));
    }

    @Test
    void replaceEscapesSlashyAndDollarSlashy() {
        assertEquals("a/bAcde", StringUtils.replaceEscapes("a\\/b\\u0041c\\\nd\\\re", StringUtils.SLASHY));
        assertEquals("a/b$Acde", StringUtils.replaceEscapes("a$/b$$\\u0041c\\\r\nd\\\re", StringUtils.DOLLAR_SLASHY));
        assertEquals("plain", StringUtils.replaceEscapes("plain", StringUtils.SLASHY));
        assertEquals("plain", StringUtils.replaceEscapes("plain", StringUtils.DOLLAR_SLASHY));
    }

    @Test
    void replaceEscapesRejectsInvalidSlashyType() {
        assertThrows(IllegalArgumentException.class, () -> StringUtils.replaceEscapes("abc", -1));
        assertThrows(IllegalArgumentException.class, () -> StringUtils.replaceEscapes("abc", 3));
    }

    @Test
    void replaceHexEscapesHandlesAllDigitRangesAndEdgeCases() {
        String plain = "no escapes";
        assertSame(plain, StringUtils.replaceHexEscapes(plain));

        assertEquals("A", StringUtils.replaceHexEscapes("\\u0041"));
        assertEquals("\u09aF\uABcd", StringUtils.replaceHexEscapes("\\u09aF\\uABcd"));
        assertEquals("\\\\A", StringUtils.replaceHexEscapes("\\\\\\u0041"));

        String evenBackslashes = "\\\\u0041";
        assertSame(evenBackslashes, StringUtils.replaceHexEscapes(evenBackslashes));

        String shortTail = "\\u004";
        assertSame(shortTail, StringUtils.replaceHexEscapes(shortTail));

        String trailingBackslash = "abc\\";
        assertSame(trailingBackslash, StringUtils.replaceHexEscapes(trailingBackslash));

        String nonUnicode = "\\x0041";
        assertSame(nonUnicode, StringUtils.replaceHexEscapes(nonUnicode));

        // Invalid hex characters around the boundaries of '0'-'9', 'A'-'F', 'a'-'f'
        for (String invalid : new String[]{"\\u00/0", "\\u00:0", "\\u00@0", "\\u00G0", "\\u00`0", "\\u00g0"}) {
            assertSame(invalid, StringUtils.replaceHexEscapes(invalid));
        }
    }

    @Test
    void replaceOctalEscapesHandlesOneTwoThreeDigitsAndEdgeCases() {
        String plain = "no escapes";
        assertSame(plain, StringUtils.replaceOctalEscapes(plain));

        // 1-digit escapes
        assertEquals("\0", StringUtils.replaceOctalEscapes("\\0"));
        assertEquals("\7", StringUtils.replaceOctalEscapes("\\7"));
        assertEquals("\78", StringUtils.replaceOctalEscapes("\\78"));
        assertEquals("\7a", StringUtils.replaceOctalEscapes("\\7a"));

        // 2-digit escapes (leading digit 4..7 consumes at most 2 digits)
        assertEquals("\45", StringUtils.replaceOctalEscapes("\\45"));
        assertEquals("\77", StringUtils.replaceOctalEscapes("\\77"));
        assertEquals("\456", StringUtils.replaceOctalEscapes("\\456"));
        assertEquals("\12", StringUtils.replaceOctalEscapes("\\12"));
        assertEquals("\128", StringUtils.replaceOctalEscapes("\\128"));

        // 3-digit escapes (leading digit 0..3 consumes up to 3 digits)
        assertEquals("\000", StringUtils.replaceOctalEscapes("\\000"));
        assertEquals("A", StringUtils.replaceOctalEscapes("\\101"));
        assertEquals("\377", StringUtils.replaceOctalEscapes("\\377"));
        assertEquals("\3771", StringUtils.replaceOctalEscapes("\\3771"));

        // Multiple octal escapes in one string and odd run > 1
        assertEquals("AB", StringUtils.replaceOctalEscapes("\\101\\102"));
        assertEquals("\\\\A", StringUtils.replaceOctalEscapes("\\\\\\101"));

        // Unchanged cases
        for (String unchanged : new String[]{"\\\\101", "abc\\", "\\8", "\\/", "\\a"}) {
            assertSame(unchanged, StringUtils.replaceOctalEscapes(unchanged));
        }
    }

    @Test
    void replaceStandardEscapesHandlesAllEscapesAndBackslashRuns() {
        String plain = "no escapes";
        assertSame(plain, StringUtils.replaceStandardEscapes(plain));

        assertEquals("\b\t\n\f\r \"'", StringUtils.replaceStandardEscapes("\\b\\t\\n\\f\\r\\s\\\"\\'"));
        assertEquals("\\\n", StringUtils.replaceStandardEscapes("\\\\\\n"));
        assertEquals("\\\\\t", StringUtils.replaceStandardEscapes("\\\\\\\\\\t"));

        // Backslash runs not ending in a recognized escape
        assertEquals("\\", StringUtils.replaceStandardEscapes("\\\\"));
        assertEquals("\\\\", StringUtils.replaceStandardEscapes("\\\\\\\\"));
        assertEquals("\\n", StringUtils.replaceStandardEscapes("\\\\n"));
        assertEquals("\\z", StringUtils.replaceStandardEscapes("\\\\z"));
        assertEquals("\\\\z", StringUtils.replaceStandardEscapes("\\\\\\z"));
        assertEquals("\\\\", StringUtils.replaceStandardEscapes("\\\\\\"));

        // Single non-standard escape or trailing single backslash returns input unchanged
        String nonStandard = "\\z";
        assertSame(nonStandard, StringUtils.replaceStandardEscapes(nonStandard));
        String trailing = "abc\\";
        assertSame(trailing, StringUtils.replaceStandardEscapes(trailing));
    }

    @Test
    void utilityHelpersWorkAsExpected() {
        assertEquals(0L, StringUtils.countChar("", 'a'));
        assertEquals(0L, StringUtils.countChar("bbb", 'a'));
        assertEquals(3L, StringUtils.countChar("abaca", 'a'));

        assertEquals("a\nb\rc", StringUtils.removeCR("a\r\nb\rc"));
        assertEquals("", StringUtils.trimQuotations("''", 1));
        assertEquals("hi", StringUtils.trimQuotations("'hi'", 1));
        assertEquals("hi", StringUtils.trimQuotations("'''hi'''", 3));

        assertTrue(StringUtils.matches("abc123", Pattern.compile("[a-z]+\\d+")));
        assertFalse(StringUtils.matches("abc", Pattern.compile("\\d+")));

        assertNull(StringUtils.replace(null, "a", "b"));
        assertEquals("", StringUtils.replace("", "a", "b"));
        assertEquals("aba", StringUtils.replace("aba", null, "b"));
        assertEquals("aba", StringUtils.replace("aba", "", "b"));
        assertEquals("aba", StringUtils.replace("aba", "a", null));
        assertEquals("aba", StringUtils.replace("aba", "z", "y"));
        assertEquals("zbz", StringUtils.replace("aba", "a", "z"));
        assertEquals("b", StringUtils.replace("aba", "a", ""));

        assertTrue(StringUtils.isEmpty(null));
        assertTrue(StringUtils.isEmpty(""));
        assertFalse(StringUtils.isEmpty(" "));
    }
}
