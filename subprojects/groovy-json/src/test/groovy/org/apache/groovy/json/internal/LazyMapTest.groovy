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
package org.apache.groovy.json.internal

import groovy.json.JsonSlurper
import groovy.test.GroovyTestCase

class LazyMapTest extends GroovyTestCase {

    // GROOVY-7302
    void testSizeWhenNoBackingMapCreated() {
        def map = new LazyMap()
        map.someProperty = "1"
        map.someProperty = "2"
        map.someProperty = "3"
        assert map.size() == 1
        map.someProperty2 = "4"
        assert map.size() == 2
    }

    void testSizeWhenLazyCreated() {
        def map = new LazyMap()
        map.someProperty1 = '1'
        assert map.@map == null
        map.someProperty2 = '2'
        assert map.@map == null
        map.someProperty3 = '3'
        assert map.@map == null
        map.someProperty4 = '4'
        assert map.@map == null
        map.someProperty5 = '5'
        assert map.@map == null
        map.someProperty6 = '6'
        assert map.@map == null
        map.someProperty7 = '7'
        assert map.someProperty6 == '6'
        assert map.@map?.size() == 7
    }

    // GROOVY-12327
    void testBackingMapBuiltOnceEntriesPassLinearScanThreshold() {
        def map = new LazyMap()
        32.times { i -> map.put("key$i".toString(), i) }
        assert map.@map == null

        map.put("key32", 32)
        assert map.@map != null
        assertEquals(33, map.size())
    }

    // GROOVY-12327
    void testWideMapKeepsInsertionOrderAndValues() {
        def map = new LazyMap()
        200.times { i -> assertNull(map.put("key$i".toString(), i)) }

        assertEquals(200, map.size())
        assertEquals((0..<200).collect { "key$it".toString() }, map.keySet() as List)
        assertEquals(0, map.get("key0"))
        assertEquals(199, map.get("key199"))
    }

    // GROOVY-12327
    void testReplaceSemanticsSpanTheLinearScanThreshold() {
        def map = new LazyMap()
        200.times { i -> map.put("key$i".toString(), i) }

        // a key stored while the compact representation was still active...
        assertEquals(5, map.put("key5", -5))
        // ...and one stored after the switch to the backing map
        assertEquals(150, map.put("key150", -150))

        assertEquals(200, map.size())
        assertEquals(-5, map.get("key5"))
        assertEquals(-150, map.get("key150"))
        assertEquals((0..<200).collect { "key$it".toString() }, map.keySet() as List)
    }

    // GROOVY-12327
    void testDuplicateKeyHandlingAfterBuild() {
        def map = new LazyMap()
        40.times { i -> map.put("key$i".toString(), i) }
        map.put("key1", "replaced")

        assertEquals(40, map.size())
        assertEquals("replaced", map.get("key1"))
        assertEquals((0..<40).collect { "key$it".toString() }, map.keySet() as List)
    }

    // GROOVY-12327
    void testWideObjectParsesWithDuplicateKeySpanningThreshold() {
        def json = '{' + (0..<40).collect { "\"key$it\":$it" }.join(',') + ',"key1":99}'
        def parsed = new JsonSlurper().parseText(json)

        assertEquals(40, parsed.size())
        assertEquals(99, parsed.key1)
        assertEquals((0..<40).collect { "key$it".toString() }, parsed.keySet() as List)
    }
}
