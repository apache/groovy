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

import static groovy.test.GroovyAssert.shouldFailWithCause

final class Groovy4075 {

    static void failChecked() throws Exception {
        throw new Exception(new IllegalArgumentException(new NullPointerException('NPE in failChecked')))
    }

    static void failUnchecked() {
        throw new RuntimeException(new IllegalArgumentException('IAE in failUnchecked', new NullPointerException()))
    }

    @Test
    void testCheckedFailure() {
        def e = shouldFailWithCause(NullPointerException) {
            Groovy4075.failChecked()
        }
        assert e.message == 'NPE in failChecked'
    }

    @Test
    void testUncheckedFailure() {
        def e = shouldFailWithCause(IllegalArgumentException) {
            Groovy4075.failUnchecked()
        }
        assert e.message == 'IAE in failUnchecked'
    }
}
