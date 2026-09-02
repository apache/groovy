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
package org.apache.groovy.json.internal;

import groovy.json.JsonException;
import groovy.json.JsonParser;
import org.codehaus.groovy.runtime.DefaultGroovyMethodsSupport;
import org.codehaus.groovy.runtime.ResourceGroovyMethods;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Base JSON parser.
 * Scaled down version of Boon JsonParser with features
 * removed that are JDK 1.7 dependent or Groovy duplicated functionality.
 */
public abstract class BaseJsonParser implements JsonParser {

    protected static final int COLON = ':';
    protected static final int COMMA = ',';
    protected static final int CLOSED_CURLY = '}';
    protected static final int CLOSED_BRACKET = ']';

    protected static final int LETTER_E = 'e';
    protected static final int LETTER_BIG_E = 'E';

    protected static final int MINUS = '-';
    protected static final int PLUS = '+';

    protected static final int DECIMAL_POINT = '.';

    protected static final int ALPHA_0 = '0';
    protected static final int ALPHA_1 = '1';
    protected static final int ALPHA_2 = '2';
    protected static final int ALPHA_3 = '3';
    protected static final int ALPHA_4 = '4';
    protected static final int ALPHA_5 = '5';
    protected static final int ALPHA_6 = '6';
    protected static final int ALPHA_7 = '7';
    protected static final int ALPHA_8 = '8';
    protected static final int ALPHA_9 = '9';

    protected static final int DOUBLE_QUOTE = '"';

    protected static final int ESCAPE = '\\';

    /**
     * Default maximum nesting depth for arrays/objects: {@code 0}, so no bound is applied unless
     * one is set, per parser or with the {@code groovy.json.maxNestingDepth} system property.
     * Without a bound, a small but deeply nested document drives the recursive-descent parsers
     * into a {@link StackOverflowError}; with one, it fails with a {@link JsonException} instead.
     * Groovy 6 bounds the depth by default, at {@code 1000}, which matches Jackson's
     * {@code StreamReadConstraints} default and sits far above any realistic document.
     */
    public static final int DEFAULT_MAX_NESTING_DEPTH = 0;

    /**
     * Maximum nesting depth permitted for this parser. A value of {@code 0} or less disables
     * the check. Defaults to {@link #DEFAULT_MAX_NESTING_DEPTH}, no bound, unless the
     * {@code groovy.json.maxNestingDepth} system property sets one.
     */
    protected int maxNestingDepth = Integer.getInteger("groovy.json.maxNestingDepth", DEFAULT_MAX_NESTING_DEPTH);

    /**
     * Default maximum length, in characters, of a single JSON number token: {@code 0}, so no
     * bound is applied unless one is set, per parser or with the {@code groovy.json.maxNumberLength}
     * system property. Converting a digit run past the {@code long} range builds a
     * {@link java.math.BigInteger} (or {@link java.math.BigDecimal}), and decimal conversion is
     * superlinear in the digit count, so without a bound a small document can cost quadratic CPU.
     * Groovy 6 bounds the length by default, at {@code 1000}, which matches Jackson's
     * {@code StreamReadConstraints} default and sits far above any realistic number.
     */
    public static final int DEFAULT_MAX_NUMBER_LENGTH = 0;

    /**
     * Maximum length permitted for a single number token. A value of {@code 0} or less disables
     * the check. Defaults to {@link #DEFAULT_MAX_NUMBER_LENGTH}, no bound, unless the
     * {@code groovy.json.maxNumberLength} system property sets one.
     */
    protected int maxNumberLength = Integer.getInteger("groovy.json.maxNumberLength", DEFAULT_MAX_NUMBER_LENGTH);

    /**
     * Current nesting depth while decoding; incremented on entry to an array/object and
     * decremented on exit.
     */
    private int nestingDepth;

    protected static final boolean internKeys = Boolean.parseBoolean(System.getProperty("groovy.json.internKeys", "false"));
    protected static final ConcurrentHashMap<String, String> internedKeysCache;

    private static final Charset UTF_8 = StandardCharsets.UTF_8;

    protected String charset = UTF_8.name();

    private CharBuf fileInputBuf;

    protected int bufSize = 256;

    static {
        if (internKeys) {
            internedKeysCache = new ConcurrentHashMap<String, String>();
        } else {
            internedKeysCache = null;
        }
    }

    protected String charDescription(int c) {
        String charString;
        if (c == ' ') {
            charString = "[SPACE]";
        } else if (c == '\t') {
            charString = "[TAB]";

        } else if (c == '\n') {
            charString = "[NEWLINE]";

        } else {
            charString = "'" + (char) c + "'";
        }

        charString = charString + " with an int value of " + ((int) c);
        return charString;
    }

    public void setCharset(String charset) {
        this.charset = charset;
    }

    /**
     * Returns the maximum nesting depth permitted while parsing.
     *
     * @return the maximum nesting depth, or a value {@code <= 0} when the check is disabled
     */
    public int getMaxNestingDepth() {
        return maxNestingDepth;
    }

    /**
     * Sets the maximum nesting depth permitted while parsing. A value of {@code 0} or less
     * disables the check.
     *
     * @param maxNestingDepth maximum number of nested arrays/objects to allow
     */
    public void setMaxNestingDepth(int maxNestingDepth) {
        this.maxNestingDepth = maxNestingDepth;
    }

    /**
     * Returns the maximum length permitted for a single number token.
     *
     * @return the maximum number length, or a value {@code <= 0} when the check is disabled
     */
    public int getMaxNumberLength() {
        return maxNumberLength;
    }

    /**
     * Sets the maximum length permitted for a single number token. A value of {@code 0} or less
     * disables the check.
     *
     * @param maxNumberLength maximum number of characters in a number token
     */
    public void setMaxNumberLength(int maxNumberLength) {
        this.maxNumberLength = maxNumberLength;
    }

    /**
     * Enforces {@link #maxNumberLength} against a number token about to be converted.
     *
     * @param length the length, in characters, of the number token
     * @throws JsonException if the configured maximum number length would be exceeded
     */
    protected final void checkNumberLength(int length) {
        CharScanner.checkNumberLength(length, maxNumberLength);
    }

    /**
     * Records entry into a nested array or object, enforcing {@link #maxNestingDepth}.
     *
     * @throws JsonException if the configured maximum nesting depth would be exceeded
     */
    protected final void enterNesting() {
        if (maxNestingDepth > 0 && ++nestingDepth > maxNestingDepth) {
            throw new JsonException("Maximum JSON nesting depth of " + maxNestingDepth + " exceeded");
        }
    }

    /**
     * Records exit from a nested array or object.
     */
    protected final void exitNesting() {
        if (nestingDepth > 0) {
            nestingDepth--;
        }
    }

    /**
     * Resets the nesting-depth counter; called at the start of a top-level parse so a reused
     * parser instance starts cleanly.
     */
    protected final void resetNesting() {
        nestingDepth = 0;
    }

    @Override
    public Object parse(String jsonString) {
        return parse(FastStringUtils.toCharArray(jsonString));
    }

    @Override
    public Object parse(byte[] bytes) {
        return parse(bytes, charset);
    }

    @Override
    public Object parse(byte[] bytes, String charset) {
        try {
            return parse(new String(bytes, charset));
        } catch (UnsupportedEncodingException e) {
            return Exceptions.handle(Object.class, e);
        }
    }

    @Override
    public Object parse(CharSequence charSequence) {
        return parse(FastStringUtils.toCharArray(charSequence));
    }

    @Override
    public Object parse(Reader reader) {
        fileInputBuf = IO.read(reader, fileInputBuf, bufSize);
        return parse(fileInputBuf.readForRecycle());
    }

    @Override
    public Object parse(InputStream input) {
        return parse(input, charset);
    }

    @Override
    public Object parse(InputStream input, String charset) {
        try {
            return parse(new InputStreamReader(input, charset));
        } catch (UnsupportedEncodingException e) {
            return Exceptions.handle(Object.class, e);
        }
    }

    @Override
    public Object parse(File file, String charset) {
        Reader reader = null;
        try {
            if (charset == null || charset.isEmpty()) {
                reader = ResourceGroovyMethods.newReader(file);
            } else {
                reader = ResourceGroovyMethods.newReader(file, charset);
            }
            return parse(reader);
        } catch (IOException ioe) {
            throw new JsonException("Unable to process file: " + file.getPath(), ioe);
        } finally {
            if (reader != null) {
                DefaultGroovyMethodsSupport.closeWithWarning(reader);
            }
        }
    }

    protected static boolean isDecimalChar(int currentChar) {
        switch (currentChar) {
            case MINUS:
            case PLUS:
            case LETTER_E:
            case LETTER_BIG_E:
            case DECIMAL_POINT:
                return true;
        }
        return false;
    }

    protected static boolean isDelimiter(int c) {
        return c == COMMA || c == CLOSED_CURLY || c == CLOSED_BRACKET;
    }

    protected static final boolean isNumberDigit(int c) {
        return c >= ALPHA_0 && c <= ALPHA_9;
    }

    protected static final boolean isDoubleQuote(int c) {
        return c == DOUBLE_QUOTE;
    }

    protected static final boolean isEscape(int c) {
        return c == ESCAPE;
    }

    protected static boolean hasEscapeChar(char[] array, int index, int[] indexHolder) {
        char currentChar;
        for (; index < array.length; index++) {
            currentChar = array[index];
            if (isDoubleQuote(currentChar)) {
                indexHolder[0] = index;
                return false;
            } else if (isEscape(currentChar)) {
                indexHolder[0] = index;
                return true;
            }
        }

        indexHolder[0] = index;
        return false;
    }

    int[] indexHolder = new int[1];

    protected static int findEndQuote(final char[] array, int index) {
        char currentChar;
        boolean escape = false;

        for (; index < array.length; index++) {
            currentChar = array[index];
            if (isDoubleQuote(currentChar)) {
                if (!escape) {
                    break;
                }
            }
            escape = isEscape(currentChar) && !escape;
        }
        return index;
    }
}
