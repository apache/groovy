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
package groovy.json

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail
import static org.junit.jupiter.api.Assertions.assertEquals

/**
 * Malformed JSON strings fail with a {@link JsonException}, at a cost linear in the document.
 * <p>
 * A JSON string whose escape sequence is truncated by the end of the document used to run
 * {@link org.apache.groovy.json.internal.CharBuf#decodeJsonString} one character off the end of the
 * slice: the escape branch was guarded by {@code index < to}, always true inside the loop, so a
 * backslash in the final position did {@code index++} and read {@code chars[to]}. On the default
 * {@link JsonSlurper} that surfaced as a raw {@link ArrayIndexOutOfBoundsException} instead of the
 * documented {@link JsonException}, so a caller guarding its parse with {@code catch
 * (JsonException)} would not catch it.
 */
class JsonSlurperMalformedStringTest {

    // Each ends in a lone (odd) trailing backslash with no closing quote.
    private static final List<String> DANGLING = ['"\\', '{"a":"x\\']

    // GROOVY-12148
    @Test
    void testDefaultParserRejectsDanglingEscape() {
        // The default (CHAR_BUFFER) parser decodes strings eagerly, so this used to throw
        // ArrayIndexOutOfBoundsException; it must now fail as a JsonException.
        DANGLING.each { doc ->
            shouldFail(JsonException) {
                new JsonSlurper().parseText(doc)
            }
        }
    }

    // GROOVY-12148
    @Test
    void testNoParserTypeLeaksOutOfBoundsError() {
        // The invariant: no parser type may surface a raw out-of-bounds error for this malformed
        // input; it must be a JsonException or a value, never an IndexOutOfBoundsException.
        JsonParserType.values().each { type ->
            DANGLING.each { doc ->
                def thrown = null
                try {
                    // toJson forces the lazy overlay parsers to materialize (decode) their values.
                    JsonOutput.toJson(new JsonSlurper().setType(type).parseText(doc))
                } catch (Throwable t) {
                    thrown = t
                }
                assert !(thrown instanceof IndexOutOfBoundsException),
                        "$type leaked ${thrown.getClass().name} for '$doc'"
            }
        }
    }

    // GROOVY-12148
    @Test
    void testValidEscapesStillDecodeForAllParserTypes() {
        JsonParserType.values().each { type ->
            def slurper = new JsonSlurper().setType(type)
            assertEquals('a\\b', slurper.parseText('{"k":"a\\\\b"}').k, "backslash escape for $type")
            assertEquals('a\nb', slurper.parseText('{"k":"a\\nb"}').k, "newline escape for $type")
            assertEquals('A', slurper.parseText('{"k":"\\u0041"}').k, "unicode escape for $type")
        }
    }

    /**
     * GROOVY-12272: the lexer used to re-validate the whole accumulated token at every unescaped
     * quote, so a string holding an invalid escape followed by many quotes cost O(n^2). The
     * escape is now checked where it is read, which both bounds the work and reports the
     * position of the offending escape rather than of the end of the document.
     */
    @Test
    void testInvalidEscapeFollowedByManyQuotesStaysLinear() {
        def document = { int quotes -> '{"k":"\\q' + ('"' * quotes) + '"}' }

        // Warm up so the measurement is not dominated by class loading and JIT.
        3.times { parseIgnoringFailure(document(2000)) }

        long small = timeParse(document(4000))
        long large = timeParse(document(16000))

        // Four times the input. Quadratic cost would be about sixteen times the work; allow a
        // wide margin so the test is about the growth curve, not the absolute speed.
        assert large < Math.max(small, 5) * 8,
                "parse time grew from ${small}ms to ${large}ms for a 4x larger document"
    }

    @Test
    void testInvalidEscapeIsReportedWhereItOccurs() {
        def e = shouldFail(JsonException) {
            new JsonSlurperClassic().parseText('{"k":"a\\qb"}')
        }
        // The report names the escape, not the whole remaining document.
        assert e.message.contains('\\q')
    }

    private static void parseIgnoringFailure(String text) {
        try {
            new JsonSlurperClassic().parseText(text)
        } catch (JsonException ignored) {
        }
    }

    private static long timeParse(String text) {
        long start = System.nanoTime()
        parseIgnoringFailure(text)
        (System.nanoTime() - start) / 1_000_000L
    }
}
