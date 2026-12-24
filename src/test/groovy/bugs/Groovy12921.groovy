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

import org.codehaus.groovy.control.CompilerConfiguration
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger

/**
 * A logging call within a closure of a class annotated with {@code @Log} reaches
 * the log field of that class when the instance is of a subclass, with and
 * without invokedynamic.
 */
final class Groovy12921 {

    private static GroovyShell shell(final boolean indy) {
        def config = new CompilerConfiguration()
        config.optimizationOptions[CompilerConfiguration.INVOKEDYNAMIC] = indy
        new GroovyShell(Groovy12921.classLoader, new Binding(), config)
    }

    // GROOVY-12921
    @ParameterizedTest(name = 'indy={0}')
    @ValueSource(booleans = [true, false])
    void testLogWithinClosureForSubclassInstance(final boolean indy) {
        Class sub = shell(indy).evaluate '''
            import groovy.transform.CompileStatic
            import groovy.util.logging.Log

            @Log
            class Groovy12921Base {
                void inMethod() {
                    log.info('method')
                }
                void inClosure() {
                    [1].each { log.info('closure') }
                }
                void inClosureWithGuard() {
                    [1].each { log.info('guard' + it) }
                }
                void inNestedClosure() {
                    [1].each { [2].each { log.info('nested') } }
                }
                void inClosureWithDelegate() {
                    [log: 'delegate'].with { log.info('delegate') } // GROOVY-11800
                }
                void inClosureWithDelegateOnly() {
                    def c = { log.info('only') }
                    c.resolveStrategy = Closure.DELEGATE_ONLY
                    c.delegate = [log: 'delegate']
                    c()
                }
                static void inStaticMethodClosure() {
                    [1].each { log.info('static') }
                }
                @CompileStatic
                void inStaticCompiledClosure() {
                    [1].each { log.info('compiled' + it) }
                }
            }

            class Groovy12921Sub extends Groovy12921Base {
            }

            Groovy12921Sub
        '''

        List<String> messages = []
        def handler = new Handler() {
            @Override void publish(LogRecord record) { messages << record.message }
            @Override void flush() {}
            @Override void close() {}
        }
        def logger = Logger.getLogger('Groovy12921Base')
        logger.addHandler(handler)
        try {
            def object = sub.newInstance()
            object.inMethod()
            // was, without invokedynamic: MissingPropertyException "No such property: log for class: Groovy12921Sub"
            object.inClosure()
            object.inClosureWithGuard()
            object.inNestedClosure()
            object.inClosureWithDelegate()
            object.inClosureWithDelegateOnly()
            object.inStaticMethodClosure()
            object.inStaticCompiledClosure()
        } finally {
            logger.removeHandler(handler)
        }

        assert messages == ['method', 'closure', 'guard1', 'nested', 'delegate', 'only', 'static', 'compiled1']
    }
}
