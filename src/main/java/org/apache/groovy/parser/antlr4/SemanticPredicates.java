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
package org.apache.groovy.parser.antlr4;

import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.TokenStream;
import org.antlr.v4.runtime.atn.ATN;
import org.antlr.v4.runtime.atn.LL1Analyzer;
import org.antlr.v4.runtime.atn.PredictionContext;
import org.antlr.v4.runtime.misc.IntervalSet;
import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.ast.ModifierNode;

import java.util.BitSet;

import static org.apache.groovy.parser.antlr4.GroovyParser.ASSIGN;
import static org.apache.groovy.parser.antlr4.GroovyParser.AT;
import static org.apache.groovy.parser.antlr4.GroovyParser.BuiltInPrimitiveType;
import static org.apache.groovy.parser.antlr4.GroovyParser.COLON;
import static org.apache.groovy.parser.antlr4.GroovyParser.CapitalizedIdentifier;
import static org.apache.groovy.parser.antlr4.GroovyParser.DO;
import static org.apache.groovy.parser.antlr4.GroovyParser.DOT;
import static org.apache.groovy.parser.antlr4.GroovyParser.ExpressionContext;
import static org.apache.groovy.parser.antlr4.GroovyParser.FOR;
import static org.apache.groovy.parser.antlr4.GroovyParser.GStringBegin;
import static org.apache.groovy.parser.antlr4.GroovyParser.GStringEnd;
import static org.apache.groovy.parser.antlr4.GroovyParser.Identifier;
import static org.apache.groovy.parser.antlr4.GroovyParser.LBRACK;
import static org.apache.groovy.parser.antlr4.GroovyParser.LPAREN;
import static org.apache.groovy.parser.antlr4.GroovyParser.LT;
import static org.apache.groovy.parser.antlr4.GroovyParser.MUL;
import static org.apache.groovy.parser.antlr4.GroovyParser.NL;
import static org.apache.groovy.parser.antlr4.GroovyParser.PostfixExprAltContext;
import static org.apache.groovy.parser.antlr4.GroovyParser.RBRACK;
import static org.apache.groovy.parser.antlr4.GroovyParser.RPAREN;
import static org.apache.groovy.parser.antlr4.GroovyParser.SAFE_INDEX;
import static org.apache.groovy.parser.antlr4.GroovyParser.StringLiteral;
import static org.apache.groovy.parser.antlr4.GroovyParser.VOID;
import static org.apache.groovy.parser.antlr4.GroovyParser.WHILE;
import static org.apache.groovy.parser.antlr4.GroovyParser.YIELD;

/**
 * Semantic predicates for the lexer and parser.
 * <p>
 * Lexer helpers on this class run on the tokenisation hot path (GString
 * {@code $}, slashy strings, newline-as-separator). They use direct character
 * tests, not regular expressions. Parser helpers such as
 * {@link #isIdentifierAssign(TokenStream)} and {@link #isNamedArg(TokenStream)} use
 * O(1) bitset lookups and linear-time lookahead scans so {@code AdaptivePredict}
 * can resolve syntactic conflicts without falling back from SLL to LL.
 * </p>
 */
public class SemanticPredicates {
    private static final int PATH_EXPRESSION_ARGUMENTS = 2;
    private static final int PATH_EXPRESSION_CLOSURE_OR_LAMBDA = 3;

    /**
     * FIRST({@code elementValuePairName}), taken from the generated ATN so a
     * new token alternative on {@code identifier} or {@code keywords} is picked
     * up without a parallel Java list. Used to distinguish {@code @Foo(a = 1)}
     * (named pairs) from a single element value.
     */
    private static final BitSet ELEMENT_VALUE_PAIR_NAME_TYPES =
            firstTokens(GroovyParser.RULE_elementValuePairName);

    /**
     * FIRST({@code identifier}), taken from the generated ATN so contextual
     * keywords stay automatically in sync with the grammar.
     */
    private static final BitSet IDENTIFIER_TYPES =
            firstTokens(GroovyParser.RULE_identifier);

    /**
     * FIRST({@code qualifiedNameElement}), taken from the generated ATN.
     */
    private static final BitSet QUALIFIED_NAME_ELEMENT_TYPES =
            firstTokens(GroovyParser.RULE_qualifiedNameElement);

    /**
     * Single-token labels that may precede {@code :} in {@code namedArg} or
     * {@code namedPropertyArg} (all of {@code namedArgLabel} except multi-token
     * {@code gstring}, plus {@code *} for spread map arguments {@code *: expr}).
     */
    private static final BitSet NAMED_ARG_SINGLE_LABEL_TYPES = buildNamedArgSingleLabelTypes();

    private static BitSet buildNamedArgSingleLabelTypes() {
        BitSet bits = firstTokens(GroovyParser.RULE_namedArgLabel);
        bits.clear(GStringBegin);
        bits.set(MUL);
        return bits;
    }

    /**
     * Tokens that can appear first in {@code ruleIndex}. {@code EPSILON}/{@code EOF}
     * are dropped; an empty result means the ATN shape is not what the gate
     * assumes and the grammar change needs a look.
     */
    private static BitSet firstTokens(final int ruleIndex) {
        ATN atn = GroovyParser._ATN;
        IntervalSet look = new LL1Analyzer(atn).LOOK(
                atn.ruleToStartState[ruleIndex], PredictionContext.EMPTY_LOCAL);
        BitSet bits = new BitSet();
        for (int t : look.toList()) {
            if (t >= Token.MIN_USER_TOKEN_TYPE) {
                bits.set(t);
            }
        }
        if (bits.isEmpty()) {
            throw new GroovyBugError("FIRST set of parser rule " + ruleIndex + " is empty");
        }
        return bits;
    }

    /**
     * Check whether the next characters are only white spaces until the end of line or end of file.
     * Matches Java regex {@code \s} minus the newlines the loop already stops at: space, tab, VT, FF.
     */
    public static boolean isFollowedByWhiteSpaces(CharStream cs) {
        for (int index = 1, c = cs.LA(index); c != '\r' && c != '\n' && c != CharStream.EOF; index++, c = cs.LA(index)) {
            if (c != ' ' && c != '\t' && c != '\f' && c != '\u000B') {
                return false;
            }
        }
        return true;
    }

    /**
     * Check whether the next character is one of the specified characters.
     */
    public static boolean isFollowedBy(CharStream cs, char... chars) {
        int c1 = cs.LA(1);

        for (char c : chars) {
            if (c1 == c) {
                return true;
            }
        }

        return false;
    }

    /**
     * Zero-allocation check for characters allowed immediately after {@code !instanceof}.
     */
    static boolean isFollowedByNotInstanceofDelimiter(final CharStream cs) {
        return isDelimiterSpace(cs.LA(1));
    }

    /**
     * Zero-allocation check for characters allowed immediately after {@code !in}.
     */
    static boolean isFollowedByNotInDelimiter(final CharStream cs) {
        int c1 = cs.LA(1);
        return isDelimiterSpace(c1) || c1 == '[' || c1 == '(' || c1 == '{';
    }

    private static boolean isDelimiterSpace(final int c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n';
    }

    /**
     * Check whether the next character is a valid Java identifier part or a left curly brace (for GString expressions).
     */
    public static boolean isFollowedByJavaLetterInGString(CharStream cs) {
        int c1 = cs.LA(1);

        if (c1 == '$' || c1 < 0) { // single $ is not a valid identifier; EOF is not either
            return false;
        }

        if (c1 == '{' || c1 == '_'
                || (c1 >= 'A' && c1 <= 'Z')
                || (c1 >= 'a' && c1 <= 'z')) {
            return true;
        }

        if (c1 <= 0x7F) {
            return false;
        }

        if (c1 <= Character.MAX_VALUE && Character.isHighSurrogate((char) c1)) {
            int c2 = cs.LA(2);
            return c2 >= 0 && c2 <= Character.MAX_VALUE && Character.isLowSurrogate((char) c2)
                    && Character.isJavaIdentifierPart(Character.toCodePoint((char) c1, (char) c2));
        }

        return Character.isJavaIdentifierPart(c1);
    }

    /**
     * {@code true} when the upcoming tokens are {@code name '=' ...}, i.e. a named
     * annotation element-value pair rather than a single element value. Inside
     * annotation parentheses newlines are already hidden, so {@code LT(2)} is the
     * token after the name.
     */
    public static boolean isIdentifierAssign(TokenStream ts) {
        int t1 = ts.LA(1);
        return t1 >= 0 && ELEMENT_VALUE_PAIR_NAME_TYPES.get(t1) && ASSIGN == ts.LA(2);
    }

    /**
     * Returns {@code true} when the upcoming tokens start with a {@code namedArgLabel}
     * (or {@code *}) immediately followed by {@code :}.
     */
    static boolean isNamedArg(final TokenStream ts) {
        int t1 = ts.LA(1);
        if (isSingleTokenNamedArgLabel(t1)) {
            return COLON == ts.LA(2);
        }
        return GStringBegin == t1 && isBalancedFollowedByColon(ts, GStringBegin, GStringBegin, GStringEnd);
    }

    /**
     * Returns {@code true} when the upcoming tokens start with a {@code namedPropertyArgLabel}
     * (or {@code *}) immediately followed by {@code :}.
     */
    static boolean isNamedPropertyArg(final TokenStream ts) {
        int t1 = ts.LA(1);
        if (isSingleTokenNamedArgLabel(t1)) {
            return COLON == ts.LA(2);
        }
        if (GStringBegin == t1) {
            return isBalancedFollowedByColon(ts, GStringBegin, GStringBegin, GStringEnd);
        }
        if (LPAREN == t1) {
            return isBalancedFollowedByColon(ts, LPAREN, LPAREN, RPAREN);
        }
        if (LBRACK == t1) {
            return isBalancedFollowedByColon(ts, LBRACK, SAFE_INDEX, RBRACK);
        }
        return false;
    }

    /**
     * Whether the next tokens are a possibly qualified name whose last part is
     * capitalized, followed by empty parentheses, such as {@code None()} or
     * {@code Opt.None()}: the shape of a zero-component record pattern (GEP-19).
     */
    public static boolean isCapitalizedEmptyCall(TokenStream ts) {
        int t1 = ts.LA(1);
        if (Identifier != t1 && CapitalizedIdentifier != t1) {
            return false;
        }
        int t2 = ts.LA(2);
        if (LPAREN == t2 && CapitalizedIdentifier == t1) {
            int t3 = ts.LA(3);
            if (RPAREN == t3) {
                return true;
            }
            if (NL != t3) {
                return false;
            }
        } else if (DOT != t2) {
            return false;
        }
        return isQualifiedCapitalizedEmptyCall(ts);
    }

    private static boolean isQualifiedCapitalizedEmptyCall(final TokenStream ts) {
        int saved = ts.index();
        int marker = ts.mark();
        try {
            int last;
            while (true) {
                last = ts.LA(1);
                if (Identifier != last && CapitalizedIdentifier != last) {
                    return false;
                }
                ts.consume();
                if (DOT != ts.LA(1)) {
                    break;
                }
                ts.consume();
            }
            if (CapitalizedIdentifier != last || LPAREN != ts.LA(1)) {
                return false;
            }
            ts.consume(); // consume '('
            while (NL == ts.LA(1)) {
                ts.consume();
            }
            return RPAREN == ts.LA(1);
        } finally {
            ts.seek(saved);
            ts.release(marker);
        }
    }

    /**
     * Check whether following a method name of command expression.
     * Method name should not end with "2: arguments" and "3: closure"
     *
     * @param context the preceding expression
     */
    public static boolean isFollowingArgumentsOrClosure(ExpressionContext context) {
        if (!(context instanceof PostfixExprAltContext ctx)) return false;

        try {
            int pathExpressionType = ctx.postfixExpression().pathExpression().t;
            return PATH_EXPRESSION_ARGUMENTS == pathExpressionType || PATH_EXPRESSION_CLOSURE_OR_LAMBDA == pathExpressionType;
        } catch (RuntimeException e) {
            throw new GroovyBugError("Unexpected structure of expression context: " + context, e);
        }
    }

    /**
     * Distinguish between method declaration and method call/constructor declaration
     */
    public static boolean isInvalidMethodDeclaration(TokenStream ts) {
        int tokenType = ts.LA(1);

        return (Identifier == tokenType || CapitalizedIdentifier == tokenType || StringLiteral == tokenType || YIELD == tokenType)
                && LPAREN == ts.LA(2);
    }

    private static final BitSet MODIFIER_TYPES = new BitSet();
    static {
        for (Integer tokenType : ModifierNode.MODIFIER_OPCODE_MAP.keySet()) {
            if (tokenType != null && tokenType >= 0) {
                MODIFIER_TYPES.set(tokenType);
            }
        }
    }

    /**
     * O(1) modifier-token membership. Negative types (e.g. {@link Token#EOF}) are never
     * modifiers.
     */
    private static boolean isModifierType(final int tokenType) {
        return tokenType >= 0 && MODIFIER_TYPES.get(tokenType);
    }

    private static boolean isIdentifierType(final int tokenType) {
        return tokenType >= 0 && IDENTIFIER_TYPES.get(tokenType);
    }

    private static boolean isQualifiedNameElementType(final int tokenType) {
        return tokenType >= 0 && QUALIFIED_NAME_ELEMENT_TYPES.get(tokenType);
    }

    private static boolean isSingleTokenNamedArgLabel(final int tokenType) {
        return tokenType >= 0 && NAMED_ARG_SINGLE_LABEL_TYPES.get(tokenType);
    }

    /**
     * Distinguish between local variable declaration and method call/expression, e.g. {@code a b}
     * or {@code Foo()}. Uses token-type checks (zero {@code Token.getText()} calls) and linear
     * lookahead over qualified names.
     */
    public static boolean isInvalidLocalVariableDeclaration(TokenStream ts) {
        int t1 = ts.LA(1);
        if (AT == t1) {
            return isAnnotatedLoopStatement(ts);
        }
        if (BuiltInPrimitiveType != t1 && VOID != t1 && !isModifierType(t1) && !isQualifiedNameElementType(t1)) {
            return true;
        }

        int t2 = ts.LA(2);
        if (DOT == t2) {
            return isInvalidQualifiedLocalVariableDeclaration(ts, t1);
        }
        if (isModifierType(t1)) {
            return false;
        }
        if (BuiltInPrimitiveType == t1) {
            return !(isIdentifierType(t2) || LBRACK == t2 || AT == t2);
        }
        if (LT == t2 || LBRACK == t2) {
            return false;
        }
        if (CapitalizedIdentifier == t1) {
            return !(isIdentifierType(t2) || AT == t2);
        }
        return !(isIdentifierType(t2) && ASSIGN == ts.LA(3));
    }

    private static boolean isInvalidQualifiedLocalVariableDeclaration(final TokenStream ts, final int firstType) {
        int saved = ts.index();
        int marker = ts.mark();
        try {
            int lastType = firstType;
            ts.consume(); // consume firstType
            while (DOT == ts.LA(1)) {
                ts.consume(); // consume '.'
                lastType = ts.LA(1);
                if (Token.EOF == lastType) {
                    return true;
                }
                ts.consume(); // consume name after '.'
            }
            int nextType = ts.LA(1);
            if (LT == nextType || LBRACK == nextType) {
                return false;
            }
            if (CapitalizedIdentifier == lastType) {
                return !(isIdentifierType(nextType) || AT == nextType);
            }
            return !(isIdentifierType(nextType) && ASSIGN == ts.LA(2));
        } finally {
            ts.seek(saved);
            ts.release(marker);
        }
    }

    /**
     * When the input starts with one or more annotations, scan past them and check whether
     * the first non-annotation token is a loop keyword ({@code for}, {@code while}, {@code do}).
     * If so, the construct is an annotated loop statement, NOT a local variable declaration.
     *
     * @param ts the token stream positioned at the first annotation {@code @} token
     * @return {@code true} if annotations are followed by a loop keyword
     */
    static boolean isAnnotatedLoopStatement(TokenStream ts) {
        if (AT != ts.LA(1)) {
            return false;
        }
        int saved = ts.index();
        int marker = ts.mark();
        try {
            while (AT == ts.LA(1)) {
                ts.consume(); // consume '@'
                if (Token.EOF == ts.LA(1)) {
                    return false;
                }
                ts.consume(); // consume annotation name
                // skip qualifier parts of a fully-qualified annotation name, e.g. @java.lang.Deprecated
                while (DOT == ts.LA(1)) {
                    ts.consume(); // consume '.'
                    if (Token.EOF == ts.LA(1)) {
                        return false;
                    }
                    ts.consume(); // consume next name element
                }
                // skip annotation arguments (parenthesised), handling nesting
                if (LPAREN == ts.LA(1) && !skipBalanced(ts, LPAREN, LPAREN, RPAREN)) {
                    return false;
                }
            }
            int afterAnnotations = ts.LA(1);
            return afterAnnotations == FOR || afterAnnotations == WHILE || afterAnnotations == DO;
        } finally {
            ts.seek(saved);
            ts.release(marker);
        }
    }

    private static boolean isBalancedFollowedByColon(final TokenStream ts, final int openType, final int altOpenType, final int closeType) {
        int saved = ts.index();
        int marker = ts.mark();
        try {
            return skipBalanced(ts, openType, altOpenType, closeType) && COLON == ts.LA(1);
        } finally {
            ts.seek(saved);
            ts.release(marker);
        }
    }

    private static boolean skipBalanced(final TokenStream ts, final int openType, final int altOpenType, final int closeType) {
        ts.consume(); // consume opening token
        int depth = 1;
        while (depth > 0) {
            int t = ts.LA(1);
            if (Token.EOF == t) {
                return false;
            }
            ts.consume();
            if (openType == t || altOpenType == t) {
                depth++;
            } else if (closeType == t) {
                depth--;
            }
        }
        return true;
    }
}
