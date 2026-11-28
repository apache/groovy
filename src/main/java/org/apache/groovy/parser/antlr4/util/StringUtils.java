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

import org.codehaus.groovy.syntax.Numbers;

import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Utilities for handling strings
 *
 */
public class StringUtils {
    /**
     * Slashy kind for an ordinary string. {@link #replaceEscapes} then
     * rewrites hex, octal, and standard escapes, drops a backslash that
     * continues a line, and turns {@code \$} into {@code $}.
     */
    public static final int NONE_SLASHY = 0;
    /**
     * Slashy kind for a {@code /.../} string. {@link #replaceEscapes}
     * rewrites hex escapes, drops a backslash that continues a line, and
     * turns {@code \/} into {@code /}.
     */
    public static final int SLASHY = 1;
    /**
     * Slashy kind for a {@code $/.../$} string. {@link #replaceEscapes}
     * rewrites hex escapes, drops a backslash that continues a line, turns
     * {@code $/} into {@code /}, and turns {@code $$} into {@code $}.
     */
    public static final int DOLLAR_SLASHY = 2;

    /**
     * Rewrites escapes in {@code text} according to {@code slashyType}.
     * {@link #NONE_SLASHY} applies the full set used for an ordinary
     * string. {@link #SLASHY} and {@link #DOLLAR_SLASHY} apply the smaller
     * slashy sets. Any other {@code slashyType} is rejected.
     *
     * @param text source text, still containing escape sequences
     * @param slashyType {@link #NONE_SLASHY}, {@link #SLASHY}, or
     *        {@link #DOLLAR_SLASHY}
     * @return {@code text} with those escapes replaced
     */
    public static String replaceEscapes(String text, int slashyType) {
        if (slashyType == NONE_SLASHY) {
            text = replaceEscapes(text);
        } else if (slashyType == SLASHY || slashyType == DOLLAR_SLASHY) {
            text = replaceHexEscapes(text);
            text = replaceLineEscape(text);

            if (slashyType == SLASHY) {
                text = replace(text,"\\/", "/");
            } else if (slashyType == DOLLAR_SLASHY) {
                text = replace(text,"$/", "/");
                text = replace(text,"$$", "$");
            }
        } else  {
            throw new IllegalArgumentException("Invalid slashyType: " + slashyType);
        }

        return text;
    }

    /**
     * Replaces each <code>&#92;uXXXX</code> whose leading backslashes are even with
     * the corresponding character. A match with an odd run of backslashes
     * is left unchanged. A string that contains no backslash is returned
     * as it was given.
     *
     * @param text source text
     * @return {@code text} with those hex escapes replaced
     */
    public static String replaceHexEscapes(String text) {
        int bsStart = text.indexOf('\\');
        if (bsStart < 0) {
            return text;
        }
        int len = text.length();
        StringBuilder buf = null;
        int lastCopied = 0;
        while (bsStart >= 0) {
            int bsEnd = skipBackslashes(text, bsStart, len);
            int nextPos = bsEnd;
            if (((bsEnd - bsStart) & 1) != 0 && bsEnd + 5 <= len && text.charAt(bsEnd) == 'u') {
                int codePoint = parseHex4(text, bsEnd + 1);
                if (codePoint >= 0) {
                    buf = ensureBuffer(buf, len);
                    buf.append(text, lastCopied, bsEnd - 1).append((char) codePoint);
                    nextPos = bsEnd + 5;
                    lastCopied = nextPos;
                }
            }
            bsStart = text.indexOf('\\', nextPos);
        }
        return finishReplacement(text, buf, lastCopied, len);
    }

    /**
     * Replaces an octal escape of up to three digits, when its leading
     * backslashes are even, with the corresponding character. A match with
     * an odd run of backslashes is left unchanged. A string that contains
     * no backslash is returned as it was given.
     *
     * @param text source text
     * @return {@code text} with those octal escapes replaced
     */
    public static String replaceOctalEscapes(String text) {
        int bsStart = text.indexOf('\\');
        if (bsStart < 0) {
            return text;
        }
        int len = text.length();
        StringBuilder buf = null;
        int lastCopied = 0;
        while (bsStart >= 0) {
            int bsEnd = skipBackslashes(text, bsStart, len);
            int nextPos = bsEnd;
            if (((bsEnd - bsStart) & 1) != 0 && bsEnd < len && Numbers.isOctalDigit(text.charAt(bsEnd))) {
                long packed = parseOctalEscape(text, bsEnd, len);
                int end = (int) (packed >>> 8);
                buf = ensureBuffer(buf, len);
                buf.append(text, lastCopied, bsEnd - 1).append((char) (packed & 0xFF));
                nextPos = end;
                lastCopied = end;
            }
            bsStart = text.indexOf('\\', nextPos);
        }
        return finishReplacement(text, buf, lastCopied, len);
    }

    /**
     * Replaces {@code \b}, {@code \t}, {@code \n}, {@code \f}, {@code \r},
     * {@code \s} (a space), {@code \"}, and {@code \'} when the leading
     * backslashes are even. Any other escaped character is kept. Each
     * remaining {@code \\} then becomes one backslash. A string that
     * contains no backslash is returned as it was given.
     *
     * @param text source text
     * @return {@code text} with those standard escapes replaced
     */
    public static String replaceStandardEscapes(String text) {
        int bsStart = text.indexOf('\\');
        if (bsStart < 0) {
            return text;
        }
        int len = text.length();
        StringBuilder buf = null;
        int lastCopied = 0;
        while (bsStart >= 0) {
            int bsEnd = skipBackslashes(text, bsStart, len);
            int bsCount = bsEnd - bsStart;
            int nextPos = bsEnd;
            int unescaped = ((bsCount & 1) != 0 && bsEnd < len) ? unescapeStandardChar(text.charAt(bsEnd)) : -1;
            if (unescaped >= 0) {
                buf = ensureBuffer(buf, len);
                buf.append(text, lastCopied, bsStart);
                buf.append(text, bsStart, bsStart + ((bsCount - 1) >>> 1));
                buf.append((char) unescaped);
                nextPos = bsEnd + 1;
                lastCopied = nextPos;
            } else if (bsCount >= 2) {
                buf = ensureBuffer(buf, len);
                buf.append(text, lastCopied, bsStart);
                buf.append(text, bsStart, bsStart + ((bsCount + 1) >>> 1));
                lastCopied = bsEnd;
            }
            bsStart = text.indexOf('\\', nextPos);
        }
        return finishReplacement(text, buf, lastCopied, len);
    }

    /**
     * Replaces every {@code \r\n} in {@code text} with {@code \n}. A lone
     * {@code \r} is left in place.
     *
     * @param text source text
     * @return {@code text} with CRLF pairs folded to LF
     */
	public static String removeCR(String text) {
		return replace(text,"\r\n", "\n");
	}

    /**
     * Counts how many UTF-16 code units in {@code text} equal {@code c}.
     *
     * @param text source text
     * @param c code unit to count
     * @return how many times {@code c} occurs
     */
	public static long countChar(String text, char c) {
		return text.chars().filter(e -> c == e).count();
	}

    /**
     * Drops {@code quotationLength} characters from each end of
     * {@code text}. When {@code text} is exactly twice that long, the
     * result is empty.
     *
     * @param text quoted text, including the quote characters
     * @param quotationLength number of characters in one quote delimiter
     * @return the characters between the two delimiters
     */
	public static String trimQuotations(String text, int quotationLength) {
		int length = text.length();
		return length == quotationLength << 1 ? "" : text.substring(quotationLength, length - quotationLength);
	}

    /**
     * Reports whether the whole of {@code text} matches {@code pattern}.
     *
     * @param text text to test
     * @param pattern pattern applied with {@link Matcher#matches}
     * @return {@code true} when {@code pattern} matches all of {@code text}
     */
	public static boolean matches(String text, Pattern pattern) {
		return pattern.matcher(text).matches();
	}

	/**
	 * The modified implementation is based on StringUtils#replace(String text, String searchString, String replacement, int max), Apache commons-lang3-3.6
	 *
	 * <p>Replaces all occurrences of a String within another String.</p>
	 *
	 * <p>A {@code null} reference passed to this method is a no-op.</p>
	 *
	 * <pre>
	 * StringUtils.replace(null, *, *)        = null
	 * StringUtils.replace("", *, *)          = ""
	 * StringUtils.replace("any", null, *)    = "any"
	 * StringUtils.replace("any", *, null)    = "any"
	 * StringUtils.replace("any", "", *)      = "any"
	 * StringUtils.replace("aba", "a", null)  = "aba"
	 * StringUtils.replace("aba", "a", "")    = "b"
	 * StringUtils.replace("aba", "a", "z")   = "zbz"
	 * </pre>
	 *
	 * @param text  text to search and replace in, may be null
	 * @param searchString  the String to search for, may be null
	 * @param replacement  the String to replace it with, may be null
	 * @return the text with any replacements processed,
	 *  {@code null} if null String input
	 */
	public static String replace(final String text, String searchString, final String replacement) {
		if (isEmpty(text) || isEmpty(searchString) || replacement == null) return text;

		int start = 0;
		int end = text.indexOf(searchString, start);
		if (end == INDEX_NOT_FOUND) {
			return text;
		}
		final int replLength = searchString.length();
		int increase = replacement.length() - replLength;
		increase = (increase < 0 ? 0 : increase) * 16;
		final StringBuilder buf = new StringBuilder(text.length() + increase);
		while (end != INDEX_NOT_FOUND) {
			buf.append(text, start, end).append(replacement);
			start = end + replLength;
			end = text.indexOf(searchString, start);
		}
		buf.append(text, start, text.length());
		return buf.toString();
	}

	/**
	 * Copied from Apache commons-lang3-3.6
	 *
	 * <p>Checks if a CharSequence is empty ("") or null.</p>
	 *
	 * <pre>
	 * StringUtils.isEmpty(null)      = true
	 * StringUtils.isEmpty("")        = true
	 * StringUtils.isEmpty(" ")       = false
	 * StringUtils.isEmpty("bob")     = false
	 * StringUtils.isEmpty("  bob  ") = false
	 * </pre>
	 *
	 * <p>NOTE: This method changed in Lang version 2.0.
	 * It no longer trims the CharSequence.
	 * That functionality is available in isBlank().</p>
	 *
	 * @param cs  the CharSequence to check, may be null
	 * @return {@code true} if the CharSequence is empty or null
	 */
	public static boolean isEmpty(final CharSequence cs) {
		return cs == null || cs.length() == 0;
	}

    private static String replaceEscapes(String text) {
        if (text.indexOf('\\') < 0) {
            return text;
        }
        text = replace(text, "\\$", "$");
        text = replaceLineEscape(text);
        return replaceStandardEscapes(replaceHexEscapes(replaceOctalEscapes(text)));
    }

    private static String replaceLineEscape(String text) {
        int bsStart = text.indexOf('\\');
        if (bsStart < 0) {
            return text;
        }
        int len = text.length();
        StringBuilder buf = null;
        int lastCopied = 0;
        while (bsStart >= 0) {
            int bsEnd = skipBackslashes(text, bsStart, len);
            int nextPos = bsEnd;
            if (((bsEnd - bsStart) & 1) != 0) {
                int lineEnd = matchLineBreakEnd(text, bsEnd, len);
                if (lineEnd > 0) {
                    buf = ensureBuffer(buf, len);
                    buf.append(text, lastCopied, bsEnd - 1);
                    nextPos = lineEnd;
                    lastCopied = lineEnd;
                }
            }
            bsStart = text.indexOf('\\', nextPos);
        }
        return finishReplacement(text, buf, lastCopied, len);
    }

    private static int matchLineBreakEnd(final String text, final int index, final int len) {
        if (index >= len) {
            return -1;
        }
        char c = text.charAt(index);
        if (c == '\n') {
            return index + 1;
        }
        if (c == '\r') {
            return (index + 1 < len && text.charAt(index + 1) == '\n') ? index + 2 : index + 1;
        }
        return -1;
    }

    private static StringBuilder ensureBuffer(final StringBuilder buf, final int capacity) {
        return buf != null ? buf : new StringBuilder(capacity);
    }

    private static int skipBackslashes(final String text, int index, final int len) {
        while (index < len && text.charAt(index) == '\\') {
            index++;
        }
        return index;
    }

    private static String finishReplacement(final String text, final StringBuilder buf, final int lastCopied, final int len) {
        if (buf == null) {
            return text;
        }
        buf.append(text, lastCopied, len);
        return buf.toString();
    }

    /**
     * Parses up to three octal digits starting at {@code start} (matching {@code [0-3]?[0-7]?[0-7]}).
     * Packs the exclusive end index in bits 8..39 and the decoded character value (0..255) in bits 0..7.
     */
    private static long parseOctalEscape(final String text, final int start, final int len) {
        char d1 = text.charAt(start);
        int val = d1 - '0';
        int end = start + 1;
        if (end < len && Numbers.isOctalDigit(text.charAt(end))) {
            val = (val << 3) | (text.charAt(end) - '0');
            end++;
            if (d1 <= '3' && end < len && Numbers.isOctalDigit(text.charAt(end))) {
                val = (val << 3) | (text.charAt(end) - '0');
                end++;
            }
        }
        return ((long) end << 8) | val;
    }

    private static int parseHex4(final String text, final int start) {
        int value = 0;
        for (int i = start, end = start + 4; i < end; i++) {
            char c = text.charAt(i);
            if (!HexFormat.isHexDigit(c)) {
                return -1;
            }
            value = (value << 4) | HexFormat.fromHexDigit(c);
        }
        return value;
    }

    private static int unescapeStandardChar(final char c) {
        return switch (c) {
            case 'b' -> '\b';
            case 't' -> '\t';
            case 'n' -> '\n';
            case 'f' -> '\f';
            case 'r' -> '\r';
            case 's' -> ' ';
            case '"', '\'' -> c;
            default -> -1;
        };
    }

    /**
	 * Copied from Apache commons-lang3-3.6
	 *
	 * Represents a failed index search.
	 */
	private static final int INDEX_NOT_FOUND = -1;
}
