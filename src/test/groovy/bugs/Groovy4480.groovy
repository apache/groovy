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
package bugs

import org.junit.jupiter.api.Test

/**
 * Checks that if else can be used on a single line.
 * <p>
 * A regression got introduced wiht extended command expression that disallowed
 * if else on the same line.
 */
final class Groovy4480 {

    private ifelse(b) {
        if (b) 3 else 4
    }

    @Test
    void testIfElseOnSameLine() {
        assert ifelse(true) == 3
        assert ifelse(false) == 4
    }
}
