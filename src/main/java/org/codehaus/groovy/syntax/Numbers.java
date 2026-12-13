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

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * Utility class for processing and parsing Groovy numeric literals.
 * Provides methods for character classification (digits, hex digits, etc.)
 * and conversion of numeric literal strings to appropriate {@link Number} objects,
 * handling various bases (decimal, octal, hexadecimal, binary) and type suffixes.
 */
public class Numbers {

    //---------------------------------------------------------------------------
    // LEXING SUPPORT

    /**
     * Returns {@code true} if the specified character is a decimal digit (0-9).
     *
     * @param c the character to check
     * @return {@code true} if the character is a decimal digit
     */
    public static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /**
     * Returns {@code true} if the specified character is an octal digit (0-7).
     *
     * @param c the character to check
     * @return {@code true} if the character is an octal digit
     */
    public static boolean isOctalDigit(char c) {
        return c >= '0' && c <= '7';
    }

    /**
     * Returns {@code true} if the specified character is a hexadecimal digit (0-9, A-F, a-f).
     *
     * @param c the character to check
     * @return {@code true} if the character is a hexadecimal digit
     */
    public static boolean isHexDigit(char c) {
        return isDigit(c) || (c >= 'A' && c <= 'F') || (c >= 'a' && c <= 'f');
    }

    /**
     * Returns {@code true} if the specified character is a valid type suffix for a numeric literal.
     * For decimal literals: G/g (BigDecimal), D/d (double), F/f (float).
     * For integer literals: G/g (BigInteger), I/i (int), L/l (long).
     *
     * @param c the character to check
     * @param isDecimal {@code true} if checking a decimal literal suffix, {@code false} for integer
     * @return {@code true} if the character is a valid numeric type specifier
     */
    public static boolean isNumericTypeSpecifier(char c, boolean isDecimal) {
        if (isDecimal) {
            switch (c) {
                case 'G':
                case 'g':
                case 'D':
                case 'd':
                case 'F':
                case 'f':
                    return true;
            }
        } else {
            switch (c) {
                case 'G':
                case 'g':
                case 'I':
                case 'i':
                case 'L':
                case 'l':
                    return true;
            }
        }

        return false;
    }

    //---------------------------------------------------------------------------
    // PARSING SUPPORT

    private static final BigInteger MAX_LONG = BigInteger.valueOf(Long.MAX_VALUE);
    private static final BigInteger MIN_LONG = BigInteger.valueOf(Long.MIN_VALUE);

    private static final BigInteger MAX_INTEGER = BigInteger.valueOf(Integer.MAX_VALUE);
    private static final BigInteger MIN_INTEGER = BigInteger.valueOf(Integer.MIN_VALUE);

    private static final BigDecimal MAX_DOUBLE = new BigDecimal(String.valueOf(Double.MAX_VALUE));
    private static final BigDecimal MIN_DOUBLE = MAX_DOUBLE.negate();

    private static final BigDecimal MAX_FLOAT = new BigDecimal(String.valueOf(Float.MAX_VALUE));
    private static final BigDecimal MIN_FLOAT = MAX_FLOAT.negate();

    /**
     * Builds a Number from the given integer descriptor.  Creates the narrowest
     * type possible, or a specific type, if specified.
     *
     * @param text literal text to parse
     * @return instantiated Number object
     * @throws NumberFormatException if the number does not fit within the type requested by the type
     *                               specifier suffix (invalid numbers don't make it here)
     */
    public static Number parseInteger(String text) {
        Number fast = parseSimpleDecimalInteger(text);
        if (fast != null) {
            return fast;
        }

        String text1 = text;
        // remove placeholder underscore before starting
        if (text1.indexOf('_') >= 0) {
            text1 = text1.replace("_", "");
        }

        char c;
        int length = text1.length();

        //
        // Strip off the sign, if present

        boolean negative = false;
        if ((c = text1.charAt(0)) == '-' || c == '+') {
            negative = (c == '-');
            text1 = text1.substring(1, length);
            length -= 1;
        }

        //
        // Determine radix (default is 10).

        int radix = 10;
        if (text1.charAt(0) == '0' && length > 1) {
            c = text1.charAt(1);
            if (c == 'X' || c == 'x') {
                radix = 16;
                text1 = text1.substring(2, length);
                length -= 2;
            } else if (c == 'B' || c == 'b') {
                radix = 2;
                text1 = text1.substring(2, length);
                length -= 2;
            } else {
                radix = 8;
            }
        }

        //
        // Strip off any type specifier and convert it to lower
        // case, if present.

        char type = 'x';  // pick best fit
        if (isNumericTypeSpecifier(text1.charAt(length - 1), false)) {
            type = Character.toLowerCase(text1.charAt(length - 1));
            text1 = text1.substring(0, length - 1);

            length -= 1;
        }

        //
        // Add the sign back, if necessary

        if (negative) {
            text1 = "-" + text1;
        }

        //
        // Build the specified type or, if no type was specified, the
        // smallest type in which the number will fit.

        BigInteger value = new BigInteger(text1, radix);

        switch (type) {
            case 'i':
                if (radix == 10 && (value.compareTo(MAX_INTEGER) > 0 || value.compareTo(MIN_INTEGER) < 0)) {
                    throw new NumberFormatException("Integer number too large: " + value);
                } else {
                    return value.intValue();
                }
            case 'l':
                if (radix == 10 && (value.compareTo(MAX_LONG) > 0 || value.compareTo(MIN_LONG) < 0)) {
                    throw new NumberFormatException("Long number too large: " + value);
                } else {
                    return value.longValue();
                }
            case 'g':
                return value;
            default:
                // If not specified, we will return the narrowest possible
                // of Integer, Long, and BigInteger.
                if (value.compareTo(MAX_INTEGER) <= 0 && value.compareTo(MIN_INTEGER) >= 0) {
                    return value.intValue();
                } else if (value.compareTo(MAX_LONG) <= 0 && value.compareTo(MIN_LONG) >= 0) {
                    return value.longValue();
                }
                return value;
        }
    }

    /**
     * Fast path for common decimal integer literals (up to 18 digits, no underscores, no base
     * prefix, optional {@code i}/{@code I}/{@code l}/{@code L} suffix). Avoids {@link BigInteger}
     * and substring allocations; returns {@code null} to fall back to the general path.
     */
    private static Number parseSimpleDecimalInteger(final String text) {
        int len = text.length();
        if (len == 0) {
            return null;
        }
        int start = 0;
        boolean negative = false;
        char first = text.charAt(0);
        if (first == '-' || first == '+') {
            negative = (first == '-');
            start = 1;
            if (start == len) {
                return null;
            }
            first = text.charAt(1);
        }
        int remaining = len - start;
        if (remaining == 1) {
            return isDigit(first) ? (negative ? -(first - '0') : (first - '0')) : null;
        }
        if (first < '1' || first > '9' || remaining > 19) {
            return null;
        }
        int end = len;
        char type = extractSimpleIntegerSuffix(text.charAt(len - 1));
        if (type != 'x') {
            end = len - 1;
        }
        // Up to 18 decimal digits always fit in signed long without overflow.
        if (end - start > 18) {
            return null;
        }
        long val = parseUnsignedDecimalDigits(text, start + 1, end, first - '0');
        return val < 0L ? null : boxSimpleDecimalInteger(val, negative, type);
    }

    private static char extractSimpleIntegerSuffix(final char suffix) {
        if (suffix == 'l' || suffix == 'L') {
            return 'l';
        }
        if (suffix == 'i' || suffix == 'I') {
            return 'i';
        }
        return 'x';
    }

    private static long parseUnsignedDecimalDigits(final String text, final int from, final int end, long val) {
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            if (!isDigit(c)) {
                return -1L;
            }
            val = val * 10L + (c - '0');
        }
        return val;
    }

    private static Number boxSimpleDecimalInteger(final long val, final boolean negative, final char type) {
        long signed = negative ? -val : val;
        if (type == 'l') {
            return signed;
        }
        if (signed >= Integer.MIN_VALUE && signed <= Integer.MAX_VALUE) {
            return (int) signed;
        }
        return type == 'i' ? null : signed;
    }

    /**
     * Builds a Number from the given decimal descriptor.  Uses BigDecimal,
     * unless, Double or Float is requested.
     *
     * @param text literal text to parse
     * @return instantiated Number object
     * @throws NumberFormatException if the number does not fit within the type
     *                               requested by the type specifier suffix (invalid numbers don't make
     *                               it here)
     */
    public static Number parseDecimal(String text) {
        if (text.indexOf('_') >= 0) {
            text = text.replace("_", "");
        }
        int length = text.length();

        //
        // Strip off any type specifier and convert it to lower
        // case, if present.

        char type = 'x';
        if (isNumericTypeSpecifier(text.charAt(length - 1), true)) {
            type = Character.toLowerCase(text.charAt(length - 1));
            text = text.substring(0, length - 1);
        }

        //
        // Build the specified type or default to BigDecimal

        BigDecimal value = new BigDecimal(text);
        switch (type) {
            case 'f':
                if (value.compareTo(MAX_FLOAT) <= 0 && value.compareTo(MIN_FLOAT) >= 0) {
                    return Float.parseFloat(text);
                }
                throw new NumberFormatException("out of range");

            case 'd':
                if (value.compareTo(MAX_DOUBLE) <= 0 && value.compareTo(MIN_DOUBLE) >= 0) {
                    return Double.parseDouble(text);
                }
                throw new NumberFormatException("out of range");

            case 'g':
            default:
                return value;
        }
    }

}
