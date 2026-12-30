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

import org.codehaus.groovy.ast.builder.AstBuilder
import org.codehaus.groovy.control.CompilePhase
import org.junit.jupiter.api.Test

final class Groovy12932 {

    private static List labels(String source) {
        new AstBuilder().buildFromString(CompilePhase.CONVERSION, false, source)[0].statements*.statementLabels
    }

    @Test
    void testLabelIsOnFirstVariableOnly() {
        assert labels('foo: int a = 1, b = 2, c = 3') == [['foo'], null, null]
    }

    @Test
    void testAllLabelsAreOnFirstVariableOnly() {
        assert labels('foo: bar: int a = 1, b = 2') == [['bar', 'foo'], null]
    }

    @Test
    void testNextStatementKeepsItsOwnLabel() {
        assert labels('foo: int a = 1, b = 2\nbar: a + b') == [['foo'], null, ['bar']]
    }
}
