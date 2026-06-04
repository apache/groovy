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

/**
 * Demonstrates the converse of the nesting-depth guard: when the cap is above the document's
 * depth (so it never fires), the recursive-descent parser overflows the stack on a deeply
 * nested document.
 * <p>
 * This is the test that justifies the feature: it shows the cap is what stands between a
 * deeply nested document and a {@link StackOverflowError}. Each parse runs on a thread with a
 * deliberately small stack (256KB) so that the overflow is reached at a modest, controlled
 * depth, on a thread of its own rather than the test thread.
 *
 * @see JsonSlurperNestingDepthTest
 */
final class JsonSlurperStackOverflowTest {

    private static final int DEPTH = 50000
    private static final String DEEPLY_NESTED = '[' * DEPTH + ']' * DEPTH

    private static Throwable parseOnSmallStack(JsonSlurper slurper) {
        Throwable thrown = null
        def thread = new Thread(null, {
            try {
                slurper.parseText(DEEPLY_NESTED)
            } catch (Throwable t) {
                thrown = t
            }
        }, 'small-stack', 256 * 1024)
        thread.start()
        thread.join()
        thrown
    }

    @Test
    void raisingTheCapReintroducesStackOverflow() {
        // Cap well above the document depth, so the guard never trips and the parser
        // recurses freely into the small stack.
        def slurper = new JsonSlurper().setMaxNestingDepth(DEPTH * 2)

        assert parseOnSmallStack(slurper) instanceof StackOverflowError
    }

    @Test
    void capStillProtectsOnTheSameSmallStack() {
        // On the very same small stack, a low cap converts the overflow into a clean
        // JsonException instead: the guard fires before the recursion can exhaust the stack.
        def slurper = new JsonSlurper().setMaxNestingDepth(100)

        assert parseOnSmallStack(slurper) instanceof JsonException
    }
}
