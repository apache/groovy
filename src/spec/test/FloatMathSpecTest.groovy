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
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

final class FloatMathSpecTest {

    @Test
    void testFloatMath() {
        assertScript '''
            // tag::floatmath[]
            import groovy.transform.CompileStatic
            import groovy.transform.FloatMath

            @CompileStatic
            float usual(float a, float b, float c) {
                a * b + c                               // <1>
            }

            @CompileStatic @FloatMath
            float likeJava(float a, float b, float c) {
                a * b + c                               // <2>
            }

            assert usual(0.1f, 1.6f, 0.3f) == 0.46f
            assert likeJava(0.1f, 1.6f, 0.3f) == 0.46000004f
            // end::floatmath[]
        '''
    }
}
