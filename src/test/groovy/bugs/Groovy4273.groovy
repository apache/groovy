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

import org.codehaus.groovy.control.MultipleCompilationErrorsException
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail

final class Groovy4273 {

    @Test
    void testAnnotationWithWrongConstOnAPrecompiledJavaEnum() {
        def err = shouldFail MultipleCompilationErrorsException, '''
            import java.lang.annotation.*

            @Retention(RetentionPolicy.Runtime)
            @interface MyAnn {
                String foo()
            }
        '''
        assert err.message =~ /No enum const java.lang.annotation.RetentionPolicy.Runtime/
    }

    @Test
    void testAnnotationWithWrongConstOnAGroovyEnum() {
        def err = shouldFail MultipleCompilationErrorsException, '''
            import java.lang.annotation.*

            enum RetentionPolicy4273 {
                SOURCE, CLASS, RUNTIME
            }

            @Retention(RetentionPolicy.RUNTIME)
            @Target(ElementType.TYPE)
            @interface Retention4273 {
                RetentionPolicy4273 value()
            }

            @Retention4273(RetentionPolicy4273.Runtime)
            class Foo {}
        '''
        assert err.message =~ /No enum const RetentionPolicy4273.Runtime/
    }
}
