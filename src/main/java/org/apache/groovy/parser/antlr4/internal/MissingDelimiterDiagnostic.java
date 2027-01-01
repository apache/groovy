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
package org.apache.groovy.parser.antlr4.internal;

import groovy.lang.Tuple2;
import org.antlr.v4.runtime.BailErrorStrategy;
import org.antlr.v4.runtime.BufferedTokenStream;
import org.antlr.v4.runtime.CommonToken;
import org.antlr.v4.runtime.NoViableAltException;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.TokenStream;
import org.antlr.v4.runtime.misc.IntervalSet;
import org.apache.groovy.parser.antlr4.util.PositionConfigureUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.apache.groovy.parser.antlr4.GroovyParser.AT;
import static org.apache.groovy.parser.antlr4.GroovyParser.BITAND;
import static org.apache.groovy.parser.antlr4.GroovyParser.BooleanLiteral;
import static org.apache.groovy.parser.antlr4.GroovyParser.BuiltInPrimitiveType;
import static org.apache.groovy.parser.antlr4.GroovyParser.CapitalizedIdentifier;
import static org.apache.groovy.parser.antlr4.GroovyParser.DOT;
import static org.apache.groovy.parser.antlr4.GroovyParser.FloatingPointLiteral;
import static org.apache.groovy.parser.antlr4.GroovyParser.GT;
import static org.apache.groovy.parser.antlr4.GroovyParser.GStringBegin;
import static org.apache.groovy.parser.antlr4.GroovyParser.Identifier;
import static org.apache.groovy.parser.antlr4.GroovyParser.IntegerLiteral;
import static org.apache.groovy.parser.antlr4.GroovyParser.LBRACE;
import static org.apache.groovy.parser.antlr4.GroovyParser.LBRACK;
import static org.apache.groovy.parser.antlr4.GroovyParser.LPAREN;
import static org.apache.groovy.parser.antlr4.GroovyParser.LT;
import static org.apache.groovy.parser.antlr4.GroovyParser.NL;
import static org.apache.groovy.parser.antlr4.GroovyParser.RBRACE;
import static org.apache.groovy.parser.antlr4.GroovyParser.RBRACK;
import static org.apache.groovy.parser.antlr4.GroovyParser.RPAREN;
import static org.apache.groovy.parser.antlr4.GroovyParser.SAFE_INDEX;
import static org.apache.groovy.parser.antlr4.GroovyParser.StringLiteral;
import static org.apache.groovy.parser.antlr4.GroovyParser.VOID;

/**
 * Error-path-only diagnostic for a missing closing delimiter
 * ({@code ')'}, {@code ']'}, or {@code '}'}).
 * <p>
 * Successful parses never call into this class, so there is no steady-state
 * cost.  When a parse has already failed, a single linear scan of the token
 * stream recovers a precise "Missing …" location — something ANTLR4's default
 * mismatch reporting cannot do without grammar-level error alternatives
 * (removed after GROOVY-9588 because they hurt parsing performance).
 * </p>
 * <p>
 * Detection is ordered from most specific to least specific:
 * <ol>
 *   <li>RecognitionException whose sole expected token is a single closer
 *       ({@code RPAREN} / {@code RBRACK} / {@code RBRACE})</li>
 *   <li>Cast / parenthesised-type pattern:
 *       {@code '(' type <expr-start>} without the closing {@code ')'}, in a
 *       group the parser had reached and not already closed before the failure</li>
 *   <li>Unclosed or mismatched {@code (} / {@code [} / {@code ?[} / {@code \{}
 *       on a delimiter stack (innermost first)</li>
 * </ol>
 */
final class MissingDelimiterDiagnostic {

    /**
     * A located missing-delimiter finding.
     */
    static final class Hit {
        final String message;
        final Token at;

        Hit(final String message, final Token at) {
            this.message = message;
            this.at = at;
        }
    }

    private static final String MSG_RPAREN = "Missing ')'";
    private static final String MSG_RBRACK = "Missing ']'";
    private static final String MSG_RBRACE = "Missing '}'";

    private MissingDelimiterDiagnostic() {
    }

    /**
     * @return a hit whose message and caret location describe a missing
     *         closer, or {@code null} if this failure does not look like one
     */
    static Hit locate(final TokenStream tokens, final RecognitionException e) {
        if (tokens == null) {
            return null;
        }

        List<Token> defaultChannel = collectDefaultChannelTokens(tokens);
        if (defaultChannel.isEmpty()) {
            return null;
        }

        // (1) Parser already knows it wanted only one specific closer
        Hit fromExpected = fromSoleExpectedCloser(e, defaultChannel);
        if (fromExpected != null) {
            return fromExpected;
        }

        // (2) Cast form: (type <expr>  — ')' of the cast is missing
        Hit fromCast = fromCastPattern(defaultChannel, failureStart(e), failureEnd(e, defaultChannel));
        if (fromCast != null) {
            return fromCast;
        }

        // (3) Unclosed / mismatched delimiters on a stack
        return fromDelimiterStack(defaultChannel);
    }

    //--------------------------------------------------------------------------
    // Strategy 1 — sole expected token is a closer
    //--------------------------------------------------------------------------

    private static Hit fromSoleExpectedCloser(final RecognitionException e,
                                              final List<Token> defaultChannel) {
        if (e == null) {
            return null;
        }
        IntervalSet expected = e.getExpectedTokens();
        if (expected == null || expected.size() != 1) {
            return null;
        }
        CloserSpec closer = soleCloser(expected);
        if (closer == null) {
            return null;
        }

        // If the corresponding openers/closers are already balanced, the
        // failure is an unexpected intermediate token (e.g. `foo(1;2;3)`),
        // not a missing closer — leave the generic error alone.
        if (closer.depth(defaultChannel) == 0) {
            return null;
        }
        // The parser's sole expected closer may belong to an *outer* family
        // (`(a?[0` expected `)` while the innermost opener is `?[`). Defer to
        // the delimiter stack so the inner `]` is named first.
        if (!closer.matchesInner(innermostOpenType(defaultChannel))) {
            return null;
        }
        return hitAtOffending(e, defaultChannel, closer.message);
    }

    /**
     * The single expected closer, or {@code null} if the expected set is not
     * exactly one of {@code ) } / {@code ] } / {@code } }.
     */
    private static CloserSpec soleCloser(final IntervalSet expected) {
        if (expected.contains(RPAREN)) {
            return new CloserSpec(MSG_RPAREN, true, false, false);
        }
        if (expected.contains(RBRACK)) {
            return new CloserSpec(MSG_RBRACK, false, true, false);
        }
        if (expected.contains(RBRACE)) {
            return new CloserSpec(MSG_RBRACE, false, false, true);
        }
        return null;
    }

    /**
     * Caret on the offender, or just past the last real token when the
     * offender is EOF (whose line/column often sit on the following empty
     * line after a trailing newline).
     */
    private static Hit hitAtOffending(final RecognitionException e,
                                      final List<Token> defaultChannel,
                                      final String message) {
        Token offending = e.getOffendingToken();
        if (offending == null) {
            return null;
        }
        if (offending.getType() == Token.EOF) {
            Token lastReal = lastNonEof(defaultChannel);
            if (lastReal != null) {
                return new Hit(message, insertionPointAfter(lastReal));
            }
        }
        return new Hit(message, offending);
    }

    /**
     * One closer family: the diagnostic sentence and which delimiter depths
     * to count. {@code ?[} is the same opener family as {@code [}.
     * Families are counted independently so a missing {@code ')'} is not
     * masked by balanced braces, and vice versa.
     */
    private record CloserSpec(String message, boolean parens, boolean brackets, boolean braces) {
        int depth(final List<Token> tokens) {
            int depth = 0;
            for (Token t : tokens) {
                int type = t.getType();
                if (opens(type)) {
                    depth++;
                } else if (closes(type) && depth > 0) {
                    depth--;
                }
            }
            return depth;
        }

        private boolean opens(final int type) {
            return parens && type == LPAREN
                    || brackets && isOpenBracket(type)
                    || braces && type == LBRACE;
        }

        private boolean closes(final int type) {
            return parens && type == RPAREN
                    || brackets && type == RBRACK
                    || braces && type == RBRACE;
        }

        boolean matchesInner(final int inner) {
            if (parens) {
                return inner == LPAREN;
            }
            if (brackets) {
                return isOpenBracket(inner);
            }
            return inner == LBRACE;
        }
    }

    /**
     * Type of the innermost still-open delimiter, or {@code 0} if none.
     * Used so a sole expected {@code ')'} does not hide an inner unclosed
     * {@code ?[} / {@code [} (Groovy 4 safe index).
     */
    private static int innermostOpenType(final List<Token> tokens) {
        Deque<Integer> stack = new ArrayDeque<>();
        for (Token t : tokens) {
            int type = t.getType();
            if (type == Token.EOF) {
                break;
            }
            if (isOpenDelimiter(type)) {
                stack.push(type);
            } else if (isCloseDelimiter(type) && !stack.isEmpty() && closes(stack.peek(), type)) {
                stack.pop();
            }
        }
        return stack.isEmpty() ? 0 : stack.peek();
    }

    /**
     * Last non-EOF, non-NL token.  Skipping NL keeps the caret on the last
     * meaningful line (same idea as {@link #fromDelimiterStack}) instead of
     * after a trailing newline that often sits alone on the next source line.
     */
    private static Token lastNonEof(final List<Token> tokens) {
        for (int i = tokens.size() - 1; i >= 0; i--) {
            Token t = tokens.get(i);
            int type = t.getType();
            if (type != Token.EOF && type != NL) {
                return t;
            }
        }
        return null;
    }

    //--------------------------------------------------------------------------
    // Strategy 2 — cast / parenthesised-type pattern (')' only)
    //--------------------------------------------------------------------------

    /**
     * Scan for {@code '(' type <token>} where the {@code ')'} of a cast is
     * missing.  The earliest high-confidence site is reported.
     * <p>
     * Confidence rules avoid flagging parenthesised command expressions
     * such as {@code (foo bar)}:
     * <ul>
     *   <li>type is a built-in primitive / {@code void} (e.g. {@code (int 123)}), or</li>
     *   <li>the token after the type is a literal or {@code '('}
     *       (e.g. {@code (Foo)1}, {@code (Foo)(x)}), where a {@code '('} only
     *       counts in a group that is never closed: {@code (foo(x))} is a call</li>
     * </ul>
     * A {@code (} whose {@code )} precedes {@code failureStart} is skipped: the
     * parser accepted that group before anything went wrong, so it is
     * well-formed input that merely looks like a cast — a formal parameter
     * list {@code (double radius)}, a {@code for (int i = 0; ...)} header, a
     * parenthesised call {@code (Math.max(1, 2))} — and reporting it would
     * move the caret to an unrelated earlier line.
     * <p>
     * A {@code (} after {@code failureEnd} is skipped as well: the parser never
     * got to it, so it cannot be what went wrong.  Ordinary code looks like an
     * unclosed cast there too — a nested call {@code println(foo(1))}, a method
     * header {@code void m(int a)} — and reporting it would move the caret to
     * an unrelated later line.
     * <p>
     * Among the remaining sites the earliest is reported: with
     * {@link BailErrorStrategy} the parser stops at the first recognition
     * failure, so the first incomplete cast the failure involves is the
     * relevant one.
     */
    private static Hit fromCastPattern(final List<Token> tokens, final int failureStart, final int failureEnd) {
        final int n = tokens.size();
        final boolean[] castOpener = castOpeners(tokens, failureStart, failureEnd);
        for (int i = 0; i < n; i++) {
            if (!castOpener[i]) {
                continue;
            }
            int typeStart = skipAnnotations(tokens, i + 1);
            if (typeStart < 0 || typeStart >= n) {
                continue;
            }
            boolean primitiveType = isPrimitiveOrVoid(tokens.get(typeStart).getType());
            int afterType = matchType(tokens, i + 1);
            if (afterType <= i + 1) {
                continue; // no type after '('
            }
            if (afterType >= n) {
                return new Hit(MSG_RPAREN, insertionPointAfter(tokens.get(afterType - 1)));
            }
            Token next = tokens.get(afterType);
            int nt = next.getType();
            if (nt == RPAREN || nt == BITAND) {
                continue; // well-formed cast or intersection type
            }
            // Type continuators that matchType should already have consumed;
            // if they remain, skip rather than false-positive. SAFE_INDEX is
            // the Groovy 4 {@code ?[} opener, the same family as {@code [}.
            if (nt == DOT || nt == LT || nt == LBRACK || nt == SAFE_INDEX) {
                continue;
            }
            if (!primitiveType && nt == LPAREN && skipBalanced(tokens, i, LPAREN, RPAREN) > 0) {
                continue; // a call in closed parens: (bar(1))
            }
            if (primitiveType || isHighConfidenceCastOperand(nt)) {
                return new Hit(MSG_RPAREN, next);
            }
        }
        return null;
    }

    private static boolean isHighConfidenceCastOperand(final int tokenType) {
        return isLiteral(tokenType) || tokenType == LPAREN;
    }

    /**
     * Token index of the earliest token the failure involves: the start of
     * the failed decision for a {@link NoViableAltException}, otherwise the
     * offending token.  {@link Integer#MAX_VALUE} when the exception does not
     * say, so that nothing is ruled out.
     */
    private static int failureStart(final RecognitionException e) {
        if (e == null) {
            return Integer.MAX_VALUE;
        }
        int index = Integer.MAX_VALUE;
        Token offending = e.getOffendingToken();
        if (offending != null && offending.getTokenIndex() >= 0) {
            index = offending.getTokenIndex();
        }
        if (e instanceof NoViableAltException nvae) {
            Token start = nvae.getStartToken();
            if (start != null && start.getTokenIndex() >= 0 && start.getTokenIndex() < index) {
                index = start.getTokenIndex();
            }
        }
        return index;
    }

    /**
     * Token index of the last token the failure involves: the offending token
     * or, when that opens a group that lacks a closer, the end of the group.
     * The parser names the opener of a group whose content it cannot accept, so
     * in {@code println ((int 123)} the offending token is the first {@code (}
     * and the unclosed cast is inside it.  When every group in there is closed,
     * as in {@code println ((1 +* 2) + foo(bar(1)))}, no closer is missing, so
     * neither the offending token nor what follows it is at fault: the index
     * before the offending token.  That rules out the opener itself, which
     * reads as a cast in {@code for (int i = 0; ...)} too.
     * {@link Integer#MAX_VALUE} when the exception does not say or the group is
     * never closed, so that nothing is ruled out.
     */
    private static int failureEnd(final RecognitionException e, final List<Token> tokens) {
        Token offending = e == null ? null : e.getOffendingToken();
        if (offending == null || offending.getTokenIndex() < 0) {
            return Integer.MAX_VALUE;
        }
        if (!isOpenDelimiter(offending.getType())) {
            return offending.getTokenIndex();
        }
        Deque<Integer> open = new ArrayDeque<>();
        boolean closerMissing = false;
        for (Token t : tokens) {
            if (t.getTokenIndex() < offending.getTokenIndex()) {
                continue;
            }
            int type = t.getType();
            if (isOpenDelimiter(type)) {
                open.push(type);
            } else if (isCloseDelimiter(type)) {
                // a closer of another kind ends the groups that lack theirs
                while (!open.isEmpty() && !closes(open.pop(), type)) {
                    closerMissing = true;
                }
                if (open.isEmpty()) {
                    return closerMissing ? t.getTokenIndex() : offending.getTokenIndex() - 1;
                }
            }
        }
        return Integer.MAX_VALUE;
    }

    /**
     * Flags each {@code (} that may open an unclosed cast: every {@code (} up
     * to {@code failureEnd} except those whose matching {@code )} precedes
     * {@code failureStart}.
     * Mismatched closers are left to {@link #fromDelimiterStack}.
     */
    private static boolean[] castOpeners(final List<Token> tokens, final int failureStart, final int failureEnd) {
        final int n = tokens.size();
        boolean[] opener = new boolean[n];
        for (int i = 0; i < n; i++) {
            opener[i] = tokens.get(i).getType() == LPAREN && tokens.get(i).getTokenIndex() <= failureEnd;
        }
        if (failureStart == Integer.MAX_VALUE) {
            return opener;
        }
        Deque<Integer> open = new ArrayDeque<>();
        for (int i = 0; i < n; i++) {
            Token t = tokens.get(i);
            if (t.getTokenIndex() >= failureStart) {
                break;
            }
            if (opener[i]) {
                open.push(i);
            } else if (t.getType() == RPAREN && !open.isEmpty()) {
                opener[open.pop()] = false;
            }
        }
        return opener;
    }

    //--------------------------------------------------------------------------
    // Strategy 3 — delimiter stack (unclosed / mismatched)
    //--------------------------------------------------------------------------

    /**
     * Walk default-channel tokens with a stack of open delimiters.  Reports
     * the innermost missing closer on mismatch or at EOF.
     */
    private static Hit fromDelimiterStack(final List<Token> tokens) {
        Deque<Token> openStack = new ArrayDeque<>();
        Token lastInside = null;

        for (Token t : tokens) {
            int type = t.getType();
            if (type == Token.EOF) {
                break;
            }

            if (isOpenDelimiter(type)) {
                openStack.push(t);
                lastInside = t;
                continue;
            }

            if (isCloseDelimiter(type)) {
                if (openStack.isEmpty()) {
                    // Extra closer — not a *missing* closer.
                    continue;
                }
                Token open = openStack.peek();
                if (closes(open.getType(), type)) {
                    openStack.pop();
                    lastInside = t;
                    continue;
                }
                // Mismatched closer: the opener on top still needs its own
                // closer (e.g. `foo([1, 2)` → missing ']' before ')').
                return hitForOpen(open, lastInside, t);
            }

            // Skip NL so the caret sits after the last meaningful token on a
            // line (e.g. missing '}' after `println 1`), not past the newline.
            if (!openStack.isEmpty() && type != NL) {
                lastInside = t;
            }
        }

        if (!openStack.isEmpty()) {
            Token open = openStack.peek();
            return hitForOpen(open, lastInside, null);
        }
        return null;
    }

    private static Hit hitForOpen(final Token open, final Token lastInside, final Token mismatchCloser) {
        String message = messageForOpen(open.getType());
        // Prefer the insertion point after the last token inside the open
        // delimiter; fall back to the mismatched closer or the opener itself.
        if (lastInside != null && lastInside != open) {
            return new Hit(message, insertionPointAfter(lastInside));
        }
        if (lastInside != null) {
            // Opener with no interior tokens yet — point just past it, or at
            // a mismatched closer if present (e.g. `m( }` → caret at '}').
            if (mismatchCloser != null) {
                return new Hit(message, mismatchCloser);
            }
            return new Hit(message, insertionPointAfter(lastInside));
        }
        if (mismatchCloser != null) {
            return new Hit(message, mismatchCloser);
        }
        return new Hit(message, open);
    }

    private static boolean isOpenDelimiter(final int type) {
        return type == LPAREN || isOpenBracket(type) || type == LBRACE;
    }

    private static boolean isCloseDelimiter(final int type) {
        return type == RPAREN || type == RBRACK || type == RBRACE;
    }

    private static boolean isOpenBracket(final int type) {
        return type == LBRACK || type == SAFE_INDEX;
    }

    private static boolean closes(final int openType, final int closeType) {
        if (openType == LPAREN) {
            return closeType == RPAREN;
        }
        if (isOpenBracket(openType)) {
            return closeType == RBRACK;
        }
        if (openType == LBRACE) {
            return closeType == RBRACE;
        }
        return false;
    }

    private static String messageForOpen(final int openType) {
        if (openType == LPAREN) {
            return MSG_RPAREN;
        }
        if (isOpenBracket(openType)) {
            return MSG_RBRACK;
        }
        return MSG_RBRACE;
    }

    //--------------------------------------------------------------------------
    // Type matching (conservative, token-level) — cast strategy only
    //--------------------------------------------------------------------------

    private static int skipAnnotations(final List<Token> tokens, final int start) {
        int i = start;
        final int n = tokens.size();
        while (i < n && tokens.get(i).getType() == AT) {
            i++;
            if (i >= n || !isIdentifierLike(tokens.get(i).getType())) {
                return -1;
            }
            i++;
            if (i < n && tokens.get(i).getType() == LPAREN) {
                i = skipBalanced(tokens, i, LPAREN, RPAREN);
                if (i < 0) {
                    return -1;
                }
            }
        }
        return i;
    }

    private static int matchType(final List<Token> tokens, final int start) {
        int i = skipAnnotations(tokens, start);
        if (i < 0) {
            return start;
        }
        final int n = tokens.size();
        if (i >= n) {
            return start;
        }

        int head = tokens.get(i).getType();
        if (isPrimitiveOrVoid(head)) {
            i++;
        } else if (isIdentifierLike(head)) {
            i++;
            while (i + 1 < n
                    && tokens.get(i).getType() == DOT
                    && isIdentifierLike(tokens.get(i + 1).getType())) {
                i += 2;
            }
            if (i < n && tokens.get(i).getType() == LT) {
                i = skipBalanced(tokens, i, LT, GT);
                if (i < 0) {
                    return start;
                }
            }
        } else {
            return start;
        }

        while (i + 1 < n
                && tokens.get(i).getType() == LBRACK
                && tokens.get(i + 1).getType() == RBRACK) {
            i += 2;
        }

        return i;
    }

    private static int skipBalanced(final List<Token> tokens, final int openIdx,
                                    final int openType, final int closeType) {
        int depth = 0;
        for (int i = openIdx; i < tokens.size(); i++) {
            int t = tokens.get(i).getType();
            if (t == openType) {
                depth++;
            } else if (t == closeType) {
                depth--;
                if (depth == 0) {
                    return i + 1;
                }
            } else if (t == Token.EOF) {
                return -1;
            }
        }
        return -1;
    }

    //--------------------------------------------------------------------------
    // Token helpers
    //--------------------------------------------------------------------------

    private static List<Token> collectDefaultChannelTokens(final TokenStream tokens) {
        // Must fill through EOF so trailing closers are visible — otherwise an
        // early failure inside a delimiter looks like an unclosed one
        // (e.g. `foo(1;2;3)` fails at ';' before ')' has been pulled).
        if (tokens instanceof BufferedTokenStream) {
            ((BufferedTokenStream) tokens).fill();
        }

        List<Token> result = new ArrayList<>();
        try {
            for (int i = 0; ; i++) {
                Token t = tokens.get(i);
                if (t.getType() == Token.EOF) {
                    result.add(t);
                    break;
                }
                if (t.getChannel() == Token.DEFAULT_CHANNEL) {
                    result.add(t);
                }
            }
        } catch (IndexOutOfBoundsException | IllegalArgumentException ignored) {
            // Non-buffered / partially filled streams may reject absolute get(i)
            // (e.g. UnbufferedTokenStream outside its window).  Partial default-
            // channel tokens are still useful for best-effort diagnostics.
        }
        return result;
    }

    private static boolean isPrimitiveOrVoid(final int tokenType) {
        return tokenType == BuiltInPrimitiveType || tokenType == VOID;
    }

    private static boolean isIdentifierLike(final int tokenType) {
        return tokenType == Identifier || tokenType == CapitalizedIdentifier;
    }

    private static boolean isLiteral(final int tokenType) {
        return tokenType == IntegerLiteral
                || tokenType == FloatingPointLiteral
                || tokenType == StringLiteral
                || tokenType == GStringBegin
                || tokenType == BooleanLiteral;
    }

    /**
     * Caret sits just past {@code token} (the usual "insert closer here" point).
     * <p>
     * Multi-line tokens (triple-quoted strings, multi-line GString fragments,
     * …) place the caret on the <em>last</em> line of the token, after its
     * final content.  Adding the full code-point length to the start column
     * alone would overshoot on the start line when the token text contains
     * newlines.
     * </p>
     * <p>
     * End line/column rules match {@link PositionConfigureUtils#endPosition}
     * so diagnostic carets stay consistent with AST last-position handling
     * (code-point based columns, newline counting).
     * </p>
     */
    private static Token insertionPointAfter(final Token token) {
        CommonToken point = new CommonToken(Token.INVALID_TYPE);
        point.setText("");
        String text = token.getText();
        if (text == null) {
            point.setLine(token.getLine());
            point.setCharPositionInLine(token.getCharPositionInLine());
            return point;
        }
        // endPosition → (line, 1-based exclusive column); ANTLR columns are 0-based
        Tuple2<Integer, Integer> end = PositionConfigureUtils.endPosition(token);
        point.setLine(end.getV1());
        point.setCharPositionInLine(end.getV2() - 1);
        return point;
    }
}
