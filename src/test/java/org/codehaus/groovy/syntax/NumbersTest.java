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
package org.codehaus.groovy.syntax;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link Numbers}.
 */
final class NumbersTest {

    @Test
    void characterClassifiersRecognizeDigitsAndTypeSpecifiers() {
        assertTrue(Numbers.isDigit('0'));
        assertTrue(Numbers.isDigit('9'));
        assertFalse(Numbers.isDigit('/'));
        assertFalse(Numbers.isDigit(':'));

        assertTrue(Numbers.isOctalDigit('0'));
        assertTrue(Numbers.isOctalDigit('7'));
        assertFalse(Numbers.isOctalDigit('8'));

        assertTrue(Numbers.isHexDigit('0'));
        assertTrue(Numbers.isHexDigit('A'));
        assertTrue(Numbers.isHexDigit('f'));
        assertFalse(Numbers.isHexDigit('g'));

        for (char c : new char[]{'G', 'g', 'D', 'd', 'F', 'f'}) {
            assertTrue(Numbers.isNumericTypeSpecifier(c, true));
        }
        assertFalse(Numbers.isNumericTypeSpecifier('I', true));

        for (char c : new char[]{'G', 'g', 'I', 'i', 'L', 'l'}) {
            assertTrue(Numbers.isNumericTypeSpecifier(c, false));
        }
        assertFalse(Numbers.isNumericTypeSpecifier('D', false));
    }

    @Test
    void parseIntegerFastPathHandlesCommonDecimalLiterals() {
        assertEquals(Integer.valueOf(0), Numbers.parseInteger("0"));
        assertEquals(Integer.valueOf(0), Numbers.parseInteger("-0"));
        assertEquals(Integer.valueOf(0), Numbers.parseInteger("+0"));
        assertEquals(Integer.valueOf(9), Numbers.parseInteger("9"));
        assertEquals(Integer.valueOf(-9), Numbers.parseInteger("-9"));
        assertEquals(Integer.valueOf(5), Numbers.parseInteger("+5"));

        assertEquals(Integer.valueOf(42), Numbers.parseInteger("42"));
        assertEquals(Integer.valueOf(-42), Numbers.parseInteger("-42"));
        assertEquals(Integer.valueOf(42), Numbers.parseInteger("+42"));
        assertEquals(Integer.valueOf(Integer.MAX_VALUE), Numbers.parseInteger("2147483647"));
        assertEquals(Integer.valueOf(Integer.MIN_VALUE), Numbers.parseInteger("-2147483648"));

        assertEquals(Long.valueOf(2147483648L), Numbers.parseInteger("2147483648"));
        assertEquals(Long.valueOf(-2147483649L), Numbers.parseInteger("-2147483649"));
        assertEquals(Long.valueOf(999999999999999999L), Numbers.parseInteger("999999999999999999"));
        assertEquals(Long.valueOf(-999999999999999999L), Numbers.parseInteger("-999999999999999999"));

        assertEquals(Integer.valueOf(42), Numbers.parseInteger("42i"));
        assertEquals(Integer.valueOf(42), Numbers.parseInteger("42I"));
        assertEquals(Integer.valueOf(-42), Numbers.parseInteger("-42i"));
        assertEquals(Long.valueOf(42L), Numbers.parseInteger("42l"));
        assertEquals(Long.valueOf(42L), Numbers.parseInteger("42L"));
        assertEquals(Long.valueOf(-42L), Numbers.parseInteger("-42L"));
        assertEquals(Long.valueOf(999999999999999999L), Numbers.parseInteger("999999999999999999L"));
    }

    @Test
    void parseIntegerFallbackHandlesRadicesSuffixesUnderscoresBigIntegersAndErrors() {
        // Leading zero forms (octal, hex, binary, 0L, 0i)
        assertEquals(Long.valueOf(0L), Numbers.parseInteger("0L"));
        assertEquals(Integer.valueOf(0), Numbers.parseInteger("0i"));
        assertEquals(Integer.valueOf(63), Numbers.parseInteger("077"));
        assertEquals(Integer.valueOf(-63), Numbers.parseInteger("-077"));
        assertEquals(Integer.valueOf(255), Numbers.parseInteger("0xFF"));
        assertEquals(Integer.valueOf(-16), Numbers.parseInteger("-0X10"));
        assertEquals(Integer.valueOf(10), Numbers.parseInteger("0b1010"));
        assertEquals(Integer.valueOf(3), Numbers.parseInteger("0B11"));
        assertEquals(Integer.valueOf(-1), Numbers.parseInteger("0xFFFFFFFFi"));
        assertEquals(Long.valueOf(-1L), Numbers.parseInteger("0xFFFFFFFFFFFFFFFFL"));

        // Underscores and G/g suffix
        assertEquals(Integer.valueOf(1000), Numbers.parseInteger("1_000"));
        assertEquals(BigInteger.valueOf(123), Numbers.parseInteger("123g"));
        assertEquals(BigInteger.valueOf(-123), Numbers.parseInteger("-123G"));

        // 19+ digits boundary (Long vs BigInteger)
        assertEquals(Long.valueOf(Long.MAX_VALUE), Numbers.parseInteger("9223372036854775807"));
        assertEquals(Long.valueOf(Long.MIN_VALUE), Numbers.parseInteger("-9223372036854775808"));
        assertEquals(new BigInteger("9223372036854775808"), Numbers.parseInteger("9223372036854775808"));
        assertEquals(new BigInteger("-9223372036854775809"), Numbers.parseInteger("-9223372036854775809"));
        assertEquals(new BigInteger("12345678901234567890"), Numbers.parseInteger("12345678901234567890"));

        // Suffix overflow and malformed inputs
        assertThrows(NumberFormatException.class, () -> Numbers.parseInteger("2147483648i"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseInteger("-2147483649I"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseInteger("9223372036854775808L"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseInteger("-9223372036854775809l"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseInteger("a"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseInteger("-a"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseInteger("a1"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseInteger("12a"));
        assertThrows(IndexOutOfBoundsException.class, () -> Numbers.parseInteger(""));
        assertThrows(IndexOutOfBoundsException.class, () -> Numbers.parseInteger("-"));
        assertThrows(IndexOutOfBoundsException.class, () -> Numbers.parseInteger("+"));
    }

    @Test
    void parseDecimalHandlesPlainUnderscoresSuffixesAndOverflow() {
        assertEquals(new BigDecimal("1.5"), Numbers.parseDecimal("1.5"));
        assertEquals(new BigDecimal("1.5"), Numbers.parseDecimal("1.5g"));
        assertEquals(new BigDecimal("1.5"), Numbers.parseDecimal("1.5G"));
        assertEquals(new BigDecimal("1000.25"), Numbers.parseDecimal("1_000.25"));
        assertEquals(Float.valueOf(1.5f), Numbers.parseDecimal("1.5f"));
        assertEquals(Float.valueOf(1000.5f), Numbers.parseDecimal("1_000.5F"));
        assertEquals(Double.valueOf(1.5d), Numbers.parseDecimal("1.5d"));
        assertEquals(Double.valueOf(1000.5d), Numbers.parseDecimal("1_000.5D"));

        assertThrows(NumberFormatException.class, () -> Numbers.parseDecimal("1e40f"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseDecimal("-1e40f"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseDecimal("1e400d"));
        assertThrows(NumberFormatException.class, () -> Numbers.parseDecimal("-1e400d"));
    }
}
